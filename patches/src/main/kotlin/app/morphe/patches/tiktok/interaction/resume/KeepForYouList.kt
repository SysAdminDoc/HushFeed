/*
 * Copyright 2026 Hushfeed contributors
 * https://github.com/SysAdminDoc/hushfeed
 */
package app.morphe.patches.tiktok.interaction.resume

import app.morphe.patcher.Fingerprint
import app.morphe.patcher.extensions.InstructionExtensions.getInstruction
import app.morphe.patcher.patch.PatchException
import app.morphe.patcher.string
import app.morphe.patcher.util.proxy.mutableTypes.MutableMethod
import app.morphe.patcher.util.smali.ExternalLabel
import app.morphe.patches.tiktok.misc.optimizer.isBranchTarget
import app.morphe.patches.tiktok.shared.requireLocals
import app.morphe.util.RegisterLiveness
import app.morphe.util.addInstructions
import app.morphe.util.addInstructionsAtControlFlowLabel
import app.morphe.util.addInstructionsWithLabels
import app.morphe.util.getReference
import com.android.tools.smali.dexlib2.AccessFlags
import com.android.tools.smali.dexlib2.Opcode
import com.android.tools.smali.dexlib2.iface.Method
import com.android.tools.smali.dexlib2.iface.instruction.FiveRegisterInstruction
import com.android.tools.smali.dexlib2.iface.instruction.OneRegisterInstruction
import com.android.tools.smali.dexlib2.iface.instruction.TwoRegisterInstruction
import com.android.tools.smali.dexlib2.iface.reference.FieldReference
import com.android.tools.smali.dexlib2.iface.reference.MethodReference
import com.android.tools.smali.dexlib2.iface.reference.StringReference

private const val KEPT_FEED = "Lapp/morphe/extension/tiktok/interaction/KeptFeed;"
private const val NAME = "Keep the For You list"
private const val FEED_LIST = "Lcom/ss/android/ugc/aweme/feed/model/FeedItemList;"

/** Reads TikTok's cached For You list as the app starts, and gets its first video ready to play. */
internal object ColdStartListLoadFingerprint : Fingerprint(
    returnType = "V",
    parameters = emptyList(),
    filters = listOf(string("feed_get_cache_duration"), string("feed_get_cache_to_prerender")),
    custom = { method, _ -> AccessFlags.STATIC.isSet(method.accessFlags) },
)

/** Hands that list to For You's first refresh, once per start. */
internal object ColdStartListTakeFingerprint : Fingerprint(
    returnType = FEED_LIST,
    parameters = emptyList(),
    filters = listOf(string("filterCacheByUid "), string("tryUseCache list size ")),
    custom = { method, _ -> AccessFlags.STATIC.isSet(method.accessFlags) },
)

/**
 * Where For You leaves the videos nobody saw as it closes. The holder is told apart by what its
 * own hand-over reports, and the write by its shape. On 48.4.2 it is LX/06kS;->LJ.
 */
internal object UnwatchedFeedStashFingerprint : Fingerprint(
    returnType = "V",
    parameters = listOf(FEED_LIST),
    custom = { method, classDef ->
        !AccessFlags.STATIC.isSet(method.accessFlags) && classDef.methods.any { read ->
            read.returnType == FEED_LIST && read.parameterTypes.isEmpty() &&
                read.implementation?.instructions?.any {
                    it.getReference<StringReference>()?.string == "feed_response_from_nuj_preload"
                } == true
        }
    },
)

/**
 * Whether For You may ask the server for more: not while it's loading, and only once its feed
 * model marks a page from the server since the last refresh. A list read from TikTok's feed cache
 * never sets that mark. On 48.4.2 it is RecommendFeedComponent->LJJJJI.
 */
internal object ForYouMayLoadMoreFingerprint : Fingerprint(
    definingClass = "Lcom/ss/android/ugc/aweme/feed/component/RecommendFeedComponent;",
    returnType = "Z",
    parameters = emptyList(),
    custom = { method, _ ->
        method.implementation?.instructions?.let { code ->
            code.any { it.getReference<MethodReference>()?.name == "isLoading" } &&
                code.count { it.opcode == Opcode.IGET_BOOLEAN } == 1
        } == true
    },
)

/**
 * Takes a page that goes on top of everything the feed already holds, which is how a tap on Home
 * comes in. For You inherits it. On 48.4.2 it is FullFeedFragmentPanel->w6.
 */
internal object FeedLatestPageFingerprint : Fingerprint(
    definingClass = "Lcom/ss/android/ugc/aweme/feed/panel/FullFeedFragmentPanel;",
    returnType = "V",
    parameters = listOf("Ljava/util/List;", "Z"),
    filters = listOf(string("[onLoadLatestResult], scroll to top")),
)

/** The panel's own pager move: a position, and whether to scroll there. */
internal object FeedPanelMoveFingerprint : Fingerprint(
    definingClass = "Lcom/ss/android/ugc/aweme/feed/panel/BaseListFragmentPanel;",
    returnType = "V",
    parameters = listOf("I", "Z"),
    filters = listOf(string("[setCurrentItem] ")),
)

/**
 * For You where it was left, after the app was closed (#761).
 *
 * [load] is skipped when the extension has a list of its own, so TikTok doesn't get the first
 * video of another list ready to play. [take] is where the extension's list goes in, past the
 * lock [load] holds, so the two can't cross. TikTok then treats it as its own cached list and
 * adds the page from the server below it. [delivery] is where the pager goes to the kept video,
 * after the panel has the list and before the list is drawn. Right before the panel has it, the
 * extension takes the videos seen before out from under a page that started the feed over,
 * since TikTok keeps the rest of its cache list there (#761). [latest] is where the page a tap on
 * Home brings goes on top of the whole list instead, and the same videos are taken out there.
 *
 * A process that outlives the app's screen never asks for the cached list again. As For You
 * closes, TikTok stashes the videos nobody saw in a copy of its last page, and the next first
 * request in that process takes the stash as its page. [stash] is where they go in, and where the
 * extension puts the kept videos above and the one on screen in front of them, so the feed opens
 * where it was and loads on from that page's cursor. TikTok empties it through the same method,
 * with null.
 *
 * [pager] is TikTok's video pager telling its listeners it went to another page. That's where the
 * extension hears the reader moved on, so the place is on the phone before the app is closed (#789).
 *
 * [fetch] asks the server for a page and answers with it, on one thread. The request says how the
 * page was asked for, which is how the extension knows one that starts the feed over from more
 * videos for under the list.
 *
 * [mayLoadMore] is For You's gate for asking the server for more. Its mark for a page from the
 * server goes through the extension where it's read, so the list put back counts as that page
 * until the feed starts over. Taken in as TikTok's cache list it never set the mark, and the feed
 * stopped at its last video after a cold start and after a quick return alike (#761).
 *
 * [checkMore] is the panel's check for more, read only for the request it ends in by default.
 * It compares the end of the list with a place of the panel's own that only a scroll moves, so
 * the extension runs that request itself as the reader nears the end of a list put back. The
 * request still goes through [mayLoadMore] and TikTok's own loading check.
 *
 * Finds and checks everything first, and answers the writes.
 */
internal fun prepareKeepForYouList(
    load: MutableMethod,
    take: MutableMethod,
    delivery: MutableMethod,
    latest: MutableMethod,
    move: Method,
    stash: MutableMethod,
    pager: MutableMethod,
    fetch: MutableMethod,
    mayLoadMore: MutableMethod,
    checkMore: Method,
): () -> Unit {
    fun missing(what: String): Nothing = throw PatchException("$NAME: could not locate $what.")
    load.requireLocals(NAME, 1)
    if (load.definingClass != take.definingClass) missing("one class that loads and hands over the cached list")

    val code = take.implementation?.instructions?.toList() ?: missing("the cached list's hand-over")
    val read = code.indexOfFirst {
        it.opcode == Opcode.SGET_OBJECT && it.getReference<FieldReference>()?.let { field ->
            field.definingClass == take.definingClass && field.type == FEED_LIST
        } == true
    }
    if (read < 0 || code.getOrNull(read + 1)?.opcode != Opcode.MONITOR_EXIT) missing("the read of the cached list")
    val list = (code[read] as OneRegisterInstruction).registerA
    val taken = read + 2

    val body = delivery.implementation ?: missing("the For You delivery")
    val ops = body.instructions.toList()
    val handoff = ops.indices.singleOrNull { i ->
        ops[i].opcode == Opcode.INVOKE_SUPER && ops[i].getReference<MethodReference>()?.let {
            it.name == delivery.name && it.parameterTypes.map(CharSequence::toString) == listOf("Ljava/util/List;", "Z")
        } == true
    } ?: missing("the For You handoff to the pager")
    // The panel and the list are still in their own registers when the call takes them from there.
    val panel = body.registerCount - 3
    val args = ops[handoff] as? FiveRegisterInstruction ?: missing("the For You delivery arguments")
    if (args.registerC != panel || args.registerD != panel + 1) missing("the original For You delivery arguments")
    delivery.requireLocals(NAME, 1)
    if (list > 15 || panel + 1 > 15) missing("registers a plain call can name")
    if (0 in RegisterLiveness.of(delivery).liveInto(handoff + 1)) {
        missing("a scratch register after the For You handoff")
    }

    if (latest.implementation!!.registerCount > 16) missing("registers the page a Home tap brings can be read with")

    // The request's first two numbers are the feed it's for and the pull it answers.
    val asking = fetch.parameterTypes.singleOrNull()?.toString() ?: missing("the feed request")
    val numbers = fetch.implementation?.instructions?.mapNotNull { instruction ->
        instruction.takeIf { it.opcode == Opcode.IGET }?.getReference<FieldReference>()
            ?.takeIf { it.definingClass == asking && it.type == "I" }
    }?.distinctBy { it.name }.orEmpty()
    if (numbers.size != 2) missing("the pull a feed request answers")
    fetch.requireLocals(NAME, 1)
    if (fetch.implementation!!.registerCount > 16) missing("registers a feed request can be read with")

    // The mark is read once, after TikTok's own check that it isn't loading, into a register the
    // next instruction tests.
    val gate = mayLoadMore.implementation?.instructions?.toList() ?: missing("For You's check for more")
    val loading = gate.indexOfFirst { it.getReference<MethodReference>()?.name == "isLoading" }
    val mark = gate.indices.singleOrNull { it > loading && gate[it].opcode == Opcode.IGET_BOOLEAN }
        ?: missing("For You's mark for a page from the server")
    val armed = (gate[mark] as TwoRegisterInstruction).registerA
    val test = gate.getOrNull(mark + 1)
    if (loading < 0 || test !is OneRegisterInstruction || test.registerA != armed ||
        (test.opcode != Opcode.IF_EQZ && test.opcode != Opcode.IF_NEZ)
    ) {
        missing("the test of For You's mark")
    }
    if (mayLoadMore.isBranchTarget(mark + 1)) missing("a place in For You's check for more nothing jumps onto")

    // The panel's request for more, the call right after TikTok's reason for a plain check.
    val checks = checkMore.implementation?.instructions?.toList() ?: missing("the panel's check for more")
    val reason = checks.indices.singleOrNull { checks[it].getReference<StringReference>()?.string == "default_prefetch" }
        ?: missing("the panel's usual reason for more")
    val request = checks.getOrNull(reason + 1)?.takeIf { it.opcode == Opcode.INVOKE_VIRTUAL }
        ?.getReference<MethodReference>()?.takeIf {
            it.definingClass == checkMore.definingClass && it.returnType == "V" &&
                it.parameterTypes.map(CharSequence::toString) == listOf("Ljava/lang/String;")
        }?.name ?: missing("the panel's request for more")

    return {
        mayLoadMore.addInstructions(
            mark + 1,
            """
                invoke-static {v$armed}, $KEPT_FEED->armed(I)I
                move-result v$armed
            """,
        )
        fetch.addInstructions(
            0,
            """
                iget v0, p1, $asking->${numbers[1].name}:I
                invoke-static {v0}, $KEPT_FEED->asks(I)V
            """,
        )
        pager.addInstructions(0, "invoke-static {}, $KEPT_FEED->pageSelected()V")
        latest.addInstructions(
            0,
            "invoke-static {p0, p1}, $KEPT_FEED->latestArrives(Ljava/lang/Object;Ljava/util/List;)V",
        )
        stash.addInstructions(0, "invoke-static {p1}, $KEPT_FEED->stashes(Ljava/lang/Object;)V")
        delivery.addInstructions(
            handoff + 1,
            """
                const-string v0, "$request"
                invoke-static {v0}, $KEPT_FEED->loadsMoreWith(Ljava/lang/String;)V
                const-string v0, "${move.name}"
                invoke-static {p0, p1, v0}, $KEPT_FEED->arrived(Ljava/lang/Object;Ljava/util/List;Ljava/lang/String;)V
            """,
        )
        // Below the call above, so its index still names the instruction after the handoff. The
        // handoff is a jump target (three of the panel's branches end there), and the label moves
        // to this call so none of them skips it.
        delivery.addInstructionsAtControlFlowLabel(
            handoff,
            "invoke-static {v${panel + 1}}, $KEPT_FEED->refreshArrives(Ljava/util/List;)V",
        )
        take.addInstructions(
            taken,
            """
                invoke-static {v$list}, $KEPT_FEED->coldStart(Ljava/lang/Object;)Ljava/lang/Object;
                move-result-object v$list
                check-cast v$list, $FEED_LIST
            """,
        )
        load.addInstructionsWithLabels(
            0,
            """
                invoke-static {}, $KEPT_FEED->replacesColdStart()Z
                move-result v0
                if-eqz v0, :tiktok_list
                return-void
            """,
            ExternalLabel("tiktok_list", load.getInstruction(0)),
        )
    }
}

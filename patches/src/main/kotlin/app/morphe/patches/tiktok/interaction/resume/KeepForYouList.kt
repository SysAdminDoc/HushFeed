/*
 * Copyright 2026 Hushfeed contributors
 * https://github.com/SysAdminDoc/hushfeed
 */
package app.morphe.patches.tiktok.interaction.resume

import app.morphe.patcher.Fingerprint
import app.morphe.patcher.StringComparisonType
import app.morphe.patcher.extensions.InstructionExtensions.getInstruction
import app.morphe.patcher.patch.PatchException
import app.morphe.patcher.string
import app.morphe.patcher.util.proxy.mutableTypes.MutableMethod
import app.morphe.patcher.util.smali.ExternalLabel
import app.morphe.patches.tiktok.shared.requireLocals
import app.morphe.util.RegisterLiveness
import app.morphe.util.addInstructions
import app.morphe.util.addInstructionsWithLabels
import app.morphe.util.getReference
import com.android.tools.smali.dexlib2.AccessFlags
import com.android.tools.smali.dexlib2.Opcode
import com.android.tools.smali.dexlib2.builder.BuilderOffsetInstruction
import com.android.tools.smali.dexlib2.iface.Method
import com.android.tools.smali.dexlib2.iface.instruction.FiveRegisterInstruction
import com.android.tools.smali.dexlib2.iface.instruction.OneRegisterInstruction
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

/** Sends a For You request, asking for the cached list first when it's the process's first one. */
internal object FeedCacheRequestFingerprint : Fingerprint(
    returnType = "V",
    // Both end in a full-width colon.
    filters = listOf(
        string("!isFeedCacheLoaded", StringComparisonType.STARTS_WITH),
        string(" ,useLocalCacheState", StringComparisonType.STARTS_WITH),
    ),
    custom = { method, _ -> method.parameterTypes.size == 1 && !AccessFlags.STATIC.isSet(method.accessFlags) },
)

/**
 * Where For You leaves the videos nobody saw as it closes. The holder is told apart by what its
 * own hand-over reports, and the write by its shape. On 48.3.3 it is LX/06Hf;->LJ.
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
 * after the panel has the list and before the list is drawn.
 *
 * TikTok remembers in two static flags that it asked for the cached list, and a process that
 * outlives the app's screen never asks again. [request] forgets both when the app was closed
 * since, for the plain first request only: past the tests for a page, a pull and a linked video.
 *
 * As For You closes, TikTok stashes the videos nobody saw, and the next first request takes them
 * before it asks for anything. [stash] is where they go in, and stays empty while the extension has
 * a list of its own. TikTok empties it through the same method, with null.
 *
 * [pager] is TikTok's video pager telling its listeners it went to another page. That's where the
 * extension hears the reader moved on, so the place is on the phone before the app is closed (#789).
 *
 * [fetch] asks the server for a page and answers with it, on one thread. The request says how the
 * page was asked for, which is how the extension knows one that starts the feed over from more
 * videos for under the list.
 *
 * Finds and checks everything first, and answers the writes.
 */
internal fun prepareKeepForYouList(
    load: MutableMethod,
    take: MutableMethod,
    delivery: MutableMethod,
    move: Method,
    request: MutableMethod,
    stash: MutableMethod,
    pager: MutableMethod,
    fetch: MutableMethod,
): () -> Unit {
    fun missing(what: String): Nothing = throw PatchException("$NAME: could not locate $what.")
    load.requireLocals(NAME, 1)
    stash.requireLocals(NAME, 1)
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

    val sending = request.implementation?.instructions?.toList() ?: missing("the For You request")
    val said = sending.indexOfFirst { it.getReference<StringReference>()?.string?.startsWith("!isFeedCacheLoaded") == true }
    val plain = (said - 1 downTo 2).firstOrNull { i ->
        sending[i].opcode == Opcode.IF_EQZ && sending[i - 1].opcode == Opcode.MOVE_RESULT &&
            sending[i - 2].getReference<MethodReference>()?.let {
                it.definingClass == "Landroid/text/TextUtils;" && it.name == "isEmpty"
            } == true
    } ?: missing("the plain first request")
    fun flag(i: Int) = sending[i].getReference<FieldReference>()
        ?.takeIf { it.definingClass == request.definingClass && it.type == "Z" }
    val asked = sending.indices.firstOrNull { it > said && sending[it].opcode == Opcode.SGET_BOOLEAN }
        ?.let(::flag) ?: missing("whether the cached list was asked for")
    val locked = sending.indices.firstOrNull { i ->
        i > said && sending[i].opcode == Opcode.SGET_BOOLEAN && flag(i)?.name.let { it != null && it != asked.name }
    }?.let(::flag) ?: missing("whether the request already waits for the cached list")
    val scratch = (sending[plain] as OneRegisterInstruction).registerA
    if (scratch > 15 || scratch in RegisterLiveness.of(request).liveInto(plain + 1)) {
        missing("a scratch register before the cached list is asked for")
    }
    if (sending.any { (it as? BuilderOffsetInstruction)?.target?.location?.index == plain + 1 }) {
        missing("the start of the cached list's part")
    }

    // The request's first two numbers are the feed it's for and the pull it answers.
    val asking = fetch.parameterTypes.singleOrNull()?.toString() ?: missing("the feed request")
    val numbers = fetch.implementation?.instructions?.mapNotNull { instruction ->
        instruction.takeIf { it.opcode == Opcode.IGET }?.getReference<FieldReference>()
            ?.takeIf { it.definingClass == asking && it.type == "I" }
    }?.distinctBy { it.name }.orEmpty()
    if (numbers.size != 2) missing("the pull a feed request answers")
    fetch.requireLocals(NAME, 1)
    if (fetch.implementation!!.registerCount > 16) missing("registers a feed request can be read with")

    return {
        fetch.addInstructions(
            0,
            """
                iget v0, p1, $asking->${numbers[1].name}:I
                invoke-static {v0}, $KEPT_FEED->asks(I)V
            """,
        )
        pager.addInstructions(0, "invoke-static {}, $KEPT_FEED->pageSelected()V")
        stash.addInstructionsWithLabels(
            0,
            """
                invoke-static {p1}, $KEPT_FEED->keepsItsOwn(Ljava/lang/Object;)Z
                move-result v0
                if-eqz v0, :tiktok_stashes
                return-void
            """,
            ExternalLabel("tiktok_stashes", stash.getInstruction(0)),
        )
        request.addInstructionsWithLabels(
            plain + 1,
            """
                invoke-static {}, $KEPT_FEED->opensAgain()Z
                move-result v$scratch
                if-eqz v$scratch, :tiktok_asks
                const/4 v$scratch, 0x0
                sput-boolean v$scratch, ${asked.definingClass}->${asked.name}:Z
                sput-boolean v$scratch, ${locked.definingClass}->${locked.name}:Z
            """,
            ExternalLabel("tiktok_asks", request.getInstruction(plain + 1)),
        )
        delivery.addInstructions(
            handoff + 1,
            """
                const-string v0, "${move.name}"
                invoke-static {p0, p1, v0}, $KEPT_FEED->arrived(Ljava/lang/Object;Ljava/util/List;Ljava/lang/String;)V
            """,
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

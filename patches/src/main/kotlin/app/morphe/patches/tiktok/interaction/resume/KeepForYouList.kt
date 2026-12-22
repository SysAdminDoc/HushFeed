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
import app.morphe.patches.tiktok.shared.requireLocals
import app.morphe.util.RegisterLiveness
import app.morphe.util.addInstructions
import app.morphe.util.addInstructionsWithLabels
import app.morphe.util.getReference
import com.android.tools.smali.dexlib2.AccessFlags
import com.android.tools.smali.dexlib2.Opcode
import com.android.tools.smali.dexlib2.iface.Method
import com.android.tools.smali.dexlib2.iface.instruction.FiveRegisterInstruction
import com.android.tools.smali.dexlib2.iface.instruction.OneRegisterInstruction
import com.android.tools.smali.dexlib2.iface.reference.FieldReference
import com.android.tools.smali.dexlib2.iface.reference.MethodReference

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
 * Finds and checks everything first, and answers the writes.
 */
internal fun prepareKeepForYouList(
    load: MutableMethod,
    take: MutableMethod,
    delivery: MutableMethod,
    move: Method,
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

    return {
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

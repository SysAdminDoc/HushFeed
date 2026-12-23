/*
 * Copyright 2026 Hushfeed contributors
 * https://github.com/SysAdminDoc/hushfeed
 */
package app.morphe.patches.tiktok.interaction.videooverlays

import app.morphe.patcher.patch.PatchException
import app.morphe.patcher.util.proxy.mutableTypes.MutableMethod
import app.morphe.patches.tiktok.shared.checkBooleanWhenOn
import app.morphe.patches.tiktok.shared.returnBooleanWhenOn
import app.morphe.util.addInstruction
import app.morphe.util.getReference
import com.android.tools.smali.dexlib2.Opcode
import com.android.tools.smali.dexlib2.iface.ClassDef
import com.android.tools.smali.dexlib2.iface.instruction.OneRegisterInstruction
import com.android.tools.smali.dexlib2.iface.reference.MethodReference

/**
 * The "Contains AI-generated media" line under a video's caption (#777), and the same line on a
 * video that's an advert. Each is a trigger answering the trigger base's one question. TikTok's two
 * AI banners at the bottom of a video come from the video's own banner list instead, which the feed
 * filter's banner hook reads.
 */
internal val AI_LABEL_TRIGGERS = listOf(
    "Lcom/ss/android/ugc/feed/platform/cell/interact/info/bottomlabel/label/AIGCBottomLabelTriggerAssem;",
    "Lcom/ss/android/ugc/aweme/commercialize/feed/assem/bottomlabel/AdAIGCBottomLabelTriggerAssem;",
)
internal const val AI_LABEL_SWITCH = "Lapp/morphe/extension/tiktok/feed/FeedOverlayControls;->aiLabelHidden()Z"

/** Both label triggers' answers to [base]'s mount question; [methodsOf] lists a class's methods, or null. */
internal fun resolveAiLabels(
    patch: String,
    base: ClassDef,
    methodsOf: (String) -> Iterable<MutableMethod>?,
): List<MutableMethod> {
    val question = mountQuestionName(base)
        ?: throw PatchException("$patch: $CELL_TRIGGER no longer has one question deciding a mount.")
    return AI_LABEL_TRIGGERS.map { type ->
        methodsOf(type)?.mountAnswer(question) ?: throw PatchException("$patch: $type doesn't answer $question.")
    }.onEach { it.checkBooleanWhenOn(patch) }
}

/** With Hide the AI label on both answer false, which is what a video with no such label gets. */
internal fun List<MutableMethod>.dropAiLabels(patch: String) =
    forEach { it.returnBooleanWhenOn(patch, AI_LABEL_SWITCH, false) }

internal const val CELL_PIECE_ANSWERED =
    "Lapp/morphe/extension/tiktok/feed/FeedCellPieces;->answered(Ljava/lang/Object;I)V"

/** Where [base] itself asks its [question] and keeps the answer: the one method that calls it. */
internal fun mountAsker(base: ClassDef, methods: Iterable<MutableMethod>, question: String): Pair<MutableMethod, Int>? =
    methods.mapNotNull { method ->
        val instructions = method.implementation?.instructions?.toList() ?: return@mapNotNull null
        val asked = instructions.withIndex().filter { (_, instruction) ->
            instruction.opcode == Opcode.INVOKE_VIRTUAL &&
                instruction.getReference<MethodReference>()?.let {
                    it.definingClass == base.type && it.name == question && it.returnType == "Z"
                } == true
        }.map { it.index }.singleOrNull() ?: return@mapNotNull null
        if (instructions.getOrNull(asked + 1)?.opcode == Opcode.MOVE_RESULT) method to asked + 1 else null
    }.singleOrNull()

/**
 * Tells the extension each time a trigger's question is answered, for the diagnostics export: which
 * bars, labels and buttons TikTok wanted on the videos it showed, by TikTok's own class names. A
 * report about a button nobody here has been served then says what the button is.
 */
internal fun reportCellPieces(patch: String, base: ClassDef, methods: Iterable<MutableMethod>) {
    val question = mountQuestionName(base)
        ?: throw PatchException("$patch: $CELL_TRIGGER no longer has one question deciding a mount.")
    val (method, result) = mountAsker(base, methods, question)
        ?: throw PatchException("$patch: $CELL_TRIGGER doesn't ask $question in one place.")
    val implementation = method.implementation!!
    val answer = (implementation.instructions[result] as OneRegisterInstruction).registerA
    val self = implementation.registerCount - 2
    if (answer > 15 || self > 15) throw PatchException("$patch: $CELL_TRIGGER keeps its answer in v$answer.")
    method.addInstruction(result + 1, "invoke-static {v$self, v$answer}, $CELL_PIECE_ANSWERED")
}

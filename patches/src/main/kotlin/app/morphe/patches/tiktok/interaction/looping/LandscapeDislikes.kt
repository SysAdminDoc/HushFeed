/*
 * Copyright 2026 Hushfeed contributors
 * https://github.com/SysAdminDoc/hushfeed
 */
package app.morphe.patches.tiktok.interaction.looping

import app.morphe.patches.tiktok.misc.optimizer.isBranchTarget
import app.morphe.util.addInstruction
import app.morphe.util.addInstructions
import app.morphe.util.getReference
import com.android.tools.smali.dexlib2.Opcode
import com.android.tools.smali.dexlib2.iface.ClassDef
import com.android.tools.smali.dexlib2.iface.instruction.OneRegisterInstruction
import com.android.tools.smali.dexlib2.iface.instruction.TwoRegisterInstruction
import com.android.tools.smali.dexlib2.iface.reference.FieldReference
import com.android.tools.smali.dexlib2.iface.reference.MethodReference

internal const val LANDSCAPE_DISLIKES = "Lapp/morphe/extension/tiktok/interaction/LandscapeDislikes;"
private const val COMPONENT = "Lcom/ss/android/ugc/aweme/feed/landscape/component/"
private const val DISLIKE = "${COMPONENT}LandscapeDislikeComponent;"
private const val PAGES = "${COMPONENT}LandscapeFeedDataLoadLogicComponent;"
private const val RECOMMENDED = "Lcom/ss/android/ugc/aweme/feed/landscape/viewmodels/LandscapeFYPViewModel;"
private const val MODEL = "Lcom/ss/android/ugc/aweme/detail/vm/BaseDetailShareVM;"
private const val LIST = "Ljava/util/List;"

/** Not interested reaches the player as an event holding the video, whichever way it then goes. */
private fun ClassDef.notInterested(): LandscapeHook {
    val method = methods.single { it.name == "onDeleteAwemeEvent" && it.parameterTypes.size == 1 }
    val event = method.parameterTypes.single().toString()
    val video = method.implementation!!.instructions.mapNotNull { it.getReference<FieldReference>() }
        .filter { it.definingClass == event && it.type == FULL_SCREEN_VIDEO }.distinct().single()
    // At the top every local is free. The method has six, below the component and the event.
    val registers = method.implementation!!.registerCount
    check(registers in 3..16 && !method.isBranchTarget(0))
    return LandscapeHook(method) {
        it.addInstructions(0, """
            iget-object v0, p1, $event->${video.name}:$FULL_SCREEN_VIDEO
            invoke-static {v0}, $LANDSCAPE_DISLIKES->notInterested(Ljava/lang/Object;)V
        """)
    }
}

/**
 * TikTok moves to the next video only for the accounts its experiment picked, and closes the
 * player for the rest. The experiment has other readers, so only this answer is changed. A
 * player left with no videos still closes further down.
 */
private fun ClassDef.staysOpen(): LandscapeHook {
    val method = methods.single { it.name == "onDeleteAwemeEvent" && it.parameterTypes.size == 1 }
    val code = method.implementation!!.instructions.toList()
    val at = code.indices.single {
        val call = code[it].getReference<MethodReference>()
        code[it].opcode == Opcode.INVOKE_STATIC && call?.returnType == "Z" && call.parameterTypes.isEmpty()
    }
    val answer = (code[at + 1] as OneRegisterInstruction).registerA
    check(code[at + 1].opcode == Opcode.MOVE_RESULT && code[at + 2].opcode == Opcode.IF_EQZ &&
        (code[at + 2] as OneRegisterInstruction).registerA == answer && answer < 16 &&
        !method.isBranchTarget(at + 2))
    return LandscapeHook(method) {
        it.addInstructions(at + 2, """
            invoke-static {v$answer}, $LANDSCAPE_DISLIKES->staysOpen(Z)Z
            move-result v$answer
        """)
    }
}

/** The recommended list puts the video it was opened on in first, before it asks for anything. */
private fun ClassDef.openedVideo(): LandscapeHook {
    val method = methods.single { it.name == "onPrepared" && it.parameterTypes.isEmpty() }
    val code = method.implementation!!.instructions.toList()
    val at = code.indices.single {
        code[it].opcode == Opcode.IGET_OBJECT && code[it].getReference<FieldReference>()?.type == FULL_SCREEN_VIDEO
    }
    val video = (code[at] as TwoRegisterInstruction).registerA
    check(video < 16 && !method.isBranchTarget(at + 1))
    return LandscapeHook(method) {
        it.addInstruction(at + 1, "invoke-static {v$video}, $LANDSCAPE_DISLIKES->opened(Ljava/lang/Object;)V")
    }
}

/** Each load hands over the list's every video, and the ones the pager doesn't hold go in as new. */
private fun ClassDef.nextPage(): LandscapeHook {
    val method = methods.single { candidate ->
        candidate.returnType == "V" &&
            candidate.parameterTypes.map(CharSequence::toString) == listOf(LIST, "Z", "Z") &&
            candidate.implementation?.instructions?.any { instruction ->
                val call = instruction.getReference<MethodReference>()
                instruction.opcode == Opcode.INVOKE_STATIC && call?.definingClass == type &&
                    call.returnType == LIST && call.parameterTypes.map(CharSequence::toString) == listOf(LIST, LIST)
            } == true
    }
    val model = fields.single { it.type == MODEL }
    check(method.implementation!!.registerCount in 5..16 && !method.isBranchTarget(0))
    return LandscapeHook(method) {
        it.addInstructions(0, """
            iget-object v0, p0, $type->${model.name}:$MODEL
            instance-of v0, v0, $RECOMMENDED
            invoke-static {p1, v0}, $LANDSCAPE_DISLIKES->without(${LIST}Z)$LIST
            move-result-object p1
        """)
    }
}

internal fun landscapeDislikeHooks(lookup: (String) -> ClassDef) = listOf(
    // Installed first, while the indexes it read are still TikTok's own.
    lookup(DISLIKE).staysOpen(),
    lookup(DISLIKE).notInterested(),
    lookup(RECOMMENDED).openedVideo(),
    lookup(PAGES).nextPage(),
)

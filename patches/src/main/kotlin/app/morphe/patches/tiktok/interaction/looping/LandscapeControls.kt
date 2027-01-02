/*
 * Copyright 2026 Hushfeed contributors
 * https://github.com/SysAdminDoc/hushfeed
 */
package app.morphe.patches.tiktok.interaction.looping

import app.morphe.patcher.patch.PatchException
import app.morphe.patcher.patch.classDefBy
import app.morphe.patcher.patch.classDefByStrings
import app.morphe.patcher.patch.mutableClassDefBy
import app.morphe.patcher.util.proxy.mutableTypes.MutableMethod
import app.morphe.patches.tiktok.interaction.gesture.LANDSCAPE_CELL
import app.morphe.patches.tiktok.interaction.sharesheet.resolveSharePanel
import app.morphe.patches.tiktok.interaction.sharesheet.sharePanelRows
import app.morphe.util.addInstruction
import app.morphe.util.addInstructions
import app.morphe.util.addInstructionsAtControlFlowLabel
import app.morphe.util.findMutableMethodOf
import app.morphe.util.getReference
import com.android.tools.smali.dexlib2.Opcode
import com.android.tools.smali.dexlib2.iface.ClassDef
import com.android.tools.smali.dexlib2.iface.Method
import com.android.tools.smali.dexlib2.iface.instruction.FiveRegisterInstruction
import com.android.tools.smali.dexlib2.iface.instruction.OneRegisterInstruction
import com.android.tools.smali.dexlib2.iface.reference.FieldReference
import com.android.tools.smali.dexlib2.iface.reference.MethodReference
import com.android.tools.smali.dexlib2.iface.reference.StringReference
import com.android.tools.smali.dexlib2.iface.reference.TypeReference

internal const val LANDSCAPE_CONTROLS = "Lapp/morphe/extension/tiktok/interaction/LandscapeControls;"
private const val LANDSCAPE = "Lcom/ss/android/ugc/aweme/feed/landscape/"
private const val SERVICE = "${LANDSCAPE}service/LandscapeFeedServiceImpl;"
private const val CLEAN = "${LANDSCAPE}cell/assem/clean/LandscapeCellCleanModeAssem;"
private const val CLEAN_MODEL = "${LANDSCAPE}cell/assem/clean/LandscapeCellCleanModeViewModel;"
private const val FAVORITES = "Lcom/ss/android/ugc/aweme/feed/favorite/VideoFavoriteVM;"
private const val COLLECT = "Lcom/ss/android/ugc/aweme/favorites/agents/abilities/ICollect;"

internal class LandscapeHook(val method: Method, val install: (MutableMethod) -> Unit)

/** Leave the shared predicate untouched. The viewer also uses it to reject unsuitable recommendations. */
private fun ClassDef.buttonGate(playable: MethodReference): LandscapeHook {
    val (method, at) = methods.flatMap { method ->
        if (method.returnType != "Z") return@flatMap emptyList()
        method.implementation?.instructions?.mapIndexedNotNull { i, instruction ->
            if (instruction.opcode == Opcode.INVOKE_STATIC &&
                instruction.getReference<MethodReference>() == playable) method to i else null
        }.orEmpty()
    }.singleOrNull() ?: throw PatchException("Full screen button: expected one viewer check in $type")
    val code = method.implementation!!.instructions.toList()
    val post = (code[at] as FiveRegisterInstruction).registerC
    val answer = (code[at + 1] as OneRegisterInstruction).registerA
    check(code[at + 1].opcode == Opcode.MOVE_RESULT && answer < 16)
    // The entrance reuses v0 first for the video and then for the answer. Only borrow v1
    // when the check ends the method, so no subsequent native code can need its old value.
    val video = if (post == answer) {
        check(post == 0 && method.parameterTypes.isEmpty() && method.implementation!!.registerCount >= 3 &&
            code[at - 1].opcode == Opcode.MOVE_RESULT_OBJECT &&
            (code[at - 1] as OneRegisterInstruction).registerA == post &&
            code.lastIndex == at + 2 && code.last().opcode == Opcode.RETURN &&
            (code.last() as OneRegisterInstruction).registerA == answer)
        1
    } else post
    return LandscapeHook(method) {
        it.addInstructions(at + 2, """
            invoke-static {v$answer, v$video}, $LANDSCAPE_CONTROLS->offer(ZLjava/lang/Object;)Z
            move-result v$answer
        """)
        if (video != post) it.addInstruction(at, "move-object v$video, v$post")
    }
}

/** Keep the exact view TikTok wires to the full screen action. Video overlays can prepend
 * their own onViewCreated hook, so resolve the listener assignment at installation time. */
private fun ClassDef.entrance(): LandscapeHook {
    val create = methods.single { it.name == "onViewCreated" &&
        it.parameterTypes.map(CharSequence::toString) == listOf("Landroid/view/View;") }
    return LandscapeHook(create) { mutable ->
        val code = mutable.implementation!!.instructions.toList()
        val at = code.indices.single { i ->
            val method = code[i].getReference<MethodReference>()
            code[i].opcode == Opcode.INVOKE_STATIC && method?.parameterTypes?.map(CharSequence::toString) ==
                listOf("Landroid/view/View\$OnClickListener;", "Landroid/view/View;")
        }
        val click = code[at] as FiveRegisterInstruction
        val listener = code[at - 1].getReference<MethodReference>()!!
        check(code[at - 1].opcode == Opcode.INVOKE_DIRECT && listener.name == "<init>" &&
            listener.parameterTypes.map(CharSequence::toString) == listOf(type) &&
            (code[at - 1] as FiveRegisterInstruction).registerC == click.registerC)
        val cell = (code[at - 1] as FiveRegisterInstruction).registerD
        mutable.addInstruction(at + 1,
            "invoke-static {v$cell, v${click.registerD}}, $LANDSCAPE_CONTROLS->entrance(Ljava/lang/Object;Landroid/view/View;)V")
    }
}

/** The ordinary first frame can show the title for three seconds. Take TikTok's immediate
 * FULL_CLEAN branch instead. The earlier screen-recording guard and tap gestures stay native. */
private fun ClassDef.cleanMode(): LandscapeHook {
    val method = methods.single { candidate ->
        candidate.returnType == "V" && candidate.parameterTypes.isEmpty() &&
            candidate.implementation?.instructions?.any { it.getReference<FieldReference>()?.name == "TITLE_CLEAN" } == true
    }
    val code = method.implementation!!.instructions.toList()
    val full = code.indexOfFirst { it.getReference<FieldReference>()?.name == "FULL_CLEAN" }
    val title = code.indexOfFirst { it.getReference<FieldReference>()?.name == "TITLE_CLEAN" }
    check(full >= 0 && title > full)
    val at = (full until title).single { i ->
        code[i].opcode == Opcode.INVOKE_STATIC && code[i].getReference<MethodReference>()?.returnType == "Z" &&
            code[i + 1].opcode == Opcode.MOVE_RESULT && code[i + 2].opcode == Opcode.CONST_4 &&
            code[i + 3].opcode == Opcode.CONST_4 && code[i + 4].opcode == Opcode.IF_EQZ
    }
    val answer = (code[at + 1] as OneRegisterInstruction).registerA
    check((code[at + 4] as OneRegisterInstruction).registerA == answer && answer < 16)
    return LandscapeHook(method) {
        it.addInstructions(at + 2, """
            invoke-static {v$answer}, $LANDSCAPE_CONTROLS->showTitle(Z)Z
            move-result v$answer
        """)
    }
}

/** The share button already tells this cell's view model to show its controls. Capture the
 * two method names from that branch, so Exit can repeat it even after the native timer ran. */
private fun ClassDef.controls(model: ClassDef): LandscapeHook {
    val event = methods.single { it.name == "onChanged" && it.parameterTypes.size == 1 }
    val code = event.implementation!!.instructions.toList()
    val share = code.indices.single { code[it].getReference<StringReference>()?.string == "video_share_click" }
    val getter = code[share + 4].getReference<MethodReference>()!!
    val show = code[share + 6].getReference<MethodReference>()!!
    check(code[share + 3].opcode == Opcode.IF_EQZ && code[share + 4].opcode == Opcode.INVOKE_VIRTUAL &&
        getter.definingClass == type && getter.parameterTypes.isEmpty() && getter.returnType == model.type &&
        code[share + 5].opcode == Opcode.MOVE_RESULT_OBJECT && code[share + 6].opcode == Opcode.INVOKE_VIRTUAL &&
        (code[share + 5] as OneRegisterInstruction).registerA == (code[share + 6] as FiveRegisterInstruction).registerC &&
        show.definingClass == model.type && show.parameterTypes.isEmpty() && show.returnType == "V" &&
        model.methods.single { it == show }.implementation!!.instructions.any {
            it.getReference<FieldReference>()?.name == "NO_CLEAN"
        }) { "Full screen: the share button no longer restores the controls" }
    val create = methods.single { it.name == "onViewCreated" &&
        it.parameterTypes.map(CharSequence::toString) == listOf("Landroid/view/View;") }
    // p0 and p1 are above v15 in 48.4.2. Four locals are free until the first instruction.
    check(create.implementation!!.registerCount >= 6)
    return LandscapeHook(create) {
        it.addInstructions(0, """
            move-object/from16 v0, p0
            move-object/from16 v1, p1
            const-string v2, "${getter.name}"
            const-string v3, "${show.name}"
            invoke-static {v0, v1, v2, v3}, $LANDSCAPE_CONTROLS->controls(Ljava/lang/Object;Landroid/view/View;Ljava/lang/String;Ljava/lang/String;)V
        """)
    }
}

/** The clean-mode assem only exists when TikTok's landscape experiment turns it on, and on the
 * S22 it was off, so the controls hook above never ran (#732). Then the cell runs its own
 * controls, and binding, selecting and leaving a video all reset them to shown through one
 * method, the only no-argument one reading both IS_LANDSCAPE_CLEAN and IS_NOT_CLEAN (48.4.2
 * LLLFF). Clear display hides them again at each of its returns, before they can be drawn. */
private fun ClassDef.controlsReset(): LandscapeHook {
    val method = methods.singleOrNull { candidate ->
        val fields = candidate.implementation?.instructions?.mapNotNull {
            it.getReference<FieldReference>()?.name
        }?.toSet() ?: emptySet()
        candidate.returnType == "V" && candidate.parameterTypes.isEmpty() &&
            fields.containsAll(listOf("IS_LANDSCAPE_CLEAN", "IS_NOT_CLEAN"))
    } ?: throw PatchException("Full screen: expected one controls reset in $type")
    return LandscapeHook(method) {
        // Last to first, so an earlier insert doesn't move a later return. Its last return is where
        // the loop showing the controls ends up, so the call has to take over that label.
        val code = it.implementation!!.instructions.toList()
        for (at in code.indices.reversed()) if (code[at].opcode == Opcode.RETURN_VOID) {
            it.addInstructionsAtControlFlowLabel(at,
                "invoke-static/range {p0 .. p0}, $LANDSCAPE_CONTROLS->controlsReset(Ljava/lang/Object;)V")
        }
    }
}

/** The fifth register at ICollect.collect holds the completion callback. The previous callback
 * receives errors. Uncollect and optimistic local UI changes don't pass through here. */
private fun ClassDef.saveCallback(): String {
    val (code, at) = methods.flatMap { method ->
        val code = method.implementation?.instructions?.toList() ?: return@flatMap emptyList()
        code.indices.mapNotNull { i ->
            val call = code[i].getReference<MethodReference>()
            if (call?.definingClass == COLLECT && call.name == "collect") code to i else null
        }
    }.single()
    val call = code[at] as FiveRegisterInstruction
    check(call.registerCount == 5 && code[at - 1].opcode == Opcode.INVOKE_DIRECT &&
        (code[at - 1] as FiveRegisterInstruction).registerC == call.registerG)
    return code.take(at).last {
        it.opcode == Opcode.NEW_INSTANCE && (it as OneRegisterInstruction).registerA == call.registerG
    }.getReference<TypeReference>()!!.type
}

private fun ClassDef.confirmedSave(playable: MethodReference): LandscapeHook {
    val method = methods.single { it.name == "invoke" && it.parameterTypes.size == 2 }
    val code = method.implementation!!.instructions.toList()
    // Both checks ask whether this is the landscape activity. Only the first runs for all
    // successful saves, after the failed save and quick collection callbacks have returned.
    val checks = code.indices.filter { i ->
        val ref = code[i].getReference<MethodReference>()
        ref?.definingClass == playable.definingClass && ref.returnType == "Z" &&
            ref.parameterTypes.map(CharSequence::toString) == listOf("Landroid/content/Context;")
    }
    check(checks.size == 2)
    val at = checks.first()
    check(code.take(at).any { it.getReference<StringReference>()?.string == "click_bubble_more_create" } &&
        code.take(at).any { it.opcode == Opcode.RETURN_OBJECT } &&
        code[at].opcode == Opcode.INVOKE_STATIC && code[at + 1].opcode == Opcode.MOVE_RESULT)
    val context = (code[at] as FiveRegisterInstruction).registerC
    val id = method.implementation!!.registerCount - 2
    check(id in 0..15 && code.take(at).none {
        it.opcode.setsRegister() && (it as? OneRegisterInstruction)?.registerA == id
    })
    return LandscapeHook(method) {
        it.addInstruction(at, "invoke-static {v$context, v$id}, $LANDSCAPE_CONTROLS->saved(Landroid/content/Context;Ljava/lang/Object;)V")
    }
}

internal fun landscapeHooks(playable: MethodReference, panel: Method, lookup: (String) -> ClassDef) = listOf(
    lookup(SERVICE).buttonGate(playable),
    lookup(FULL_SCREEN_ENTRANCE).buttonGate(playable),
    lookup(FULL_SCREEN_ENTRANCE).entrance(),
    lookup(CLEAN).cleanMode(),
    lookup(CLEAN).controls(lookup(CLEAN_MODEL)),
    lookup(LANDSCAPE_CELL).controlsReset(),
    lookup(lookup(FAVORITES).saveCallback()).confirmedSave(playable),
    LandscapeHook(panel) { mutable ->
        mutable.sharePanelRows().asReversed().forEach { row ->
            mutable.addInstruction(row.castIndex + 1,
                "invoke-static/range {p0 .. p0}, $LANDSCAPE_CONTROLS->menu(Landroid/view/View;)V")
        }
    },
)

internal fun hookLandscapeControls(playable: MethodReference) {
    val panel = resolveSharePanel(classDefByStrings("share_panel_action"))
    for (hook in landscapeHooks(playable, panel) { classDefBy(it) } + landscapeDislikeHooks { classDefBy(it) } +
        landscapeSignalHook { classDefBy(it) } +
        landscapeHoldHooks(LandscapeLongPressFingerprint.originalClassDef, LandscapeLongPressFingerprint.originalMethod)) {
        hook.install(mutableClassDefBy(hook.method.definingClass).findMutableMethodOf(hook.method))
    }
}

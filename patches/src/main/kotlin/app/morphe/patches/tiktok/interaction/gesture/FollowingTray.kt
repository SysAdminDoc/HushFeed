/*
 * Copyright 2026 Hushfeed contributors
 * https://github.com/SysAdminDoc/hushfeed
 */
package app.morphe.patches.tiktok.interaction.gesture

import app.morphe.patcher.extensions.InstructionExtensions.getInstruction
import app.morphe.patcher.patch.PatchException
import app.morphe.patcher.patch.classDefBy
import app.morphe.patcher.patch.mutableClassDefBy
import app.morphe.patches.tiktok.interaction.videooverlays.SKYLIGHT_VIEW_MODEL
import app.morphe.util.addInstruction
import app.morphe.util.addInstructions
import app.morphe.util.findMutableMethodOf
import com.android.tools.smali.dexlib2.Opcode
import com.android.tools.smali.dexlib2.iface.ClassDef
import com.android.tools.smali.dexlib2.iface.Method
import com.android.tools.smali.dexlib2.iface.instruction.FiveRegisterInstruction
import com.android.tools.smali.dexlib2.iface.instruction.NarrowLiteralInstruction
import com.android.tools.smali.dexlib2.iface.instruction.ReferenceInstruction
import com.android.tools.smali.dexlib2.iface.reference.MethodReference
import com.android.tools.smali.dexlib2.iface.reference.TypeReference

/**
 * The owner of the stories tray on Following (TikTok's "skylight"). It keeps its name; its
 * methods are renamed on every build.
 */
internal const val SKYLIGHT_MASK = "Lcom/ss/android/ugc/aweme/base/ui/assem/FeedSkylightMaskAssem;"

/** TikTok's calls on the tray: its view model, whether it's open, and open or fold it. */
internal data class TrayCalls(val viewModel: MethodReference, val shown: MethodReference, val show: MethodReference)

/** Where the owner hands its feed's view the controller of the tray's gestures, and that controller. */
internal fun Method.trayListenerSite(): Pair<Int, String>? {
    val ops = implementation?.instructions?.toList() ?: return null
    val controller = ops.filter { it.opcode == Opcode.NEW_INSTANCE }
        .map { ((it as ReferenceInstruction).reference as TypeReference).type }.singleOrNull() ?: return null
    val index = ops.indices.singleOrNull { i ->
        ops[i].opcode == Opcode.INVOKE_VIRTUAL &&
            ((ops[i] as ReferenceInstruction).reference as MethodReference).name == "setListener"
    } ?: return null
    return index to controller
}

/**
 * The controller's plain fold, what an upward swipe on the feed runs: is the tray open, then
 * fold it, and nothing else. The tap that can also enter a LIVE and the toggle call more.
 */
internal fun ClassDef.trayCalls(): TrayCalls? = methods.mapNotNull { method ->
    if (method.returnType != "V" || method.parameterTypes.isNotEmpty()) return@mapNotNull null
    val ops = method.implementation?.instructions?.toList() ?: return@mapNotNull null
    val calls = ops.mapNotNull { (it as? ReferenceInstruction)?.reference as? MethodReference }
    val fits = calls.size == 3 &&
        calls[0].takes(SKYLIGHT_MASK, SKYLIGHT_VIEW_MODEL) &&
        calls[1].takes(SKYLIGHT_VIEW_MODEL, "Z") &&
        calls[2].takes(SKYLIGHT_MASK, "V", "Z") &&
        ops.filterIsInstance<NarrowLiteralInstruction>().map { it.narrowLiteral } == listOf(0)
    if (fits) TrayCalls(calls[0], calls[1], calls[2]) else null
}.singleOrNull()

private fun MethodReference.takes(owner: String, returns: String, vararg parameters: String) =
    definingClass == owner && returnType == returns && parameterTypes.map { it.toString() } == parameters.toList()

/**
 * Hands each tray's owner and its feed's view to the extension, and fills in the extension's two
 * calls on it, so a left swipe set to comments can fold the tray before it presses (#445).
 */
internal fun hookStoriesTray(extension: String) {
    val created = classDefBy(SKYLIGHT_MASK).methods.singleOrNull {
        it.name == "onViewCreated" && it.returnType == "V"
    } ?: throw PatchException("Swipe left: the stories tray's owner has no onViewCreated.")
    val (index, controller) = created.trayListenerSite()
        ?: throw PatchException("Swipe left: the stories tray's gesture controller moved.")
    val calls = classDefBy(controller).trayCalls()
        ?: throw PatchException("Swipe left: the stories tray's own fold moved.")
    val bridges = mutableClassDefBy(extension)
    bridges.methods.single { it.name == "isTrayShown" }.addInstructions(0, """
        check-cast p0, $SKYLIGHT_MASK
        invoke-virtual { p0 }, $SKYLIGHT_MASK->${calls.viewModel.name}()$SKYLIGHT_VIEW_MODEL
        move-result-object p0
        invoke-virtual { p0 }, $SKYLIGHT_VIEW_MODEL->${calls.shown.name}()Z
        move-result p0
        return p0
    """)
    bridges.methods.single { it.name == "showTray" }.addInstructions(0, """
        check-cast p0, $SKYLIGHT_MASK
        invoke-virtual { p0, p1 }, $SKYLIGHT_MASK->${calls.show.name}(Z)V
        return-void
    """)
    mutableClassDefBy(SKYLIGHT_MASK).findMutableMethodOf(created).apply {
        val view = getInstruction<FiveRegisterInstruction>(index).registerC
        addInstruction(index, "invoke-static { p0, v$view }, " +
            "$extension->registerTray(Ljava/lang/Object;Landroid/view/View;)V")
    }
}

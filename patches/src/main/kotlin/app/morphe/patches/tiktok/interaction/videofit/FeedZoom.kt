/*
 * Copyright 2026 Hushfeed contributors
 * https://github.com/SysAdminDoc/hushfeed
 */
package app.morphe.patches.tiktok.interaction.videofit

import app.morphe.patcher.util.proxy.mutableTypes.MutableClass
import app.morphe.patcher.util.proxy.mutableTypes.MutableMethod
import app.morphe.patcher.util.smali.ExternalLabel
import app.morphe.patcher.extensions.InstructionExtensions.getInstruction
import app.morphe.patches.tiktok.shared.requireLocals
import app.morphe.util.addInstructions
import app.morphe.util.addInstructionsWithLabels
import app.morphe.util.getReference
import com.android.tools.smali.dexlib2.Opcode
import com.android.tools.smali.dexlib2.iface.ClassDef
import com.android.tools.smali.dexlib2.iface.Method
import com.android.tools.smali.dexlib2.iface.instruction.FiveRegisterInstruction
import com.android.tools.smali.dexlib2.iface.instruction.NarrowLiteralInstruction
import com.android.tools.smali.dexlib2.iface.instruction.OneRegisterInstruction
import com.android.tools.smali.dexlib2.iface.reference.FieldReference
import com.android.tools.smali.dexlib2.iface.reference.MethodReference
import com.android.tools.smali.dexlib2.iface.reference.TypeReference

/** The feed cell's pinch, which kept its name. Its zoom helper didn't. */
internal const val FEED_PINCH = "Lcom/ss/android/ugc/feed/platform/cell/pinch/PinchComponent;"
private const val ZOOM = "Lapp/morphe/extension/tiktok/interaction/FeedZoom;"
private val HELPER_MADE_FROM = listOf("Landroid/content/Context;", "Z", "Z")

private fun Method.takesNothing() = returnType == "V" && parameterTypes.isEmpty()

private fun Method.code() = implementation?.instructions?.toList().orEmpty()

/**
 * The zoom helper's parts: [keep], whether a zoomed view stays zoomed; [placed], whether it noted where
 * the view stood before the pinch; [cancel], which ends a pinch in progress; and [reset], which puts the
 * view back to its own size and to where it stood.
 */
internal class ZoomHelper(val keep: FieldReference, val placed: FieldReference, val cancel: Method, val reset: Method)

internal fun ClassDef.zoomHelper(): ZoomHelper {
    val made = methods.single { it.name == "<init>" && it.parameterTypes.map(CharSequence::toString) == HELPER_MADE_FROM }
    val keep = made.code().single {
        it.opcode == Opcode.IPUT_BOOLEAN && (it as OneRegisterInstruction).registerA == made.implementation!!.registerCount - 2
    }.getReference<FieldReference>()!!
    val touch = methods.single {
        it.returnType == "Z" && it.parameterTypes.map(CharSequence::toString) == listOf("Landroid/view/MotionEvent;")
    }
    val placed = touch.code().single { it.opcode == Opcode.IPUT_BOOLEAN }.getReference<FieldReference>()!!
    val cancel = methods.single { method ->
        method.takesNothing() && method.code().any {
            it.getReference<MethodReference>()?.let { call ->
                call.definingClass == "Landroid/view/MotionEvent;" && call.name == "setAction"
            } == true
        }
    }
    val reset = methods.single { method ->
        method.takesNothing() && method.code().any {
            it.opcode == Opcode.NEW_INSTANCE && it.getReference<TypeReference>()?.type == "Landroid/graphics/PointF;"
        }
    }
    return ZoomHelper(keep, placed, cancel, reset)
}

/** Where the feed's pinch makes its helper, the register both its answers share, and where it reads the smallest size. */
internal class ZoomMade(val at: Int, val answer: Int, val helper: String, val smallest: Int)

internal fun Method.zoomMade(): ZoomMade {
    val code = implementation!!.instructions.toList()
    val at = code.indices.single {
        val call = code[it].getReference<MethodReference>()
        code[it].opcode == Opcode.INVOKE_DIRECT && call?.name == "<init>" &&
            call.parameterTypes.map(CharSequence::toString) == HELPER_MADE_FROM
    }
    val call = code[at] as FiveRegisterInstruction
    check(call.registerE == call.registerF) { "the feed's zoom takes its two answers from two registers" }
    val no = code[at - 1]
    check(no is NarrowLiteralInstruction && no.narrowLiteral == 0 && (no as OneRegisterInstruction).registerA == call.registerE) {
        "the feed's zoom no longer says no to staying"
    }
    // The register holds the answer from here on, so the next to touch it has to write it.
    val next = code.drop(at + 1).first { it is OneRegisterInstruction && it.registerA == call.registerE }
    check(next.opcode == Opcode.NEW_INSTANCE) { "the feed's zoom reads its answer again" }
    val smallest = code.indices.single {
        code[it].opcode == Opcode.IGET && code[it].getReference<FieldReference>()?.name == "minScale"
    }
    return ZoomMade(at, call.registerE, code[at].getReference<MethodReference>()!!.definingClass, smallest)
}

/** The two ways a video leaves its cell: swiped away, which ends a pinch, and taken off the cell. */
internal fun ClassDef.zoomLeaves(cancel: Method): List<Method> {
    val away = methods.single { method ->
        method.takesNothing() && method.code().any {
            it.getReference<MethodReference>()?.let { call ->
                call.definingClass == cancel.definingClass && call.name == cancel.name && call.parameterTypes.isEmpty()
            } == true
        }
    }
    return listOf(away, methods.single { it.name == "unBind" && it.takesNothing() })
}

/**
 * #732. Has the feed's pinch leave a video zoomed when the switch asks. Every check runs here, and what
 * comes back writes.
 */
internal fun feedZoom(pinch: MutableClass, lookup: (String) -> ClassDef): () -> Unit {
    val created = pinch.methods.single { it.name == "onViewCreated" }
    val made = created.zoomMade()
    val helper = lookup(made.helper).zoomHelper()
    val field = pinch.fields.single { it.type == made.helper }
    val leaves = pinch.zoomLeaves(helper.cancel).map { leave -> leave as MutableMethod }
    leaves.forEach { it.requireLocals("Fit video to the screen", 2) }
    val smallest = created.getInstruction<OneRegisterInstruction>(made.smallest).registerA
    return {
        created.addInstructions(
            made.smallest + 1,
            """
                invoke-static { v$smallest }, $ZOOM->smallest(F)F
                move-result v$smallest
            """,
        )
        created.addInstructions(
            made.at,
            """
                invoke-static { }, $ZOOM->stays()Z
                move-result v${made.answer}
            """,
        )
        leaves.forEach { leave ->
            leave.addInstructionsWithLabels(
                0,
                """
                    iget-object v0, p0, $FEED_PINCH->${field.name}:${made.helper}
                    if-eqz v0, :morphe_zoom_left
                    iget-boolean v1, v0, ${made.helper}->${helper.keep.name}:Z
                    if-eqz v1, :morphe_zoom_left
                    iget-boolean v1, v0, ${made.helper}->${helper.placed.name}:Z
                    if-eqz v1, :morphe_zoom_left
                    invoke-virtual { v0 }, ${made.helper}->${helper.cancel.name}()V
                    invoke-virtual { v0 }, ${made.helper}->${helper.reset.name}()V
                """,
                ExternalLabel("morphe_zoom_left", leave.getInstruction(0)),
            )
        }
    }
}

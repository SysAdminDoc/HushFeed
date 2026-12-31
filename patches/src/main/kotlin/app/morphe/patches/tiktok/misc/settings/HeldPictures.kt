/*
 * Copyright 2026 Hushfeed contributors
 * https://github.com/SysAdminDoc/hushfeed
 */
package app.morphe.patches.tiktok.misc.settings

import app.morphe.patcher.Fingerprint
import app.morphe.patcher.patch.mutableClassDefBy
import app.morphe.patcher.util.proxy.mutableTypes.MutableMethod
import app.morphe.patches.tiktok.privacy.invokeSitesOf
import app.morphe.util.addInstruction
import app.morphe.util.addInstructions
import app.morphe.util.findMutableMethodOf
import app.morphe.util.getReference
import com.android.tools.smali.dexlib2.AccessFlags
import com.android.tools.smali.dexlib2.Opcode
import com.android.tools.smali.dexlib2.iface.ClassDef
import com.android.tools.smali.dexlib2.iface.Method
import com.android.tools.smali.dexlib2.iface.instruction.Instruction
import com.android.tools.smali.dexlib2.iface.reference.FieldReference
import com.android.tools.smali.dexlib2.iface.reference.MethodReference

internal const val HELD_PICTURES_EXTENSION = "Lapp/morphe/extension/tiktok/diagnostics/HeldPictures;"
private const val RECYCLER_VIEW = "Landroidx/recyclerview/widget/RecyclerView;"

/** Fresco's ImagePipeline. The text is its own, in every version of the library. */
internal object ImagePipelineFingerprint : Fingerprint(
    name = "<clinit>",
    strings = listOf("Prefetching is not enabled"),
)

/** The pipeline's isPaused, pause and resume. Fresco keeps them on one queue with a flag. */
internal class PictureLoader(val isPaused: Method, val pause: Method, val resume: Method)

private fun Method.code(): List<Instruction> = implementation?.instructions?.toList().orEmpty()

/**
 * Finds the three by the flag they share: the only one-flag class the pipeline reads in a method
 * that answers a boolean, clears and drains in one that runs what waited, and sets in another.
 * Null when TikTok's Fresco has them some other way.
 */
internal fun ClassDef.pictureLoader(): PictureLoader? {
    val plain = methods.filter { it.parameterTypes.isEmpty() && !AccessFlags.STATIC.isSet(it.accessFlags) }
    fun Method.flag(opcode: Opcode) = code().filter { it.opcode == opcode }
        .mapNotNull { it.getReference<FieldReference>() }.singleOrNull { it.definingClass != type }
    val setters = plain.filter { it.returnType == "V" }.mapNotNull { method ->
        method.flag(Opcode.IPUT_BOOLEAN)?.let { method to it.toString() }
    }
    for (isPaused in plain.filter { it.returnType == "Z" }) {
        val flag = isPaused.flag(Opcode.IGET_BOOLEAN)?.toString() ?: continue
        val (drains, sets) = setters.filter { it.second == flag }.map { it.first }.partition { method ->
            method.code().any { it.getReference<MethodReference>()?.definingClass == "Ljava/util/concurrent/Executor;" }
        }
        return PictureLoader(isPaused, sets.singleOrNull() ?: continue, drains.singleOrNull() ?: continue)
    }
    return null
}

/** Whether [method] is a list's scroll listener, the only callers whose hold ends with the scroll. */
internal fun listensToAList(method: Method) = method.parameterTypes.any { it.toString() == RECYCLER_VIEW }

/** Fills the extension's two empty calls in with the real ones on [pipeline]. */
internal fun fillPictureLoader(isHeld: MutableMethod, start: MutableMethod, pipeline: String, loader: PictureLoader) {
    isHeld.addInstructions(
        0,
        """
            check-cast p0, $pipeline
            invoke-virtual { p0 }, $pipeline->${loader.isPaused.name}()Z
            move-result p0
            return p0
        """,
    )
    start.addInstructions(
        0,
        """
            check-cast p0, $pipeline
            invoke-virtual { p0 }, $pipeline->${loader.resume.name}()V
            return-void
        """,
    )
}

/** Tells the extension of the hold the pipeline call at [index] is about to start. */
internal fun MutableMethod.writePictureHold(index: Int, register: Int) = addInstruction(
    index,
    "invoke-static/range { v$register .. v$register }, $HELD_PICTURES_EXTENSION->holding(Ljava/lang/Object;)V",
)

/**
 * Watches the lists that stop TikTok's picture loader while they scroll, so one that never starts
 * it again doesn't leave every picture empty until a restart (#784). Diagnostics apply without it
 * when this TikTok's loader reads some other way.
 */
internal fun watchHeldPictures() {
    val pipeline = ImagePipelineFingerprint.originalClassDefOrNull ?: return
    val loader = pipeline.pictureLoader() ?: return
    val sites = invokeSitesOf(setOf("${pipeline.type}->${loader.pause.name}()V")).filter { listensToAList(it.method) }
    if (sites.isEmpty()) return
    fillPictureLoader(
        mutableClassDefBy(HELD_PICTURES_EXTENSION).methods.single { it.name == "isHeld" },
        mutableClassDefBy(HELD_PICTURES_EXTENSION).methods.single { it.name == "start" },
        pipeline.type,
        loader,
    )
    sites.groupBy { it.owner.type to it.method.toString() }.values.forEach { inMethod ->
        val listener = mutableClassDefBy(inMethod.first().owner).findMutableMethodOf(inMethod.first().method)
        inMethod.sortedByDescending { it.index }.forEach { listener.writePictureHold(it.index, it.registers.first()) }
    }
}

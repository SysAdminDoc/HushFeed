/*
 * Copyright 2026 Hushfeed contributors
 * https://github.com/SysAdminDoc/hushfeed
 */
package app.morphe.patches.tiktok.misc.galleryvideopreview

import app.morphe.patcher.patch.PatchException
import app.morphe.patcher.patch.mutableClassDefBy
import app.morphe.patcher.util.proxy.mutableTypes.MutableMethod
import app.morphe.patches.shared.compat.AppCompatibilities
import app.morphe.patches.tiktok.misc.extension.sharedExtensionPatch
import app.morphe.patches.tiktok.misc.settings.SettingsStatusLoadFingerprint
import app.morphe.patches.tiktok.misc.settings.configurableBytecodePatch as bytecodePatch
import app.morphe.patches.tiktok.misc.settings.settingsPatch
import app.morphe.patches.tiktok.shared.parameterInvoke
import app.morphe.util.addInstruction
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

private const val PATCH = "Gallery video preview"
private const val EXTENSION = "Lapp/morphe/extension/tiktok/camera/GalleryVideoPreview;"
private const val RECORDER = "Lcom/ss/android/ugc/aweme/shortvideo/ui/VideoRecordContainerScene;"
private const val PREVIEW = "Lcom/bytedance/android/livesdk/broadcast/preview/LiveBroadcastPreviewFragment;"
private const val LIVE_MODE = "Lcom/bytedance/android/livesdkapi/depend/model/live/LiveMode;"
private const val GLOBAL_CHANNEL = "Lcom/bytedance/ies/sdk/datachannel/DataChannelGlobal;"
private const val VIEW_CREATED = "onViewCreated(Landroid/view/View;Landroid/os/Bundle;)V"

/**
 * Whether [method] is the Go LIVE click: it posts the picked LiveMode to the global data channel
 * under the click event's class (`const-class` right before a `(Class, Object)V` post whose
 * object is the register `getModeFromServer` was read from). The event was GoLiveButtonClickEvent
 * up to 48.3.3; 48.4.2's R8 renamed every livesdk dataChannel class, so the post is the tell.
 */
internal fun postsGoLiveClick(method: Method): Boolean {
    val code = method.implementation?.instructions?.toList() ?: return false
    val mode = code.firstNotNullOfOrNull { instruction ->
        instruction.getReference<MethodReference>()
            ?.takeIf { it.definingClass == LIVE_MODE && it.name == "getModeFromServer" }
            ?.let { (instruction as FiveRegisterInstruction).registerC }
    } ?: return false
    return code.indices.any { i ->
        val post = code[i].getReference<MethodReference>()
        i > 0 && code[i - 1].opcode == Opcode.CONST_CLASS && post?.definingClass == GLOBAL_CHANNEL &&
            post.returnType == "V" &&
            post.parameterTypes.map { it.toString() } == listOf("Ljava/lang/Class;", "Ljava/lang/Object;") &&
            (code[i] as FiveRegisterInstruction).let {
                it.registerCount == 3 && it.registerD == (code[i - 1] as OneRegisterInstruction).registerA &&
                    it.registerE == mode
            }
    }
}

/** Resolve both hosts and every exit before either host can offer a local preview. */
internal fun hookGalleryVideoPreview(methods: (String) -> Iterable<MutableMethod>) {
    fun target(owner: String, signature: String, marker: String? = null) = methods(owner).singleOrNull { method ->
        "${method.name}(${method.parameterTypes.joinToString("")})${method.returnType}" == signature &&
            !AccessFlags.STATIC.isSet(method.accessFlags) && method.implementation != null &&
            (marker == null || method.implementation!!.instructions.any {
                it.getReference<StringReference>()?.string == marker
            })
    } ?: throw PatchException("$PATCH: missing or ambiguous $owner->$signature")

    val recorder = target(RECORDER, "onActivityCreated(Landroid/os/Bundle;)V")
    val scene = recorder.implementation!!.instructions
    val store = scene.indices.singleOrNull { i ->
        i >= 2 && scene[i].opcode == Opcode.IPUT_OBJECT &&
            scene[i].getReference<FieldReference>().toString() == "$RECORDER->LLLLIILL:Landroid/view/View;" &&
            scene[i - 1].opcode == Opcode.MOVE_RESULT_OBJECT &&
            (scene[i - 1] as OneRegisterInstruction).registerA == (scene[i] as TwoRegisterInstruction).registerA &&
            scene[i - 2].getReference<MethodReference>()?.name == "getPreviewView"
    } ?: throw PatchException("$PATCH: can't locate the recorder's preview view")
    // iput-object already carries two low registers. The scene is B and the view is A.
    val registers = scene[store] as TwoRegisterInstruction

    val live = target(PREVIEW, VIEW_CREATED)
    val body = live.implementation!!
    val base = body.instructions.indices.singleOrNull { i ->
        val instruction = body.instructions[i]
        instruction.opcode == Opcode.INVOKE_SUPER &&
            instruction.getReference<MethodReference>().toString() ==
            "Lcom/bytedance/android/livesdk/ui/BaseFragment;->$VIEW_CREATED"
    } ?: throw PatchException("$PATCH: can't locate LIVE preview setup")
    // The prologue copies p0 and p1 (v20 and v21) into locals for super. Pass the originals.
    if (body.instructions.take(base).any {
            it.opcode != Opcode.MOVE_OBJECT_FROM16 || (it as TwoRegisterInstruction).registerA >= body.registerCount - 3
        }) throw PatchException("$PATCH: LIVE preview parameters may have changed before setup")
    val range = live.parameterInvoke("invoke-static", 0, 1)

    val goLive = target(
        "LX/0hCB;",
        "LIZ(Ljava/lang/Integer;Ljava/lang/Boolean;LX/0hCD;LX/03OK;" +
            "Lcom/bytedance/android/livesdkapi/depend/model/live/LiveMode;ZLkotlin/jvm/functions/Function0;" +
            "Lkotlin/jvm/functions/Function0;)V",
    )
    if (!postsGoLiveClick(goLive)) throw PatchException("$PATCH: can't locate the Go LIVE click event")
    val exits = listOf(
        target("LX/0z0G;", "SA2(LX/0ybR;)V", "RecordControl dispatchStartRecording"),
        target("LX/0z0G;", "W9(LX/0yV7;)V", "RecordControl startRecording"),
        goLive,
    )
    val departures = listOf(
        target(PREVIEW, "GF()V", "onHideTab"),
        target(PREVIEW, "onDestroyView()V"),
        target(RECORDER, "onDestroyView()V"),
    )

    recorder.addInstruction(
        store + 1,
        "invoke-static {v${registers.registerB}, v${registers.registerA}}, " +
            "$EXTENSION->recorder(Ljava/lang/Object;Landroid/view/View;)V",
    )
    live.addInstruction(base + 1, "$range, $EXTENSION->live(Ljava/lang/Object;Landroid/view/View;)V")
    exits.forEach { it.addInstruction(0, "invoke-static {}, $EXTENSION->dismiss()V") }
    departures.forEach {
        it.addInstruction(0, "invoke-static/range {p0 .. p0}, $EXTENSION->leave(Ljava/lang/Object;)V")
    }
}

@Suppress("unused")
val galleryVideoPreviewPatch = bytecodePatch(
    name = "Gallery video preview",
    description = "Preview a gallery video on your screen in the camera or before going LIVE. " +
        "It stays off the recording and the broadcast. Starts off.",
) {
    category("Interface")
    dependsOn(settingsPatch, sharedExtensionPatch)
    compatibleWith(*AppCompatibilities.tiktok())

    execute {
        hookGalleryVideoPreview { mutableClassDefBy(it).methods }
        SettingsStatusLoadFingerprint.method.addInstruction(
            0,
            "invoke-static {}, Lapp/morphe/extension/tiktok/settings/SettingsStatus;->enableGalleryVideoPreview()V",
        )
    }
}

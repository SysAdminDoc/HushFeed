/*
 * Copyright 2026 Hushfeed contributors
 * https://github.com/SysAdminDoc/hushfeed
 *
 * Built on icysymmetra/tiktok-patches-for-morphe (GPL-3.0).
 */
package app.morphe.patches.tiktok.interaction.notinterested

import app.morphe.patcher.patch.mutableClassDefBy
import app.morphe.patcher.Fingerprint
import app.morphe.patcher.util.proxy.mutableTypes.MutableMethod
import app.morphe.util.getReference
import com.android.tools.smali.dexlib2.Opcode
import com.android.tools.smali.dexlib2.iface.instruction.OneRegisterInstruction
import com.android.tools.smali.dexlib2.iface.reference.FieldReference
import com.android.tools.smali.dexlib2.iface.reference.MethodReference
import app.morphe.util.addInstruction
import app.morphe.util.addInstructions
import app.morphe.patches.tiktok.misc.settings.configurableBytecodePatch as bytecodePatch
import app.morphe.patches.shared.compat.AppCompatibilities
import app.morphe.patches.tiktok.interaction.blockauthor.blockAuthorPatch
import app.morphe.patches.tiktok.misc.extension.sharedExtensionPatch
import app.morphe.patches.tiktok.misc.settings.SettingsStatusLoadFingerprint
import app.morphe.patches.tiktok.misc.settings.settingsPatch
import app.morphe.util.cloneMutable
import app.morphe.util.singleOrPatchException
import com.android.tools.smali.dexlib2.AccessFlags
import com.android.tools.smali.dexlib2.iface.value.StringEncodedValue

private const val EXTENSION = "Lapp/morphe/extension/tiktok/notinterested/NotInterested;"

private const val FILTER = "Lapp/morphe/extension/tiktok/notinterested/AlsoFilter;"

internal object FeedbackSheet : Fingerprint(
    strings = listOf("pns_wtv_share_feedback_url"), returnType = "V",
    parameters = listOf("Landroid/content/Context;", "Lcom/ss/android/ugc/aweme/feed/model/Aweme;",
        "Ljava/lang/String;", "Ljava/lang/String;", "Lkotlin/jvm/functions/Function0;"),
)

internal object FeedbackSheetFromToast : Fingerprint(
    strings = listOf("not_interested_bottomwindow", "m_dislike_with_reason"), returnType = "V",
    parameters = listOf("Landroid/content/Context;", "Lcom/ss/android/ugc/aweme/feed/model/Aweme;",
        "Ljava/lang/String;", "Ljava/lang/String;", "Ljava/lang/String;"),
)

internal val feedbackBridges = listOf(
    "Lcom/ss/android/ugc/aweme/bullet/bridge/framework/SendLogV3Method;" to "sendLogV3",
    "Lcom/ss/android/ugc/aweme/fe/method/SendLogV3Method;" to "handle",
)

/** Remember the post where the panel stores it, including the preload from a toast. */
internal fun MutableMethod.bindFeedbackPost() {
    val site = implementation!!.instructions.withIndex().single { (_, insn) ->
        insn.opcode == Opcode.SPUT_OBJECT &&
            insn.getReference<FieldReference>()?.type == "Lcom/ss/android/ugc/aweme/feed/model/Aweme;"
    }
    val post = (site.value as OneRegisterInstruction).registerA
    addInstruction(site.index + 1, "invoke-static/range { v$post .. v$post }, $FILTER->feedbackPost(Ljava/lang/Object;)V")
}

/** Read the Submit event before the native bridge drains the parameters. Preserve its dispatch. */
internal fun MutableMethod.bindFeedbackSubmit() {
    val code = implementation!!.instructions
    val name = code.indexOfFirst { it.getReference<MethodReference>()?.name == "optString" } + 1
    val args = code.indexOfFirst { it.getReference<MethodReference>()?.name == "optJSONObject" } + 1
    check(name > 0 && args > name && code[name].opcode == Opcode.MOVE_RESULT_OBJECT &&
        code[args].opcode == Opcode.MOVE_RESULT_OBJECT)
    val event = (code[name] as OneRegisterInstruction).registerA
    val params = (code[args] as OneRegisterInstruction).registerA
    check(event != params && event < 16 && params < 16)
    addInstruction(args + 1, "invoke-static {v$event, v$params}, $FILTER->feedback(Ljava/lang/String;Lorg/json/JSONObject;)V")
}

private object DislikeRequestFactoryFingerprint : Fingerprint(
    strings = listOf("dislike_reason_id", "music_id", "author_id", "commit_type"),
    parameters = listOf("Lcom/ss/android/ugc/aweme/feed/model/Aweme;", "Ljava/lang/String;", "Ljava/lang/String;"),
    returnType = "Ljava/lang/String;",
)

@Suppress("unused")
val notInterestedPatch = bytecodePatch(
    name = "Not interested button",
    description = "Adds a button on videos that tells TikTok you're not interested in one " +
        "tap, so it can show you fewer like it. Starts off. Turn it on in Hushfeed settings > " +
        "Feed screen.",
) {
    category("Feed")
    dependsOn(settingsPatch, sharedExtensionPatch, blockAuthorPatch)
    compatibleWith(*AppCompatibilities.tiktok())
    execute {
        FeedbackSheet.method.bindFeedbackPost()
        FeedbackSheetFromToast.method.bindFeedbackPost()
        for ((owner, name) in feedbackBridges) {
            mutableClassDefBy(owner).methods.single { it.name == name }.bindFeedbackSubmit()
        }
        val factory = mutableClassDefBy(DislikeRequestFactoryFingerprint.method.definingClass)
        val service = factory.fields.filter { it.accessFlags and AccessFlags.STATIC.value != 0 }
            .singleOrPatchException("Not interested: dislike request service field")
        val endpoint = mutableClassDefBy(service.type).methods.filter { method ->
            method.parameterTypes == listOf("Ljava/lang/String;", "Ljava/lang/String;", "Ljava/util/Map;") &&
                method.annotations.any { annotation -> annotation.elements.any {
                    (it.value as? StringEncodedValue)?.value == "/aweme/v1/commit/dislike/item/"
                } }
        }.singleOrPatchException("Not interested: annotated dislike endpoint")
        // Resolve the service and endpoint from code/annotations. No obfuscated names in the extension.
        val bridgeClass = mutableClassDefBy(EXTENSION)
        val original = bridgeClass.methods.filter { it.name == "createCall" }
            .singleOrPatchException("Not interested: extension createCall bridge")
        val bridge = original.cloneMutable(additionalRegisters = 4)
        bridgeClass.methods.remove(original)
        bridgeClass.methods.add(bridge)
        bridge.addInstructions(0, """
            sget-object v0, ${service.definingClass}->${service.name}:${service.type}
            move-object/from16 v1, p0
            move-object/from16 v2, p1
            move-object/from16 v3, p2
            invoke-interface/range { v0 .. v3 }, $endpoint
            move-result-object v0
            return-object v0
        """)
        SettingsStatusLoadFingerprint.method.addInstruction(0,
            "invoke-static {}, Lapp/morphe/extension/tiktok/settings/SettingsStatus;->enableNotInterested()V")
    }
}

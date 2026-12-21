/*
 * Copyright 2026 Hushfeed contributors
 * https://github.com/SysAdminDoc/hushfeed
 *
 * Built on icysymmetra/tiktok-patches-for-morphe (GPL-3.0).
 */
package app.morphe.patches.tiktok.interaction.duetstitch

import app.morphe.patcher.Fingerprint
import app.morphe.patcher.util.proxy.mutableTypes.MutableMethod
import app.morphe.util.addInstruction
import app.morphe.util.getReference
import app.morphe.util.replaceInstruction
import com.android.tools.smali.dexlib2.iface.instruction.FiveRegisterInstruction
import com.android.tools.smali.dexlib2.iface.reference.MethodReference
import app.morphe.patcher.extensions.InstructionExtensions.getInstruction
import app.morphe.patches.tiktok.misc.settings.configurableBytecodePatch as bytecodePatch
import app.morphe.patches.shared.compat.AppCompatibilities
import app.morphe.patches.tiktok.misc.extension.sharedExtensionPatch
import app.morphe.patches.tiktok.misc.settings.SettingsStatusLoadFingerprint
import app.morphe.patches.tiktok.misc.settings.settingsPatch
import app.morphe.util.addInstructionsAtControlFlowLabel
import com.android.tools.smali.dexlib2.Opcode
import com.android.tools.smali.dexlib2.iface.instruction.OneRegisterInstruction

private const val EXTENSION = "Lapp/morphe/extension/tiktok/misc/DuetStitch;"
private const val AWEME = "Lcom/ss/android/ugc/aweme/feed/model/Aweme;"
internal const val USER = "Lcom/ss/android/ugc/aweme/profile/model/User;"

/**
 * The creator's own choice for the video, which the app reads straight off the model. Both
 * the model and these two getters kept their names.
 */
private object DuetSettingFingerprint : Fingerprint(
    definingClass = AWEME,
    name = "getDuetSetting",
    returnType = "I",
    parameters = emptyList(),
)

private object StitchSettingFingerprint : Fingerprint(
    definingClass = AWEME,
    name = "getStitchSetting",
    returnType = "I",
    parameters = emptyList(),
)

/**
 * The creator's account-wide choice, which TikTok checks as well as the video's own: the duet
 * one through DuetHelperKt.checkDuetSetting, the stitch one inline in the share sheet's Stitch
 * entry, the stitch status and the Stitch button. A video that allowed friends could still
 * lose Duet to an account that allowed nobody. On every fixture those checks are the only
 * readers of these two getters, once equality
 * and hashing read the stored values directly. The owner's own settings screen is not among them.
 */
private object AuthorDuetSettingFingerprint : Fingerprint(
    definingClass = USER,
    name = "getDuetSetting",
    returnType = "I",
    parameters = emptyList(),
)

private object AuthorStitchSettingFingerprint : Fingerprint(
    definingClass = USER,
    name = "getStitchSetting",
    returnType = "I",
    parameters = emptyList(),
)

/**
 * Whether a post may be added to your story. The answer is the server's share-to-story number
 * compared with 2, and the story feed's Add to Story button reads it through this one extension
 * function (#88).
 */
private object CanShareToStoryFingerprint : Fingerprint(
    definingClass = "Lcom/ss/android/ugc/aweme/feed/model/AwemeExtKt;",
    name = "canShareToStory",
    returnType = "Z",
    parameters = listOf(AWEME),
)

/**
 * The creator's content reuse choice for a post. The share sheet's story check reads it before
 * it offers Add to Story, in the action row and as your story's bubble in the Send to row, and
 * never asks canShareToStory (#88). The model and its getter kept their names, and on every
 * fixture that check is the getter's only reader, which DuetStitchCallersTest holds each build to.
 */
private object AllowAddingToStoryFingerprint : Fingerprint(
    definingClass = "Lcom/ss/android/ugc/aweme/feed/model/InteractPermission;",
    name = "getAllowAddingToStory",
    returnType = "I",
    parameters = emptyList(),
)

private const val UPDATE = "Lcom/ss/android/ugc/aweme/feed/model/AwemeUpdateExtKt;"

private object CopyPost : Fingerprint(
    definingClass = AWEME, name = "clone", returnType = AWEME, parameters = emptyList(),
)
private object UpdatePost : Fingerprint(
    definingClass = UPDATE, name = "update", returnType = "V", parameters = listOf(AWEME, AWEME),
)
private object SameUser : Fingerprint(
    definingClass = USER, name = "equals", returnType = "Z", parameters = listOf("Ljava/lang/Object;"),
)
private object UserHash : Fingerprint(
    definingClass = USER, name = "hashCode", returnType = "I", parameters = emptyList(),
)

/**
 * A copy must not persist the answer given to the share sheet. Likewise changing the
 * switch cannot change an existing user's hash or equality. On 48.3.2 each getter
 * reads just the corresponding int field. Keep that read at these four callers.
 */
internal fun MutableMethod.preserveDuetStitchCopy() {
    val owner = if (definingClass == USER) USER else AWEME
    val code = implementation!!.instructions.toList()
    val reads = code.indices.mapNotNull { index ->
        val call = code[index].getReference<MethodReference>() ?: return@mapNotNull null
        if (call.definingClass != owner || call.returnType != "I" || call.parameterTypes.isNotEmpty()) {
            return@mapNotNull null
        }
        val field = when (call.name) {
            "getDuetSetting" -> "duetSetting"
            "getStitchSetting" -> "stitchSetting"
            else -> return@mapNotNull null
        }
        check(code[index].opcode == Opcode.INVOKE_VIRTUAL && code[index + 1].opcode == Opcode.MOVE_RESULT)
        val receiver = (code[index] as FiveRegisterInstruction).registerC
        val result = (code[index + 1] as OneRegisterInstruction).registerA
        check(receiver <= 15 && result <= 15)
        index to "iget v$result, v$receiver, $owner->$field:I"
    }
    val expected = when (name) {
        "equals" -> 4
        "hashCode" -> 1
        else -> 2
    }
    check(reads.size == expected) { "Duet and Stitch reads changed in $definingClass->$name" }
    for ((index, read) in reads.asReversed()) {
        replaceInstruction(index, read)
        implementation!!.removeInstruction(index + 1)
    }
}

@Suppress("unused")
val duetStitchPatch = bytecodePatch(
    name = "Allow Duet and Stitch",
    description = "Shows the Duet and Stitch buttons on videos whose creator turned them off, " +
        "so you can still make one, and Add to Story in the share sheet and on stories when the " +
        "creator turned off content reuse. TikTok may still refuse some videos or the upload. Starts " +
        "off. Turn it on in Hushfeed settings > Share sheet.",
) {
    category("Downloads")
    dependsOn(settingsPatch, sharedExtensionPatch)

    compatibleWith(*AppCompatibilities.tiktok())

    execute {
        for (caller in listOf(CopyPost, UpdatePost, SameUser, UserHash)) {
            caller.method.preserveDuetStitchCopy()
        }
        for ((fingerprint, answer) in listOf(
            DuetSettingFingerprint to "setting",
            StitchSettingFingerprint to "setting",
            AuthorDuetSettingFingerprint to "authorSetting",
            AuthorStitchSettingFingerprint to "authorSetting",
            CanShareToStoryFingerprint to "storyShareable",
            AllowAddingToStoryFingerprint to "storyPermission",
        )) {
            fingerprint.method.apply {
                // The value is taken as the getter hands it back, rather than the getter being
                // answered before it reads anything, because the number it returns says which
                // of two refusals applies and only one of them is ours to answer.
                val returns = implementation!!.instructions.withIndex()
                    .filter { it.value.opcode == Opcode.RETURN }
                    .map { it.index }
                    .toList()
                check(returns.isNotEmpty()) {
                    "Allow Duet and Stitch: $definingClass->$name does not return a value."
                }
                returns.asReversed().forEach { index ->
                    // The range form names any register a return can hold.
                    val setting = getInstruction<OneRegisterInstruction>(index).registerA
                    addInstructionsAtControlFlowLabel(
                        index,
                        """
                            invoke-static/range { v$setting .. v$setting }, $EXTENSION->$answer(I)I
                            move-result v$setting
                        """,
                    )
                }
            }
        }

        SettingsStatusLoadFingerprint.method.addInstruction(
            0,
            "invoke-static {}, " +
                "Lapp/morphe/extension/tiktok/settings/SettingsStatus;->enableDuetStitch()V",
        )
    }
}

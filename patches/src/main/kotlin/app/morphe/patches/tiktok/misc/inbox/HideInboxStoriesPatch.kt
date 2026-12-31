/*
 * Copyright 2026 Hushfeed contributors
 * https://github.com/SysAdminDoc/hushfeed
 *
 * Built on icysymmetra/tiktok-patches-for-morphe (GPL-3.0).
 * Follows hxreborn/hxreborn-tiktok-patches (GPL-3.0).
 */
package app.morphe.patches.tiktok.misc.inbox

import app.morphe.patcher.Fingerprint
import app.morphe.patcher.patch.PatchException
import app.morphe.patcher.patch.packageMetadata
import app.morphe.patcher.util.proxy.mutableTypes.MutableMethod
import app.morphe.util.addInstruction
import app.morphe.util.addInstructions
import app.morphe.patches.tiktok.misc.settings.configurableBytecodePatch as bytecodePatch
import app.morphe.patches.shared.compat.AppCompatibilities
import app.morphe.patches.tiktok.misc.extension.sharedExtensionPatch
import app.morphe.patches.tiktok.misc.settings.SettingsStatusLoadFingerprint
import app.morphe.patches.tiktok.misc.settings.isTikTokLite
import app.morphe.patches.tiktok.misc.settings.settingsPatch
import com.android.tools.smali.dexlib2.Opcode
import com.android.tools.smali.dexlib2.iface.Method
import com.android.tools.smali.dexlib2.iface.instruction.ReferenceInstruction
import com.android.tools.smali.dexlib2.iface.reference.FieldReference

private const val LITE_INBOX_STORIES = "Lapp/morphe/extension/tiktok/inbox/LiteInboxStories;"

/**
 * TikTok Lite's Inbox stories row (#860): a Lynx element, `skylight`, that the Inbox page's
 * Lynx code draws. Lynx calls its methods by name, so R8 left these two named.
 */
internal const val LITE_INBOX_SKYLIGHT = "Lcom/ss/android/ugc/skylight/inbox/lynx/LynxSkylightUI;"

/**
 * The row's `native-hidden` prop setter. It stores the flag and runs the row's own hide, which
 * folds the row's height away (animated once it's laid out).
 */
internal object LiteInboxSkylightHiddenFingerprint : Fingerprint(
    definingClass = LITE_INBOX_SKYLIGHT,
    name = "setNativeHidden",
    returnType = "V",
    parameters = listOf("Z"),
)

/** After each batch of props Lynx hands the row, it applies the stored flag again. */
internal object LiteInboxSkylightPropsFingerprint : Fingerprint(
    definingClass = LITE_INBOX_SKYLIGHT,
    name = "afterPropsUpdated",
    returnType = "V",
)

/** The field the prop setter stores the flag in, its first instruction's target. */
internal fun liteSkylightHiddenField(setter: Method): FieldReference {
    val first = setter.implementation?.instructions?.firstOrNull()
    val field = (first as? ReferenceInstruction)?.reference as? FieldReference
    if (first?.opcode != Opcode.IPUT_BOOLEAN || field?.definingClass != LITE_INBOX_SKYLIGHT || field.type != "Z") {
        throw PatchException("Hide inbox stories on TikTok Lite: setNativeHidden no longer stores the flag first.")
    }
    return field
}

/** The value Lynx hands the setter goes through the switch: hidden stays hidden, shown may not. */
internal fun MutableMethod.answerLiteSkylightHidden() = addInstructions(0, """
    invoke-static/range { p1 .. p1 }, $LITE_INBOX_STORIES->hidden(Z)Z
    move-result p1
""")

/**
 * The stored flag goes through the switch before the row applies it, so the row folds even when
 * Lynx never sets the prop. v0 is a local the method writes before it reads.
 */
internal fun MutableMethod.hideLiteSkylightOnProps(field: FieldReference) {
    val flag = "${field.definingClass}->${field.name}:${field.type}"
    addInstructions(0, """
        iget-boolean v0, p0, $flag
        invoke-static { v0 }, $LITE_INBOX_STORIES->hidden(Z)Z
        move-result v0
        iput-boolean v0, p0, $flag
    """)
}

/** Shares the live `hide_inbox_stories` row filter with `Hide inbox items`. */
@Suppress("unused")
val hideInboxStoriesPatch = bytecodePatch(
    name = "Hide inbox stories",
    description = "Hides the row of stories at the top of the Inbox. It uses the same switch " +
        "as Hide inbox items. Starts off. Turn it on in Hushfeed settings > Inbox.",
) {
    category("Inbox")
    dependsOn(settingsPatch, sharedExtensionPatch)

    compatibleWith(*AppCompatibilities.tiktokAndLite())

    execute {
        SettingsStatusLoadFingerprint.method.addInstruction(
            0,
            "invoke-static {}, " +
                "Lapp/morphe/extension/tiktok/settings/SettingsStatus;->enableHideInboxStories()V",
        )

        if (isTikTokLite(packageMetadata.packageName)) {
            val field = liteSkylightHiddenField(LiteInboxSkylightHiddenFingerprint.method)
            LiteInboxSkylightHiddenFingerprint.method.answerLiteSkylightHidden()
            LiteInboxSkylightPropsFingerprint.method.hideLiteSkylightOnProps(field)
            return@execute
        }

        MainActivityOnCreateFingerprint.method.installInboxLayoutFilter()
    }
}

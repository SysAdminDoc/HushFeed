/*
 * Copyright 2026 Hushfeed contributors
 * https://github.com/SysAdminDoc/hushfeed
 */
package app.morphe.patches.tiktok.misc.settings

import app.morphe.patcher.Fingerprint
import app.morphe.patcher.extensions.InstructionExtensions.instructions
import app.morphe.patcher.patch.PatchException
import app.morphe.patcher.patch.bytecodePatch
import app.morphe.patcher.util.proxy.mutableTypes.MutableMethod
import app.morphe.patches.tiktok.misc.extension.sharedExtensionPatch
import app.morphe.patches.tiktok.privacy.SelfPackageInfoCacheFingerprint
import app.morphe.util.addInstructions
import app.morphe.util.getReference
import com.android.tools.smali.dexlib2.Opcode
import com.android.tools.smali.dexlib2.iface.instruction.OneRegisterInstruction
import com.android.tools.smali.dexlib2.iface.instruction.formats.Instruction35c
import com.android.tools.smali.dexlib2.iface.reference.StringReference

private const val INSTALLED_NAME = "Lapp/morphe/extension/tiktok/interaction/YouTubeMusicSearch;->" +
    "installedName(Landroid/content/pm/PackageManager;Ljava/lang/String;)Ljava/lang/String;"

/**
 * TikTok Lite's check for whether a music app is on the phone, one branch per app. TikTok keeps
 * the same check in the music feature module, which no patch reaches, but asks through its own
 * package lookup in the base app.
 */
internal object LiteMusicAppInstalledFingerprint : Fingerprint(
    returnType = "Z",
    strings = listOf(YOUTUBE_MUSIC_PACKAGES.first(), "com.anghami"),
)

/** TikTok's package lookup asks for the YouTube Music that is on the phone. Every other name passes through. */
internal fun MutableMethod.askForInstalledYouTubeMusic() = addInstructions(
    0,
    """
        invoke-static/range { p0 .. p1 }, $INSTALLED_NAME
        move-result-object p1
    """,
)

/** The same for Lite, where the name is a constant handed straight to the lookup. */
internal fun MutableMethod.askForInstalledYouTubeMusicInLite() {
    val name = instructions.indexOfFirst {
        it.opcode == Opcode.CONST_STRING && it.getReference<StringReference>()?.string == YOUTUBE_MUSIC_PACKAGES.first()
    }
    val register = (instructions.getOrNull(name) as? OneRegisterInstruction)?.registerA
    val lookup = instructions.getOrNull(name + 1) as? Instruction35c
    if (register == null || lookup?.opcode != Opcode.INVOKE_STATIC || lookup.registerD != register) {
        throw PatchException("Settings: Lite's YouTube Music check doesn't hand its name to a lookup")
    }
    addInstructions(
        name + 1,
        """
            invoke-static { v${lookup.registerC}, v$register }, $INSTALLED_NAME
            move-result-object v$register
        """,
    )
}

/**
 * Lets TikTok's "Add to music app" offer YouTube Music when only Morphe's is on the phone (#865).
 * TikTok asks for Google's package by name and leaves YouTube Music out when it's missing.
 */
internal val musicAppLookupPatch = bytecodePatch {
    dependsOn(sharedExtensionPatch)
    execute {
        if (isTikTokLite(packageMetadata.packageName)) {
            LiteMusicAppInstalledFingerprint.method.askForInstalledYouTubeMusicInLite()
        } else {
            SelfPackageInfoCacheFingerprint.method.askForInstalledYouTubeMusic()
        }
    }
}

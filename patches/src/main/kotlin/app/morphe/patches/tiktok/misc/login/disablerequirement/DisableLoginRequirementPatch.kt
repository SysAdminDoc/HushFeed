/*
 * Forked from:
 * https://gitlab.com/ReVanced/revanced-patches/-/blob/main/patches/src/main/kotlin/app/revanced/patches/tiktok/misc/login/disablerequirement/DisableLoginRequirementPatch.kt
 */
package app.morphe.patches.tiktok.misc.login.disablerequirement

import app.morphe.patcher.patch.packageMetadata
import app.morphe.patches.shared.compat.AppCompatibilities
import app.morphe.patches.tiktok.misc.settings.configurableBytecodePatch as bytecodePatch
import app.morphe.patches.tiktok.misc.extension.sharedExtensionPatch
import app.morphe.patches.tiktok.misc.settings.SettingsStatusLoadFingerprint
import app.morphe.patches.tiktok.misc.settings.registerForBuildDetails
import app.morphe.patches.tiktok.misc.theme.declaredVersions
import app.morphe.util.addInstruction
import app.morphe.util.returnEarly

@Suppress("unused")
val disableLoginRequirementPatch = bytecodePatch(
    name = "Disable login requirement",
    description = "Stops TikTok from forcing you to sign in before you can keep browsing. " +
        "Works as soon as you patch it in, with no switch. Watch LIVEs signed out under Playback " +
        "plays a LIVE on tiktok.com's page inside TikTok while you're signed out.",
    default = true,
) {
    category("Settings")
    // The LIVE switch's web page opener lives in the extension, and Build details lists the patch.
    dependsOn(sharedExtensionPatch)
    compatibleWith(*AppCompatibilities.tiktok())

    execute {
        listOf(
            MandatoryLoginServiceFingerprint,
            MandatoryLoginService2Fingerprint,
        ).forEach { fp ->
            fp.method.returnEarly(false)
        }

        // Watch LIVEs signed out (#823), a switch that starts off. On every way into a LIVE, the
        // branch TikTok takes to show its sign-in screen first asks the extension, which opens
        // the room's tiktok.com page in a WebView of its own (the browser when that can't open)
        // instead while the switch is on. Letting the room
        // open signed out doesn't work: TikTok's server closes it. A build the patch is forced
        // onto keeps the forced-login fix without it.
        try {
            hookLiveWebPage()
            SettingsStatusLoadFingerprint.method.addInstruction(
                0,
                "invoke-static {}, Lapp/morphe/extension/tiktok/settings/SettingsStatus;->enableLiveSignedOut()V",
            )
        } catch (problem: Exception) {
            if (packageMetadata.versionName in declaredVersions()) throw problem
            println("[Disable login requirement] Left out Watch LIVEs signed out on ${packageMetadata.versionName}: ${problem.message}")
        }
        registerForBuildDetails("enableNoLoginRequirement")
    }
}

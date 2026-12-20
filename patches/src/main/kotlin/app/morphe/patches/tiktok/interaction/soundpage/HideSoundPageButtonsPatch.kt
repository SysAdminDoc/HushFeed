/*
 * Copyright 2026 Hushfeed contributors
 * https://github.com/SysAdminDoc/hushfeed
 */
package app.morphe.patches.tiktok.interaction.soundpage

import app.morphe.patcher.Fingerprint
import app.morphe.patches.shared.compat.AppCompatibilities
import app.morphe.patches.tiktok.interaction.blockauthor.MusicDetailActivityOnResumeFingerprint
import app.morphe.patches.tiktok.misc.extension.sharedExtensionPatch
import app.morphe.patches.tiktok.misc.settings.SettingsStatusLoadFingerprint
import app.morphe.patches.tiktok.misc.settings.configurableBytecodePatch as bytecodePatch
import app.morphe.patches.tiktok.misc.settings.settingsPatch
import app.morphe.util.addInstruction

private const val SOUND_PAGE_BUTTONS =
    "Lapp/morphe/extension/tiktok/feed/SoundPageButtons;"

internal object HashtagPageResumeFingerprint : Fingerprint(
    definingClass = "Lcom/ss/android/ugc/aweme/challenge/ui/ChallengeDetailActivity;",
    name = "onResume",
    returnType = "V",
    parameters = listOf(),
)

@Suppress("unused")
val hideSoundPageButtonsPatch = bytecodePatch(
    name = "Hide sound page buttons",
    description = "Hide Jam Sound and Use sound on sound pages or Join this hashtag on hashtag pages. " +
        "Both switches start off in Hushfeed settings > Feed screen.",
) {
    category("Feed")
    dependsOn(settingsPatch, sharedExtensionPatch)

    compatibleWith(*AppCompatibilities.tiktok())

    execute {
        // The same front-of-onResume hook as Block sound on sound pages: the buttons are found
        // from a layout listener, so nothing here has to come after TikTok's code.
        MusicDetailActivityOnResumeFingerprint.method.addInstruction(
            0,
            "invoke-static/range {p0 .. p0}, $SOUND_PAGE_BUTTONS->onResume(Landroid/app/Activity;)V",
        )

        HashtagPageResumeFingerprint.method.addInstruction(
            0,
            "invoke-static/range {p0 .. p0}, $SOUND_PAGE_BUTTONS->onHashtagResume(Landroid/app/Activity;)V",
        )

        SettingsStatusLoadFingerprint.method.addInstruction(
            0,
            "invoke-static {}, " +
                "Lapp/morphe/extension/tiktok/settings/SettingsStatus;->enableHideSoundPageButtons()V",
        )
    }
}

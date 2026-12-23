/*
 * Copyright 2026 Hushfeed contributors
 * https://github.com/SysAdminDoc/hushfeed
 */
package app.morphe.patches.tiktok.interaction.captionextras

import app.morphe.patches.shared.compat.AppCompatibilities
import app.morphe.patches.tiktok.misc.extension.sharedExtensionPatch
import app.morphe.patches.tiktok.misc.settings.configurableBytecodePatch as bytecodePatch
import app.morphe.patches.tiktok.misc.settings.registerForBuildDetails
import app.morphe.patches.tiktok.misc.settings.settingsPatch

@Suppress("unused")
val hideCaptionExtrasPatch = bytecodePatch(
    name = "Hide caption extras",
    description = "Turns the words TikTok marks for a search in a caption back into plain text, and " +
        "can leave out the hashtags and the See translation link, on videos and photo posts. All " +
        "three switches start off in Hushfeed settings > Feed screen.",
    default = true,
) {
    category("Interface")
    dependsOn(settingsPatch, sharedExtensionPatch)
    compatibleWith(*AppCompatibilities.tiktok())

    execute {
        val finish = CaptionFinishFingerprint.method
        // Everything is found before anything is written: the patcher keeps a failed patch's writes.
        finish.plainCaptionCheck()
        val dropHashtags = resolveCaptionHashtags(finish)
        val dropTranslateLink = resolveCaptionTranslateLink()

        finish.keepCaptionWordsPlain()
        dropHashtags()
        dropTranslateLink()
        registerForBuildDetails("enableHideCaptionExtras")
    }
}

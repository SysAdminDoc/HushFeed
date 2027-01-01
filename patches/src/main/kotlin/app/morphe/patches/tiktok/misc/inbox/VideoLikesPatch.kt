/*
 * Copyright 2026 Hushfeed contributors
 * https://github.com/SysAdminDoc/hushfeed
 */
package app.morphe.patches.tiktok.misc.inbox

import app.morphe.patches.shared.compat.AppCompatibilities
import app.morphe.patches.tiktok.interaction.authorregion.AuthorRowBindFingerprint
import app.morphe.patches.tiktok.misc.extension.sharedExtensionPatch
import app.morphe.patches.tiktok.misc.settings.SettingsStatusLoadFingerprint
import app.morphe.patches.tiktok.misc.settings.configurableBytecodePatch as bytecodePatch
import app.morphe.patches.tiktok.misc.settings.settingsPatch
import app.morphe.util.addInstruction

private const val VIDEO_LIKES_DESCRIPTOR = "Lapp/morphe/extension/tiktok/inbox/VideoLikes;"
private const val LIKED_BY_LINE_DESCRIPTOR = "Lapp/morphe/extension/tiktok/feed/LikedByLine;"

/** `BaseNotice.type` of a like on a video you reposted, which VideoLikes reads (#879). */
internal const val REPOST_LIKE_NOTICE_TYPE = 20119

@Suppress("unused")
val showWhoLikedVideosPatch = bytecodePatch(
    name = "Show who liked a video",
    description = "Keeps the names from notifications like \"Anna liked a video you reposted\" and shows " +
        "them on the video, above the creator's name. They stay on this phone only. Starts off. " +
        "Turn it on in Hushfeed settings > Inbox.",
    default = true,
) {
    category("Inbox")
    dependsOn(settingsPatch, sharedExtensionPatch)
    compatibleWith(*AppCompatibilities.tiktok())

    execute {
        SettingsStatusLoadFingerprint.method.addInstruction(
            0,
            "invoke-static {}, " +
                "Lapp/morphe/extension/tiktok/settings/SettingsStatus;->enableVideoLikes()V",
        )
        // (view model, response, load reason), before TikTok reads the page. p0..p2 are consecutive,
        // so the range form reaches them at any register count.
        NotificationPageHandlerFingerprint.method.addInstruction(
            0,
            "invoke-static/range { p0 .. p2 }, $VIDEO_LIKES_DESCRIPTOR->" +
                "onPage(Ljava/lang/Object;Ljava/lang/Object;Ljava/lang/Object;)V",
        )
        AuthorRowBindFingerprint.method.addInstruction(
            0,
            "invoke-static/range { p0 .. p1 }, $LIKED_BY_LINE_DESCRIPTOR->" +
                "onRowBound(Ljava/lang/Object;Ljava/lang/Object;)V",
        )
    }
}

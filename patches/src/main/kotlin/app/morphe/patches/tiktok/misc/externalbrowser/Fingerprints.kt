/*
 * Thanks to lyyako for the original implementation and help with this patch.
 *
 * Originally adapted for TikTok 43.8.3; ported to TikTok 46.2.3:
 * https://github.com/icysymmetra/tiktok-patches-for-morphe
 */
package app.morphe.patches.tiktok.misc.externalbrowser

import app.morphe.patcher.Fingerprint
import com.android.tools.smali.dexlib2.AccessFlags

internal object SparkThirdRouterOpenFingerprint : Fingerprint(
    returnType = "V",
    parameters = listOf(
        "Landroid/content/Context;",
        "Lcom/bytedance/hybrid/spark/third/router/SparkThirdContext;",
    ),
    strings = listOf("ContainerId", "Context_startActivity_1"),
)

internal object StoryLinkSheetFingerprint : Fingerprint(
    accessFlags = listOf(AccessFlags.PUBLIC, AccessFlags.FINAL),
    returnType = "V",
    parameters = listOf("Lcom/ss/android/ugc/aweme/sticker/data/InteractStickerStruct;"),
    strings = listOf("external_website_security_pop_up_window_show"),
)

/**
 * Opens the page behind a video's news link. The chip on a video, the one in the photo viewer and
 * the news_anchor_iab route all end here.
 */
internal object NewsLinkOpenFingerprint : Fingerprint(
    returnType = "V",
    parameters = listOf("Landroid/content/Context;", "Ljava/lang/String;", "L"),
    strings = listOf("author_id", "anchor_id"),
)

/** Opens the page behind a story's article sticker, in a sheet over the story. */
internal object ArticleStickerOpenFingerprint : Fingerprint(
    returnType = "V",
    parameters = listOf("Landroid/content/Context;", "Ljava/lang/String;", "Ljava/util/Map;"),
    strings = listOf("article_sticker_h5_page"),
)

/** Opens a link tapped in a chat. The last parameter is true for a web address. */
internal object ChatLinkOpenFingerprint : Fingerprint(
    returnType = "V",
    parameters = listOf("Landroid/content/Context;", "Ljava/lang/String;", "Z"),
    strings = listOf("openUrl: ", "need_sec_link"),
)

internal object SparkActivityOnCreateFingerprint : Fingerprint(
    definingClass = "Lcom/bytedance/hybrid/spark/page/SparkActivity;",
    returnType = "V",
    parameters = listOf("Landroid/os/Bundle;"),
    strings = listOf("SparkContextContainerId"),
)

/*
 * Copyright 2026 Hushfeed contributors
 * https://github.com/SysAdminDoc/hushfeed
 */
package app.morphe.patches.tiktok.misc.commenttools

import app.morphe.patcher.Fingerprint
import app.morphe.patcher.methodCall

internal const val TEXT_TO_IMAGE_SERVICE = "Lcom/ss/android/ugc/aweme/texttoimage/TextToImageServiceImpl;"
internal const val COMMENT_INLINE_BANNER_LISTENER =
    "Lcom/ss/android/ugc/aweme/texttoimage/ICommentInlineBannerReadyListener;"
internal const val COMMENT_TO_POST_PROMPT_CLASS_DESCRIPTOR =
    "Lapp/morphe/extension/tiktok/comment/CommentToPostPrompt;"

/**
 * Where a comment's row signs up for TikTok's "Comment refined by AI for faster answers" box
 * (#673), the one with Post to feed that shows under a comment you just posted, and that leaves
 * a "Post to get answers" line under it once closed. CommentItemCell hands the text-to-image
 * service its comment id and a ready listener as it binds; the service keeps the listener in a
 * list for that id and calls it at once if the AI's rewrite is already there, or when it lands.
 * The service keeps its real name; this is LJJIIJ on 48.2.3. The one other method with these
 * parameters takes the listener off the list again, so the sign-up is the one that adds it.
 */
internal object CommentToPostBannerListenFingerprint : Fingerprint(
    definingClass = TEXT_TO_IMAGE_SERVICE,
    returnType = "V",
    parameters = listOf("Ljava/lang/String;", COMMENT_INLINE_BANNER_LISTENER),
    filters = listOf(
        methodCall(definingClass = "Ljava/util/concurrent/CopyOnWriteArrayList;", name = "addIfAbsent"),
    ),
)

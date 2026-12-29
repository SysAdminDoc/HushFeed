/*
 * Copyright 2026 Hushfeed contributors
 * https://github.com/SysAdminDoc/hushfeed
 */
package app.morphe.patches.tiktok.feedfilter

import app.morphe.patcher.Fingerprint
import app.morphe.patcher.fieldAccess
import app.morphe.patcher.methodCall
import app.morphe.patcher.util.proxy.mutableTypes.MutableMethod
import app.morphe.patches.tiktok.shared.guardAtEntry

/**
 * TikTok's Promote offers on your own videos (#695). The promote service answers one question
 * per offer, and TikTok shows the offer only on a yes: the banner under a video you posted, the
 * Promote button beside its views, and the push it shows once a post goes up. The service's class
 * keeps its name; its methods are renamed by every build, so each is found by its return, its
 * parameters and a key only it loads.
 */
internal const val COMMERCE_PROMOTE_SERVICE =
    "Lcom/ss/android/ugc/aweme/commercialize/promote/service/CommercePromoteService;"
internal const val PROMOTE_OFFERS_CLASS = "Lapp/morphe/extension/tiktok/feedfilter/PromoteOffers;"
private const val PROMOTE_AWEME = "Lcom/ss/android/ugc/aweme/feed/model/Aweme;"
private const val PROMOTE_STRING = "Ljava/lang/String;"

/** Whether a video shows the Promote banner. "bottom_banner" is also logged by two void loggers. */
internal object PromoteBannerCheckFingerprint : Fingerprint(
    definingClass = COMMERCE_PROMOTE_SERVICE,
    returnType = "Z",
    parameters = listOf(PROMOTE_AWEME, "Ljava/lang/Boolean;", PROMOTE_STRING, PROMOTE_STRING),
    strings = listOf("bottom_banner", "no_entrance"),
)

/** Whether a video shows the Promote button. "bottom_button" is also logged by two void loggers. */
internal object PromoteButtonCheckFingerprint : Fingerprint(
    definingClass = COMMERCE_PROMOTE_SERVICE,
    returnType = "Z",
    parameters = listOf(PROMOTE_AWEME, PROMOTE_STRING, PROMOTE_STRING),
    strings = listOf("bottom_button", "no_entrance"),
)

/**
 * The push after a post goes up: "Your video is uploaded. Tap go to start promoting it." A yes
 * means it showed, and the publish flow stops there; a no lets the flow go on as it does for a
 * video Promote doesn't take. The first parameter is an obfuscated activity type.
 */
internal object PromotePostPushFingerprint : Fingerprint(
    definingClass = COMMERCE_PROMOTE_SERVICE,
    returnType = "Z",
    parameters = listOf("L", PROMOTE_AWEME, PROMOTE_STRING),
    strings = listOf("promote_post_push_list"),
)

internal const val PROMOTE_BUBBLE_BUSINESS = "Lcom/ss/android/ugc/aweme/feed/model/AwemeBubbleBusiness;"

/**
 * The Promote bubble over a video you posted (#695), the "Promote_bubble_show" tip. The cell's
 * first-frame runnable shows it, and only for a video of yours with a Promote entry whose bubble
 * TikTok sent as PROMOTE business with text, so no other bubble passes through here. Its class
 * and method are renamed by every build; it's the one method outside the enum that reads
 * AwemeBubbleBusiness.PROMOTE, on a runnable.
 */
internal object PromoteBubbleFingerprint : Fingerprint(
    returnType = "V",
    parameters = listOf(),
    filters = listOf(
        methodCall(definingClass = PROMOTE_AWEME, name = "getHasPromoteEntry"),
        fieldAccess(definingClass = PROMOTE_BUBBLE_BUSINESS, name = "PROMOTE"),
    ),
    custom = { _, classDef -> "Ljava/lang/Runnable;" in classDef.interfaces },
)

/** Puts the switch in front of the Promote bubble: on, it returns before TikTok builds it. */
internal fun MutableMethod.skipPromoteBubble() = guardAtEntry(
    "Feed filter",
    "invoke-static {}, $PROMOTE_OFFERS_CLASS->hideBubble()Z",
    "return-void",
)

/** The three checks, in the order the row's summary names the offers. */
internal val promoteOfferChecks = listOf(
    PromoteBannerCheckFingerprint to "hideBanner",
    PromoteButtonCheckFingerprint to "hideButton",
    PromotePostPushFingerprint to "hidePostPush",
)

/** Puts the switch in front of one check: on, the check answers no before TikTok asks anything. */
internal fun MutableMethod.answerNoToPromote(hook: String) = guardAtEntry(
    "Feed filter",
    "invoke-static {}, $PROMOTE_OFFERS_CLASS->$hook()Z",
    """
        const/4 v0, 0x0
        return v0
    """,
)

/*
 * Copyright 2026 Hushfeed contributors
 * https://github.com/SysAdminDoc/hushfeed
 */
package app.morphe.patches.tiktok.misc.inbox

import app.morphe.patcher.Fingerprint
import app.morphe.patcher.util.proxy.mutableTypes.MutableMethod
import app.morphe.util.addInstructions

private const val LOG = "Lapp/morphe/extension/tiktok/inbox/NotificationLog;"
internal const val IN_APP_ALERT = "Lcom/ss/android/ugc/aweme/innerpush/api/model/InnerPushMessage;"

/** Every push TikTok is handed, whatever carried it, before anything decides whether it shows. */
internal object PushReceivedFingerprint : Fingerprint(
    definingClass = "Lcom/ss/android/ugc/awemepushlib/di/ies/MessageHandler;",
    returnType = "V",
    parameters = listOf("Landroid/content/Context;", "I", "Ljava/lang/String;", "I", "Ljava/lang/String;"),
    custom = { method, _ -> method.name == "onHandleMessage" },
)

/** Every alert the open app takes in, over its socket, from a push or from its own poll. */
internal object InAppAlertReceivedFingerprint : Fingerprint(
    definingClass = IN_APP_ALERT,
    returnType = "V",
    parameters = listOf("L"),
    custom = { method, _ -> method.name == "markReceiveFrom" },
)

/**
 * Hands the notification log (#814) what TikTok receives, not only what it posts: the push's own
 * JSON, each in-app alert and each page of the Activity list, all as they arrive.
 */
internal fun keepNotificationLog(push: MutableMethod, alert: MutableMethod, activityPage: MutableMethod) {
    push.addInstructions(0, "invoke-static/range { p3 .. p3 }, $LOG->received(Ljava/lang/String;)V")
    alert.addInstructions(0, "invoke-static/range { p0 .. p0 }, $LOG->alerted(Ljava/lang/Object;)V")
    activityPage.addInstructions(0, "invoke-static/range { p1 .. p1 }, $LOG->listed(Ljava/lang/Object;)V")
}

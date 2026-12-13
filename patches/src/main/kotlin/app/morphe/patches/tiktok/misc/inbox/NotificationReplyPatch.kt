/*
 * Copyright 2026 Hushfeed contributors
 * https://github.com/SysAdminDoc/hushfeed
 */
package app.morphe.patches.tiktok.misc.inbox

import app.morphe.patcher.Fingerprint
import app.morphe.patcher.patch.PatchException
import app.morphe.patcher.util.proxy.mutableTypes.MutableMethod
import app.morphe.patches.shared.compat.AppCompatibilities
import app.morphe.patches.tiktok.misc.extension.sharedExtensionPatch
import app.morphe.patches.tiktok.misc.settings.configurableBytecodePatch as bytecodePatch
import app.morphe.util.addInstruction
import com.android.tools.smali.dexlib2.AccessFlags
import com.android.tools.smali.dexlib2.iface.Method

private const val PUSH_CLEAR_OWNER = "Lcom/ss/android/ugc/awemepushlib/interaction/PushService;"

/**
 * How TikTok clears one of its notifications: by tag and id, with a plain cancel. The direct
 * reply receiver calls it right after it sends a reply typed into a message notification (#684),
 * and the dislike button after it reports a push. The class and the method keep their names.
 */
internal object PushClearNotificationFingerprint : Fingerprint(
    definingClass = PUSH_CLEAR_OWNER,
    name = "clearNotificationId",
    returnType = "V",
    parameters = listOf("Ljava/lang/String;", "Landroid/content/Context;", "I"),
)

/**
 * The extension call at the top of the clear, with the tag in p1, the context in p2 and the id in
 * p3 (an instance method, so p0 is the service). Every operand has to fit a four-bit call.
 */
internal fun replyClearHook(method: Method): String {
    val code = method.implementation
        ?: throw PatchException("Notification replies: ${method.name} has no code.")
    if (AccessFlags.STATIC.isSet(method.accessFlags) || code.registerCount > 16) {
        throw PatchException("Notification replies: ${method.definingClass}->${method.name} no longer fits the hook.")
    }
    return "invoke-static {p2, p1, p3}, " +
        "Lapp/morphe/extension/tiktok/inbox/NotificationReplies;->beforeClear(Landroid/content/Context;Ljava/lang/String;I)V"
}

/** Lets the extension finish a replied-to notification before TikTok's cancel runs. */
internal fun MutableMethod.finishRepliesBeforeClear() {
    addInstruction(0, replyClearHook(this))
}

/**
 * Clears the spinner a reply sent from a message notification leaves behind on Android 15 and
 * newer (#684). No name, so it's never picked on its own: Block suggested video notifications
 * and Notification controls bring it in, the way they bring in the notification filter.
 */
internal val notificationReplyPatch = bytecodePatch {
    dependsOn(sharedExtensionPatch)
    compatibleWith(*AppCompatibilities.tiktok())

    execute {
        PushClearNotificationFingerprint.method.finishRepliesBeforeClear()
    }
}

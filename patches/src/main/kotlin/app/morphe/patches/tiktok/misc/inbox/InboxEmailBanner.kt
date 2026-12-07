/*
 * Copyright 2026 Hushfeed contributors
 * https://github.com/SysAdminDoc/hushfeed
 */
package app.morphe.patches.tiktok.misc.inbox

import app.morphe.patcher.Fingerprint
import app.morphe.patcher.extensions.InstructionExtensions.getInstruction
import app.morphe.patcher.util.proxy.mutableTypes.MutableMethod
import app.morphe.patcher.util.smali.ExternalLabel
import app.morphe.patches.tiktok.shared.requireLocals
import app.morphe.util.addInstructionsWithLabels
import app.morphe.util.getReference
import app.morphe.util.indexOfFirstInstructionOrThrow
import com.android.tools.smali.dexlib2.Opcode
import com.android.tools.smali.dexlib2.iface.reference.MethodReference

/** The banner's id in the Inbox's banner slot, which it posts twice when it shows (48.1.3). */
internal const val EMAIL_BANNER_ID = "ug_channel_auth_guide"

/**
 * The Inbox's "Subscribe to get emails when people interact with your account" banner (#641).
 * UgTopInboxBannerAssem keeps its real name and its Assem onResume, which posts TOP_SHOW and
 * the banner's text to the Inbox's banner slot unless the banner already showed this session.
 * Its onCreate posts DISMISS first, so a resume that posts nothing leaves the slot empty. The
 * banner's own close button only holds it off for a few days before the server offers it again.
 */
internal object InboxEmailBannerResumeFingerprint : Fingerprint(
    definingClass = "/UgTopInboxBannerAssem;",
    name = "onResume",
    returnType = "V",
    parameters = listOf(),
    strings = listOf(EMAIL_BANNER_ID),
)

/**
 * Puts the email prompt switch right after the Assem's own onResume, which has to run for the
 * Inbox's other parts to keep their lifecycle. With the switch on the rest of the resume, the
 * part that builds and posts the banner, never runs. The answer lands in v0, a local the
 * resume writes next anyway (it has 22 registers on 48.1.3).
 */
internal fun MutableMethod.hideEmailBanner(patch: String) {
    requireLocals(patch, 1)
    val superIndex = indexOfFirstInstructionOrThrow {
        opcode == Opcode.INVOKE_SUPER && getReference<MethodReference>()?.name == "onResume"
    }
    addInstructionsWithLabels(
        superIndex + 1,
        """
            invoke-static {}, Lapp/morphe/extension/tiktok/inbox/InboxControls;->shouldHideEmailBanner()Z
            move-result v0
            if-eqz v0, :morphe_email_banner_kept
            return-void
        """,
        ExternalLabel("morphe_email_banner_kept", getInstruction(superIndex + 1)),
    )
}

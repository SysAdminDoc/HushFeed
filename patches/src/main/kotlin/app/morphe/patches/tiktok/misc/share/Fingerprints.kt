/*
 * Forked from:
 * https://gitlab.com/ReVanced/revanced-patches/-/blob/main/patches/src/main/kotlin/app/revanced/patches/tiktok/misc/share/Fingerprints.kt
 */
package app.morphe.patches.tiktok.misc.share

import app.morphe.patcher.Fingerprint
import com.android.tools.smali.dexlib2.AccessFlags

internal object ShareUrlTrackerFingerprint : Fingerprint(
    returnType = "Ljava/lang/String;",
    strings = listOf("utm_campaign", "share_link_id"),
    custom = { method, _ ->
        AccessFlags.STATIC.isSet(method.accessFlags) &&
            method.parameterTypes.count { it == "Ljava/lang/String;" } >= 2
    },
)

/**
 * TikTok Lite's share link builders (#588), the one its video share uses and its share service's,
 * each taking the link first. In Lite the fingerprint above finds the QR code link instead.
 */
internal object LiteShareLinkFingerprint : Fingerprint(
    returnType = "Ljava/lang/String;",
    strings = listOf("client_share", "share_link_id"),
    custom = { method, _ -> method.parameterTypes.firstOrNull()?.toString() == "Ljava/lang/String;" },
)

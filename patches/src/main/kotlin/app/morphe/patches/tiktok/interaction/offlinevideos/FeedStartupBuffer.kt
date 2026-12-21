/*
 * Copyright 2026 Hushfeed contributors
 * https://github.com/SysAdminDoc/hushfeed
 */
package app.morphe.patches.tiktok.interaction.offlinevideos

import app.morphe.patcher.Fingerprint
import app.morphe.patcher.patch.PatchException
import app.morphe.patcher.string
import app.morphe.patcher.util.proxy.mutableTypes.MutableMethod
import app.morphe.util.addInstructions
import app.morphe.util.getReference
import com.android.tools.smali.dexlib2.AccessFlags
import com.android.tools.smali.dexlib2.Opcode
import com.android.tools.smali.dexlib2.iface.reference.MethodReference

internal const val FEED_BUFFER = "Lapp/morphe/extension/tiktok/offline/FeedStartupBuffer;"
private const val AWEME = "Lcom/ss/android/ugc/aweme/feed/model/Aweme;"

// The same single-video helper as the feed panel, with an optional tag after the video.
internal object FeedSegmentFingerprint : Fingerprint(
    parameters = listOf("I", AWEME, "Ljava/lang/String;"),
    returnType = "Z",
    filters = listOf(string("player_preload_subtitles_limit")),
    custom = { method, owner ->
        AccessFlags.PUBLIC.isSet(owner.accessFlags) && AccessFlags.STATIC.isSet(method.accessFlags) &&
            AccessFlags.PUBLIC.isSet(method.accessFlags) && method.implementation?.instructions?.any {
                it.getReference<MethodReference>()?.name == "getProperPlayAddr"
            } == true
    },
)

internal object FeedSaverFingerprint : Fingerprint(
    parameters = emptyList(),
    returnType = "I",
    filters = listOf(string("data_saver_mode")),
    custom = { method, owner ->
        AccessFlags.PUBLIC.isSet(owner.accessFlags) && AccessFlags.PUBLIC.isSet(method.accessFlags) &&
            AccessFlags.STATIC.isSet(method.accessFlags)
    },
)

internal fun prepareFeedBuffer(
    player: MutableMethod,
    segment: MutableMethod,
    saver: MutableMethod,
    loadBridge: MutableMethod,
    saverBridge: MutableMethod,
): () -> Unit {
    if (player.implementation?.instructions?.none {
            it.opcode == Opcode.INVOKE_STATIC && it.getReference<MethodReference>() == saver
        } != false
    ) throw PatchException("Feed prefetch: the player no longer checks Data Saver.")
    return {
        loadBridge.addInstructions(
            0,
            """
                check-cast p1, $AWEME
                invoke-static {p0, p1, p2}, $segment
                move-result p0
                return p0
            """,
        )
        saverBridge.addInstructions(
            0,
            """
                invoke-static {}, $saver
                move-result v0
                return v0
            """,
        )
    }
}

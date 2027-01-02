/*
 * Copyright 2026 Hushfeed contributors
 * https://github.com/SysAdminDoc/hushfeed
 */
package app.morphe.patches.tiktok.interaction.quality

import app.morphe.patcher.Fingerprint
import app.morphe.patcher.patch.PatchException
import app.morphe.patcher.patch.classDefBy
import app.morphe.patcher.util.proxy.mutableTypes.MutableMethod
import app.morphe.util.addInstruction
import app.morphe.util.getReference
import com.android.tools.smali.dexlib2.AccessFlags
import com.android.tools.smali.dexlib2.Opcode
import com.android.tools.smali.dexlib2.iface.ClassDef
import com.android.tools.smali.dexlib2.iface.Method
import com.android.tools.smali.dexlib2.iface.reference.FieldReference
import com.android.tools.smali.dexlib2.iface.reference.MethodReference

internal const val LITE_FEED_PAGE = "Lcom/ss/android/ugc/aweme/main/homepage/fragment/FeedFragment;"
private const val LITE_WEB_PAGES = "Lcom/ss/android/ugc/aweme/spark/util/ISparkService;"

/**
 * Where TikTok Lite gets its comment page ready before anyone opens it (`FeedFragment.Rp` on
 * 47.8.2, #860). Lite's comments are a page of its web engine, and this loads that page's files,
 * once for as long as the app runs.
 */
internal fun liteCommentWarmUp(feed: ClassDef): Method {
    val found = feed.methods.filter { method ->
        val code = method.implementation?.instructions?.toList().orEmpty()
        AccessFlags.STATIC.isSet(method.accessFlags) && method.returnType == "V" && method.parameterTypes.isEmpty() &&
            code.any { it.opcode == Opcode.SGET_OBJECT && it.getReference<FieldReference>()?.name == "COMMENT" } &&
            code.any {
                it.opcode == Opcode.INVOKE_INTERFACE &&
                    it.getReference<MethodReference>()?.definingClass == LITE_WEB_PAGES
            }
    }
    return found.singleOrNull()
        ?: throw PatchException("Playback quality: expected one place that readies Lite's comments, found ${found.size}.")
}

/**
 * Lite's answer to a video's first frame (`LX/FAZ.LB`). It readies the comments there only when the
 * video was opened from somewhere else, like a profile or a search, and never on For You.
 */
internal fun liteFirstFrame(warmUp: Method) = Fingerprint(
    returnType = "V",
    parameters = listOf("Ljava/lang/String;", "L", "J"),
    custom = { method, _ ->
        method.implementation?.instructions?.any { instruction ->
            instruction.opcode == Opcode.INVOKE_STATIC && instruction.getReference<MethodReference>()?.let {
                it.definingClass == LITE_FEED_PAGE && it.name == warmUp.name && it.parameterTypes.isEmpty()
            } == true
        } == true
    },
)

/** The first frame of any video readies them now, so a tap on For You finds the page loaded. */
internal fun MutableMethod.warmUpLiteComments(warmUp: Method) =
    addInstruction(0, "invoke-static {}, $LITE_FEED_PAGE->${warmUp.name}()V")

internal fun hookLiteCommentWarmUp() {
    val warmUp = liteCommentWarmUp(classDefBy(LITE_FEED_PAGE))
    val frames = liteFirstFrame(warmUp).matchAllOrNull().orEmpty()
    val frame = frames.singleOrNull()
        ?: throw PatchException("Playback quality: expected one answer to Lite's first frame, found ${frames.size}.")
    frame.method.warmUpLiteComments(warmUp)
}

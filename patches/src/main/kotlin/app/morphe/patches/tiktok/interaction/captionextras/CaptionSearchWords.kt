/*
 * Copyright 2026 Hushfeed contributors
 * https://github.com/SysAdminDoc/hushfeed
 */
package app.morphe.patches.tiktok.interaction.captionextras

import app.morphe.patcher.Fingerprint
import app.morphe.patcher.patch.PatchException
import app.morphe.patcher.util.proxy.mutableTypes.MutableMethod
import app.morphe.util.addInstructionsAtControlFlowLabel
import app.morphe.util.getReference
import com.android.tools.smali.dexlib2.AccessFlags
import com.android.tools.smali.dexlib2.Opcode
import com.android.tools.smali.dexlib2.iface.Method
import com.android.tools.smali.dexlib2.iface.instruction.OneRegisterInstruction
import com.android.tools.smali.dexlib2.iface.reference.StringReference

internal const val CAPTION_SEARCH_WORDS = "Lapp/morphe/extension/tiktok/feed/CaptionSearchWords;"

/** What this logs for a caption it leaves plain because it's shown in another language. */
private const val TRANSLATED = "TRANSLATED"

/**
 * The method that finishes a caption's text (0AjF.LIZ on 48.3.3), for the feed, photo posts and the
 * caption panel. It takes the text and the video's search words and puts a dotted line and a tap on
 * each word it finds. Its last boolean says the caption is shown in another language, and then the
 * text comes back plain.
 */
internal fun Method.isCaptionFinish(): Boolean =
    AccessFlags.STATIC.isSet(accessFlags) && returnType == "Ljava/lang/CharSequence;" &&
        parameterTypes.map(CharSequence::toString).let { takes ->
            takes.take(6) == listOf(
                "Ljava/lang/CharSequence;", "Landroid/content/Context;",
                "Lcom/ss/android/ugc/aweme/feed/model/Aweme;", "Ljava/util/List;", "Ljava/lang/String;", "Z",
            ) && takes.takeLast(2) == listOf("Z", "I")
        }

internal object CaptionFinishFingerprint : Fingerprint(
    returnType = "Ljava/lang/CharSequence;",
    strings = listOf(TRANSLATED),
    custom = { method, _ -> method.isCaptionFinish() },
)

/** The if on the "shown in another language" flag, and the flag's register: the second to last parameter. */
internal fun Method.plainCaptionCheck(): Pair<Int, Int> {
    val body = implementation?.instructions?.toList().orEmpty()
    val flag = (implementation?.registerCount ?: 0) - 2
    val logged = body.indexOfFirst { it.getReference<StringReference>()?.string == TRANSLATED }
    val check = body.subList(0, maxOf(logged, 0)).indexOfLast {
        it.opcode == Opcode.IF_EQZ && (it as OneRegisterInstruction).registerA == flag
    }
    if (check < 0) {
        throw PatchException("Hide caption extras: $definingClass->$name no longer asks whether the caption is translated")
    }
    return check to flag
}

/** Asks the switch along with TikTok's own flag, so a caption's words stay plain either way. */
internal fun MutableMethod.keepCaptionWordsPlain() {
    val (check, flag) = plainCaptionCheck()
    addInstructionsAtControlFlowLabel(
        check,
        """
            invoke-static/range { v$flag .. v$flag }, $CAPTION_SEARCH_WORDS->plain(Z)Z
            move-result v$flag
        """,
    )
}

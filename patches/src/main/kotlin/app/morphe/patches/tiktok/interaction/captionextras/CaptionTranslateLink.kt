/*
 * Copyright 2026 Hushfeed contributors
 * https://github.com/SysAdminDoc/hushfeed
 */
package app.morphe.patches.tiktok.interaction.captionextras

import app.morphe.patcher.Fingerprint
import app.morphe.patcher.patch.PatchException
import app.morphe.patcher.util.proxy.mutableTypes.MutableMethod
import app.morphe.patches.tiktok.shared.guardAtEntry
import app.morphe.util.addInstructions
import app.morphe.util.addInstructionsWithLabels
import app.morphe.util.getReference
import com.android.tools.smali.dexlib2.AccessFlags
import com.android.tools.smali.dexlib2.iface.Method
import com.android.tools.smali.dexlib2.iface.reference.MethodReference
import com.android.tools.smali.dexlib2.iface.reference.StringReference

internal const val CAPTION_TRANSLATE_LINK = "Lapp/morphe/extension/tiktok/feed/CaptionTranslateLink;"
internal const val TRANSLATION_ROW = "Lcom/ss/android/ugc/aweme/translation/ui/TranslationStatusAssem;"
internal const val TRANSLATION_CONTROLS = "Lcom/ss/android/ugc/aweme/translation/ui/TranslationControlsAssem;"
private const val VIDEO = "Lcom/ss/android/ugc/aweme/feed/model/Aweme;"
private const val WHAT = "Hide caption extras"

private fun Method.takes() = parameterTypes.map(CharSequence::toString)

/**
 * Whether a caption is already in the reader's language (08qZ.LJJIJIL on 48.3.3), off the video's
 * or the photo post's language. Only the caption asks, to skip the link and the room for it.
 */
internal fun Method.isSameLanguageCheck(): Boolean {
    if (!AccessFlags.STATIC.isSet(accessFlags) || returnType != "Z" || takes() != listOf(VIDEO)) return false
    val calls = implementation?.instructions?.mapNotNull { it.getReference<MethodReference>()?.name } ?: return false
    return "getPhotoTitleLanguageCode" in calls && "getDescLanguage" in calls
}

internal object CaptionSameLanguageFingerprint : Fingerprint(
    returnType = "Z",
    parameters = listOf(VIDEO),
    custom = { method, _ -> method.isSameLanguageCheck() },
)

/** The caption's own link takes its text, or its leave, from a state here. No state hides it. */
internal object CaptionLinkStateFingerprint : Fingerprint(
    returnType = "V",
    parameters = listOf("L"),
    strings = listOf("updateSeeXXXButtonText, not show translate button, state:"),
)

/** The row under a caption: (state, leave it empty, two styles, the row's place). */
internal fun Method.isTranslationRow(): Boolean =
    definingClass == TRANSLATION_ROW && returnType == "V" &&
        takes().let { it.size == 5 && it[1] == "Z" && it[4] == "Landroid/view/View;" }

internal object TranslationRowFingerprint : Fingerprint(
    definingClass = TRANSLATION_ROW,
    returnType = "V",
    custom = { method, _ -> method.isTranslationRow() },
)

/** What holds the row, shown or gone. */
internal fun Method.isTranslationPlace(): Boolean =
    definingClass == TRANSLATION_CONTROLS && returnType == "V" && takes() == listOf("Z") &&
        implementation?.instructions?.any { it.getReference<StringReference>()?.string == "translation_controls" } == true

internal object TranslationPlaceFingerprint : Fingerprint(
    definingClass = TRANSLATION_CONTROLS,
    returnType = "V",
    parameters = listOf("Z"),
    custom = { method, _ -> method.isTranslationPlace() },
)

/**
 * A caption with no room for its own link, like a photo post's, asks for the row instead. The row
 * then shows a view it already had, without being filled again (setRollbackFromWeakenButton).
 */
internal fun Method.isTranslationRowCall(): Boolean {
    if (definingClass != TRANSLATION_CONTROLS || returnType != "V" || takes() != listOf("Z")) return false
    return implementation?.instructions?.any { code ->
        val call = code.getReference<MethodReference>()
        call?.name == "<init>" && call.parameterTypes.map(CharSequence::toString).let {
            it.size == 3 && it[0] == TRANSLATION_CONTROLS && it[1] == "Z"
        }
    } == true
}

internal object TranslationRowCallFingerprint : Fingerprint(
    definingClass = TRANSLATION_CONTROLS,
    returnType = "V",
    parameters = listOf("Z"),
    custom = { method, _ -> method.isTranslationRowCall() },
)

internal fun MutableMethod.answerSameLanguage() {
    guardAtEntry(WHAT, "invoke-static {}, $CAPTION_TRANSLATE_LINK->hide()Z", "const/4 v0, 0x1\nreturn v0")
}

internal fun MutableMethod.dropLinkState() {
    val state = implementation!!.registerCount - 1
    if (state > 255 || state < 2) throw PatchException("$WHAT: $definingClass->$name keeps the link's state in v$state")
    addInstructionsWithLabels(
        0,
        """
            invoke-static {}, $CAPTION_TRANSLATE_LINK->hide()Z
            move-result v0
            if-eqz v0, :morphe_link_kept
            const/16 v$state, 0x0
            :morphe_link_kept
            nop
        """,
    )
}

internal fun MutableMethod.emptyTranslationRow() {
    val empty = implementation!!.registerCount - 4
    addInstructions(
        0,
        """
            invoke-static/range { v$empty .. v$empty }, $CAPTION_TRANSLATE_LINK->emptyRow(Z)Z
            move-result v$empty
        """,
    )
}

/** For a method whose one argument says whether the row shows. */
internal fun MutableMethod.keepTranslationRowAway() {
    val shown = implementation!!.registerCount - 1
    addInstructions(
        0,
        """
            invoke-static/range { v$shown .. v$shown }, $CAPTION_TRANSLATE_LINK->showRow(Z)Z
            move-result v$shown
        """,
    )
}

/** Finds all five places before the first write. */
internal fun resolveCaptionTranslateLink(): () -> Unit {
    val same = CaptionSameLanguageFingerprint.method
    val state = CaptionLinkStateFingerprint.method
    val row = TranslationRowFingerprint.method
    val place = TranslationPlaceFingerprint.method
    val call = TranslationRowCallFingerprint.method
    if (same.definingClass != state.definingClass) {
        throw PatchException("$WHAT: ${same.definingClass} and ${state.definingClass} don't draw the same caption")
    }
    return {
        same.answerSameLanguage()
        state.dropLinkState()
        row.emptyTranslationRow()
        place.keepTranslationRowAway()
        call.keepTranslationRowAway()
    }
}

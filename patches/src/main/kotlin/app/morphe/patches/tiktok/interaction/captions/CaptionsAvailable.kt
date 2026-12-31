/*
 * Copyright 2026 Hushfeed contributors
 * https://github.com/SysAdminDoc/hushfeed
 */
package app.morphe.patches.tiktok.interaction.captions

import app.morphe.patcher.patch.mutableClassDefBy
import app.morphe.patcher.Fingerprint
import app.morphe.patcher.patch.PatchException
import app.morphe.patcher.util.proxy.mutableTypes.MutableMethod
import app.morphe.patches.tiktok.shared.guardAtEntry
import app.morphe.patches.tiktok.shared.requireLocals
import app.morphe.util.addInstructions
import app.morphe.util.addInstructionsWithLabels
import app.morphe.util.getReference
import com.android.tools.smali.dexlib2.AccessFlags
import com.android.tools.smali.dexlib2.Opcode
import com.android.tools.smali.dexlib2.builder.BuilderOffsetInstruction
import com.android.tools.smali.dexlib2.iface.Method
import com.android.tools.smali.dexlib2.iface.instruction.FiveRegisterInstruction
import com.android.tools.smali.dexlib2.iface.instruction.OneRegisterInstruction
import com.android.tools.smali.dexlib2.iface.reference.FieldReference
import com.android.tools.smali.dexlib2.iface.reference.MethodReference
import com.android.tools.smali.dexlib2.iface.reference.StringReference

/** The server value that places the Captions row on TikTok's Accessibility page: 0 out, 1 first, 2 last. */
internal const val CAPTIONS_ROW_KEY = "enable_captions_a11y_setting"

/** The server value that turns on the caption controls the row works with (fixed caption v2). */
internal const val CAPTION_CONTROLS_KEY = "fixed_caption_v2_consumer_group"

internal const val CAPTIONS_AVAILABLE = "Lapp/morphe/extension/tiktok/captions/CaptionsAvailable;"

/** The experiment read: (namespace, default, key, sticky) answered as an int. */
private val EXPERIMENT_READ_PARAMETERS = listOf("I", "I", "Ljava/lang/String;", "Z")

private fun MethodReference.isExperimentRead() =
    returnType == "I" && parameterTypes.map { it.toString() } == EXPERIMENT_READ_PARAMETERS

/**
 * The lazy that answers where the Captions row goes (#217): a static lambda body that reads
 * [CAPTIONS_ROW_KEY] from TikTok's experiments and boxes the answer. On 47.4.3 it is
 * `AFwS158S0000000_20_I1.invoke$17`, the value behind `X.0m3T.LIZ()`. The experiment registry
 * that lists the key returns nothing, so the return type leaves it out.
 */
internal object CaptionsRowFingerprint : Fingerprint(
    returnType = "Ljava/lang/Object;",
    strings = listOf(CAPTIONS_ROW_KEY),
    custom = { method, _ -> AccessFlags.STATIC.isSet(method.accessFlags) && method.experimentReadAnswer() >= 0 },
)

/**
 * The class initializer that reads [CAPTION_CONTROLS_KEY] into a static int (`X.09Hb` on 47.4.3).
 * The class's one static `()Z` answers whether that int is set, and every caption control asks it.
 */
internal object CaptionControlsGroupFingerprint : Fingerprint(
    name = "<clinit>",
    returnType = "V",
    strings = listOf(CAPTION_CONTROLS_KEY),
    custom = { method, _ -> method.experimentGroupField() != null },
)

/**
 * The index of the `move-result` that takes this method's experiment read, the first after the
 * load of a key, or -1. The hook goes right after it.
 */
internal fun Method.experimentReadAnswer(): Int {
    val instructions = implementation?.instructions?.toList() ?: return -1
    val key = instructions.indexOfFirst {
        (it.opcode == Opcode.CONST_STRING || it.opcode == Opcode.CONST_STRING_JUMBO) &&
            it.getReference<StringReference>() != null
    }
    if (key < 0) return -1
    for (index in key + 1 until instructions.size - 1) {
        val call = instructions[index]
        if (call.opcode != Opcode.INVOKE_VIRTUAL && call.opcode != Opcode.INVOKE_VIRTUAL_RANGE) continue
        if (call.getReference<MethodReference>()?.isExperimentRead() != true) continue
        return if (instructions[index + 1].opcode == Opcode.MOVE_RESULT) index + 1 else -1
    }
    return -1
}

/** The static int field the initializer stores its experiment read in, or null. */
internal fun Method.experimentGroupField(): FieldReference? {
    val answer = experimentReadAnswer()
    if (answer < 0) return null
    val instructions = implementation!!.instructions.toList()
    val register = (instructions[answer] as OneRegisterInstruction).registerA
    val store = instructions.getOrNull(answer + 1) ?: return null
    if (store.opcode != Opcode.SPUT || (store as OneRegisterInstruction).registerA != register) return null
    return store.getReference<FieldReference>()?.takeIf { it.definingClass == definingClass && it.type == "I" }
}

/**
 * Whether this is the question every caption control asks: static, no parameters, answers a
 * boolean, and reads [group], the int the class initializer stored.
 */
internal fun Method.asksCaptionControlsGroup(group: FieldReference): Boolean {
    if (!AccessFlags.STATIC.isSet(accessFlags) || parameterTypes.isNotEmpty() || returnType != "Z") return false
    return implementation?.instructions?.any { instruction ->
        instruction.opcode == Opcode.SGET && instruction.getReference<FieldReference>()?.let {
            it.definingClass == group.definingClass && it.name == group.name && it.type == group.type
        } == true
    } == true
}

/** The one caption controls question among the class's [methods], failing closed on none or several. */
internal fun <M : Method> captionControlsQuestion(methods: Collection<M>, group: FieldReference): M {
    val asks = methods.filter { it.asksCaptionControlsGroup(group) }
    if (asks.size != 1) {
        throw PatchException(
            "Subtitle tools: expected one question about ${group.definingClass}->${group.name}, found ${asks.size}.",
        )
    }
    return asks.single()
}

/** The row's answer goes through the extension, which places a row the server left out. */
internal fun MutableMethod.placeCaptionsRow() {
    val answer = experimentReadAnswer()
    if (answer < 0) throw PatchException("Subtitle tools: $definingClass->$name doesn't take an experiment read.")
    val register = (implementation!!.instructions[answer] as OneRegisterInstruction).registerA
    addInstructions(
        answer + 1,
        """
            invoke-static/range { v$register .. v$register }, $CAPTIONS_AVAILABLE->captionsRow(I)I
            move-result v$register
        """,
    )
}

/** The question answers yes while the extension says so, and TikTok answers otherwise. */
internal fun MutableMethod.keepCaptionControls(patch: String) = guardAtEntry(
    patch,
    "invoke-static {}, $CAPTIONS_AVAILABLE->captionControls()Z",
    """
        const/4 v0, 0x1
        return v0
    """,
)

private const val AWEME = "Lcom/ss/android/ugc/aweme/feed/model/Aweme;"
internal const val CAPTION_ITEM = "Lcom/ss/android/ugc/aweme/feed/model/CaptionItemModel;"
private const val CAPTION_MODEL = "Lcom/ss/android/ugc/aweme/feed/model/CaptionModel;"

/**
 * TikTok's lookup of a video's own caption track (#217), `X.07jY.LJIIIZ` on 48.0.2: static, takes
 * the Aweme, and answers the captionList item whose languageId matches the CaptionModel's
 * originalCaptionLanguage. The Captions panel, the player's caption layer and translation all ask
 * it, and a null answer is what makes TikTok toast that the video has no captions.
 */
internal object OriginalCaptionTrackFingerprint : Fingerprint(
    returnType = CAPTION_ITEM,
    parameters = listOf(AWEME),
    custom = { method, _ -> method.looksUpOriginalCaptionTrack() },
)

internal fun Method.looksUpOriginalCaptionTrack(): Boolean {
    if (!AccessFlags.STATIC.isSet(accessFlags) || returnType != CAPTION_ITEM) return false
    if (parameterTypes.map { it.toString() } != listOf(AWEME)) return false
    val fields = implementation?.instructions?.mapNotNull { it.getReference<FieldReference>() } ?: return false
    return fields.any { it.definingClass == CAPTION_MODEL && it.name == "originalCaptionLanguage" } &&
        fields.any { it.definingClass == CAPTION_MODEL && it.name == "captionList" } &&
        fields.any { it.definingClass == CAPTION_ITEM && it.name == "languageId" }
}

/**
 * The extension answers first. A track it picks is returned as TikTok's own; null runs TikTok's
 * lookup as it always did.
 */
internal fun MutableMethod.keepOriginalCaptionTrack(patch: String) {
    requireLocals(patch, 1)
    val aweme = implementation!!.registerCount - 1
    addInstructionsWithLabels(
        0,
        """
            invoke-static/range { v$aweme .. v$aweme }, $CAPTIONS_AVAILABLE->originalTrack(Ljava/lang/Object;)Ljava/lang/Object;
            move-result-object v0
            if-eqz v0, :morphe_stock_caption_track
            check-cast v0, $CAPTION_ITEM
            return-object v0
            :morphe_stock_caption_track
            nop
        """,
    )
}

/** What TikTok's caption layer logs when it hides a video's own captions as a foreign language (#786). */
internal const val FOREIGN_ORIGINAL_HIDDEN = "foreign_original_hidden"
private const val BOOLEAN = "Ljava/lang/Boolean;"

/**
 * TikTok's caption layer working out what it shows (#786), `X.0D0l.LIZLLL(08Tc, Z)V` on 48.4.2,
 * which logs "calculating UI display state". It first asks whether the video's captions are
 * replaced by a translation, `X.08bP.LJJIJIL(Aweme, Boolean)Z`, handing it whether the line on
 * screen is the video's own (`X.0KOC.LIZIZ`, set in `Oe2` for the original track's sub id or a
 * live line's -1). With Always translate posts on, a yes there or no line yet reads as
 * translated, so the layer hides the video's own captions as a foreign language, logging
 * [FOREIGN_ORIGINAL_HIDDEN], or "hidden_waiting_realtime" for a video TikTok may translate live.
 */
internal object CaptionDisplayStateFingerprint : Fingerprint(
    returnType = "V",
    strings = listOf(FOREIGN_ORIGINAL_HIDDEN),
    custom = { method, _ -> method.translatedAnswer() >= 0 },
)

/**
 * The index of the `move-result` that takes the method's first static `(Aweme, Boolean)Z` call,
 * the translated-or-not question, or -1. The hook goes right after it.
 */
internal fun Method.translatedAnswer(): Int {
    val instructions = implementation?.instructions?.toList() ?: return -1
    for (index in 0 until instructions.size - 1) {
        val call = instructions[index]
        if (call.opcode != Opcode.INVOKE_STATIC) continue
        val target = call.getReference<MethodReference>() ?: continue
        if (target.returnType != "Z" || target.parameterTypes.map { it.toString() } != listOf(AWEME, BOOLEAN)) continue
        return if (instructions[index + 1].opcode == Opcode.MOVE_RESULT) index + 1 else -1
    }
    return -1
}

/** The translated-or-not question the method asks at [Method.translatedAnswer], or null. */
internal fun Method.translatedQuestion(): MethodReference? {
    val answer = translatedAnswer()
    if (answer < 1) return null
    return implementation!!.instructions.elementAt(answer - 1).getReference<MethodReference>()
}

/**
 * TikTok's can-the-captions-show question (#786), `X.08bP.LJJIJLIJ(Aweme, Z)Z` on 48.4.2: the one
 * static `(Aweme, Z)Z` method among the question's class [methods] that asks [question]. It asks
 * with no line (a null Boolean), and a yes there reads as "no captions", which the caption layer's
 * base state, the caption strategy and a dozen other callers take as hidden. Fails closed on none
 * or several.
 */
internal fun <M : Method> captionsShowQuestion(methods: Collection<M>, question: MethodReference): M {
    val asks = methods.filter { method ->
        AccessFlags.STATIC.isSet(method.accessFlags) && method.returnType == "Z" &&
            method.parameterTypes.map { it.toString() } == listOf(AWEME, "Z") &&
            method.translatedQuestion()?.let {
                it.definingClass == question.definingClass && it.name == question.name &&
                    it.parameterTypes.map { type -> type.toString() } == question.parameterTypes.map { type -> type.toString() }
            } == true
    }
    if (asks.size != 1) {
        throw PatchException(
            "Subtitle tools: expected one captions question asking ${question.definingClass}->${question.name}, found ${asks.size}.",
        )
    }
    return asks.single()
}

/** Where [keepForeignOriginal] goes and the registers it uses; throws when it doesn't fit. */
internal fun Method.foreignOriginalSlot(patch: String): Triple<Int, Int, Int> {
    val answer = translatedAnswer()
    if (answer < 0) throw PatchException("$patch: $definingClass->$name doesn't ask whether its captions are translated.")
    val instructions = implementation!!.instructions.toList()
    val asked = (instructions[answer - 1] as FiveRegisterInstruction).registerD
    val result = (instructions[answer] as OneRegisterInstruction).registerA
    if (asked == result || asked > 15 || result > 15) {
        throw PatchException("$patch: $definingClass->$name keeps its answer in v$result and the question's Boolean in v$asked.")
    }
    if (instructions.any { it is BuilderOffsetInstruction && it.target.location.index == answer + 1 }) {
        throw PatchException("$patch: $definingClass->$name branches onto the instruction after its answer.")
    }
    return Triple(answer, asked, result)
}

/**
 * The question's answer goes through the extension, which says no while no translated line is
 * on screen, so the video's own captions stay. The Boolean TikTok asked with goes along, read
 * before anything after the call can change its register.
 */
internal fun MutableMethod.keepForeignOriginal(patch: String) {
    val (answer, asked, result) = foreignOriginalSlot(patch)
    addInstructions(
        answer + 1,
        """
            invoke-static { v$asked, v$result }, $CAPTIONS_AVAILABLE->foreignOriginal(Ljava/lang/Object;I)I
            move-result v$result
        """,
    )
}

/**
 * Keep captions available (#217). Both parts are needed: the row's placement alone draws nothing
 * where the caption controls are off, and the controls alone leave the Accessibility page without
 * its switch. The track lookup then lets a video whose tracks miss TikTok's language match show
 * one of them, and the caption layer keeps the captions of a video TikTok can't translate (#786).
 */
internal fun hookCaptionsAvailable(patch: String) {
    val row = CaptionsRowFingerprint.method
    val initializer = CaptionControlsGroupFingerprint.method
    val group = initializer.experimentGroupField()
        ?: throw PatchException("$patch: ${initializer.definingClass} doesn't store $CAPTION_CONTROLS_KEY.")
    val question = captionControlsQuestion(mutableClassDefBy(initializer.definingClass).methods, group)
    val track = OriginalCaptionTrackFingerprint.method
    val display = CaptionDisplayStateFingerprint.method
    val translated = display.translatedQuestion()
        ?: throw PatchException("$patch: ${display.definingClass}->${display.name} doesn't ask whether its captions are translated.")
    val shows = captionsShowQuestion(mutableClassDefBy(translated.definingClass).methods, translated)
    // Every check that can fail, made before anything changes.
    question.requireLocals(patch, 1)
    track.requireLocals(patch, 1)
    display.foreignOriginalSlot(patch)
    shows.foreignOriginalSlot(patch)

    display.keepForeignOriginal(patch)
    shows.keepForeignOriginal(patch)
    row.placeCaptionsRow()
    question.keepCaptionControls(patch)
    track.keepOriginalCaptionTrack(patch)
}

/*
 * Copyright 2026 Hushfeed contributors
 * https://github.com/SysAdminDoc/hushfeed
 */
package app.morphe.patches.tiktok.misc.translation

import app.morphe.patcher.Fingerprint
import app.morphe.patcher.extensions.InstructionExtensions.getInstruction
import app.morphe.patcher.patch.PatchException
import app.morphe.patcher.patch.classDefByOrNull
import app.morphe.patcher.patch.mutableClassDefBy
import app.morphe.patcher.util.proxy.mutableTypes.MutableMethod
import app.morphe.patcher.util.smali.ExternalLabel
import app.morphe.util.addInstructions
import app.morphe.util.addInstructionsWithLabels
import app.morphe.util.getReference
import com.android.tools.smali.dexlib2.AccessFlags
import com.android.tools.smali.dexlib2.Opcode
import com.android.tools.smali.dexlib2.iface.ClassDef
import com.android.tools.smali.dexlib2.iface.Method
import com.android.tools.smali.dexlib2.iface.instruction.TwoRegisterInstruction
import com.android.tools.smali.dexlib2.iface.reference.FieldReference
import com.android.tools.smali.dexlib2.iface.reference.MethodReference
import com.android.tools.smali.dexlib2.iface.reference.StringReference
import com.android.tools.smali.dexlib2.iface.reference.TypeReference

internal const val SERVICE_TRANSLATIONS = "Lapp/morphe/extension/tiktok/translation/ServiceTranslations;"

private const val SERVICE_COMMENT = "Lcom/ss/android/ugc/aweme/comment/model/Comment;"

/** What TikTok's older batch path gets back for each comment. The name survives obfuscation. */
internal const val TRANSLATION_RESULT = "Lcom/ss/android/ugc/aweme/translation/model/TranslationResult;"

/** What the newer path's comment repo logs as it keeps one comment's translation. */
internal val TRANSLATION_STORE_STRINGS = listOf("CommentTranslationRepo", ", setCache, aid=")

/** The store's parameters: the comment, the translation, its spans, the variant, the language, a flag. */
internal val TRANSLATION_STORE_PARAMETERS = listOf(
    SERVICE_COMMENT, "Ljava/lang/String;", "Ljava/util/List;", "Ljava/lang/String;", "Ljava/lang/String;", "Z",
)

/**
 * Whether [method] is where TikTok's newer comment path keeps one comment's translation: a static
 * void method taking [TRANSLATION_STORE_PARAMETERS] that logs [TRANSLATION_STORE_STRINGS]. On
 * 48.4.2 it is 0Pji.LJJII, which every translation of that path goes through, a batch's and a
 * single comment's alike; the names are R8's.
 */
internal fun Method.isTranslationStore(): Boolean {
    if (!AccessFlags.STATIC.isSet(accessFlags) || returnType != "V") return false
    if (parameterTypes.map { it.toString() } != TRANSLATION_STORE_PARAMETERS) return false
    val strings = implementation?.instructions?.mapNotNull { it.getReference<StringReference>()?.string }
        ?.toSet() ?: return false
    return strings.containsAll(TRANSLATION_STORE_STRINGS)
}

internal object TranslationStoreFingerprint : Fingerprint(
    returnType = "V",
    parameters = TRANSLATION_STORE_PARAMETERS,
    strings = TRANSLATION_STORE_STRINGS,
    custom = { method, _ -> method.isTranslationStore() },
)

/**
 * The translation and its spans go through the extension at the top of the store, before TikTok
 * reads either. The store is static, so p0 is the comment, p1 the translation, p2 the spans and
 * p4 the language, each one register wide.
 */
internal fun MutableMethod.sendStoredTranslationThroughService() {
    val first = implementation!!.registerCount - TRANSLATION_STORE_PARAMETERS.size
    if (first < 0 || first + 4 > 15) {
        throw PatchException("Translate comments: the translation store's arguments sit out of reach in $definingClass->$name.")
    }
    addInstructions(
        0,
        """
            invoke-static {p0, p1, p4}, $SERVICE_TRANSLATIONS->storedText(Ljava/lang/Object;Ljava/lang/String;Ljava/lang/String;)Ljava/lang/String;
            move-result-object p1
            invoke-static {p0, p4, p2}, $SERVICE_TRANSLATIONS->storedExtras(Ljava/lang/Object;Ljava/lang/String;Ljava/util/List;)Ljava/util/List;
            move-result-object p2
        """,
    )
}

/**
 * The map that hands a whole batch's results to the store one comment after another: the
 * `apply(Object)Object` of a class the store's own class creates, which calls the store itself.
 * On 48.4.2 that is 1Gmm. Anything but exactly one stops the patch.
 */
internal fun ClassDef.storeBatchMap(store: Method, classOf: (String) -> ClassDef?): Method {
    val created = methods.flatMap { method ->
        method.implementation?.instructions?.filter { it.opcode == Opcode.NEW_INSTANCE }
            ?.mapNotNull { it.getReference<TypeReference>()?.type } ?: emptyList()
    }.toSet()
    val maps = created.mapNotNull(classOf).flatMap { owner ->
        owner.methods.filter { method ->
            method.name == "apply" && method.returnType == "Ljava/lang/Object;" &&
                method.parameterTypes.map { it.toString() } == listOf("Ljava/lang/Object;") &&
                method.implementation?.instructions?.any { instruction ->
                    instruction.getReference<MethodReference>()?.let {
                        it.definingClass == store.definingClass && it.name == store.name &&
                            it.parameterTypes.map { type -> type.toString() } == TRANSLATION_STORE_PARAMETERS
                    } == true
                } == true
        }
    }
    if (maps.size != 1) {
        throw PatchException("Translate comments: expected one batch map calling the translation store, found ${maps.size}.")
    }
    return maps.single()
}

/** The batch's results reach the extension before the first of them is stored. p1 is the list. */
internal fun MutableMethod.noteStoredBatch() {
    addInstructions(0, "invoke-static/range {p1 .. p1}, $SERVICE_TRANSLATIONS->noteBatch(Ljava/lang/Object;)V")
}

/** Whether [this] reads a result's translation or its spans: what the older path applies. */
internal fun Method.readsTranslationResults(): Boolean =
    implementation?.instructions?.any { it.translationResultRead() != null } == true

private fun com.android.tools.smali.dexlib2.iface.instruction.Instruction.translationResultRead(): String? {
    if (opcode != Opcode.IGET_OBJECT) return null
    val field = getReference<FieldReference>() ?: return null
    if (field.definingClass != TRANSLATION_RESULT) return null
    return field.name.takeIf { it == "translatedContent" || it == "textExtra" }
}

/**
 * Stops the patch unless [this] reads a translation, and every translation read keeps the result
 * in a register of its own that a four-bit call reaches. Asked of every carrier before any of
 * them changes, so a refusal leaves none half hooked.
 */
internal fun Method.checkResultReads() {
    val reads = implementation?.instructions?.mapNotNull { instruction ->
        instruction.translationResultRead()?.let { instruction to it }
    } ?: emptyList()
    if (reads.none { it.second == "translatedContent" }) {
        throw PatchException("Translate comments: $definingClass->$name reads no translation.")
    }
    for ((instruction, field) in reads) {
        val read = instruction as TwoRegisterInstruction
        if (field == "translatedContent" &&
            (read.registerA == read.registerB || read.registerA > 15 || read.registerB > 15)
        ) {
            throw PatchException("Translate comments: the translation read in $definingClass->$name can't be followed.")
        }
    }
}

/**
 * Each read of a result's translation, and of its spans, goes through the extension right after
 * it. Inserted after the read: a jump onto the next instruction keeps its target there, and a
 * path that jumps there never made the read. A translation's read keeps the result in a register
 * of its own, which the extension needs for the comment's id; on 48.4.2 the spans' read writes
 * over its result, so the extension takes the spans by what it said about the translation.
 */
internal fun MutableMethod.routeResultReadsThroughService() {
    checkResultReads()
    val reads = implementation!!.instructions.withIndex()
        .mapNotNull { (index, instruction) -> instruction.translationResultRead()?.let { Triple(index, instruction, it) } }
    for ((index, instruction, field) in reads.reversed()) {
        val read = instruction as TwoRegisterInstruction
        val value = read.registerA
        val result = read.registerB
        if (field == "translatedContent") {
            addInstructions(
                index + 1,
                """
                    invoke-static {v$result, v$value}, $SERVICE_TRANSLATIONS->shownText(Ljava/lang/Object;Ljava/lang/String;)Ljava/lang/String;
                    move-result-object v$value
                """,
            )
        } else {
            addInstructions(
                index + 1,
                """
                    invoke-static/range {v$value .. v$value}, $SERVICE_TRANSLATIONS->shownExtras(Ljava/util/List;)Ljava/util/List;
                    move-result-object v$value
                """,
            )
        }
    }
}

/**
 * The completion waits while the picked service's translations for its batch are still on their
 * way, and the extension runs it again once they're in. First in the method, so nothing TikTok
 * does to the batch happens twice. The skip lands on what was first before it, the completion's
 * own hook included. Needs one register besides the runner, which the runner's own `run()` has.
 */
internal fun MutableMethod.holdForTranslationService() {
    val parameters = (if (AccessFlags.STATIC.isSet(accessFlags)) 0 else 1) + parameterTypes.size
    if (implementation!!.registerCount - parameters < 1) {
        throw PatchException("Translate comments: $definingClass->$name has no register to spare for the translation service.")
    }
    addInstructionsWithLabels(
        0,
        """
            invoke-static/range {p0 .. p0}, $SERVICE_TRANSLATIONS->holds(Ljava/lang/Object;)Z
            move-result v0
            if-eqz v0, :translation_service_go
            return-void
        """,
        ExternalLabel("translation_service_go", getInstruction(0)),
    )
}

/**
 * The reader's own translation service in place of TikTok's translator (#852): where the newer
 * comment path keeps each translation, the map that keeps a batch of them, and the older batch
 * path's text completion. Called after that completion's own hook is in, so the hold comes first.
 */
internal fun hookTranslationService() {
    val store = TranslationStoreFingerprint.method
    val map = mutableClassDefBy(store.definingClass).storeBatchMap(store, ::classDefByOrNull)
    val mapMethod = mutableClassDefBy(map.definingClass).methods.single {
        it.name == map.name && it.parameterTypes.map { type -> type.toString() } == listOf("Ljava/lang/Object;")
    }
    val carriers = textTranslationCompletionCarriers().filter { it.readsTranslationResults() }
    if (carriers.isEmpty()) {
        throw PatchException("Translate comments: no text completion reads a translation result.")
    }
    carriers.forEach { it.checkResultReads() }
    store.sendStoredTranslationThroughService()
    mapMethod.noteStoredBatch()
    carriers.forEach { carrier ->
        carrier.routeResultReadsThroughService()
        carrier.holdForTranslationService()
    }
}

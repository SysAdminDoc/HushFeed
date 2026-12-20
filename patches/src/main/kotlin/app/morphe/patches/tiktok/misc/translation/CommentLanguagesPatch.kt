/*
 * Copyright 2026 Hushfeed contributors
 * https://github.com/SysAdminDoc/hushfeed
 */
package app.morphe.patches.tiktok.misc.translation

import app.morphe.patcher.Fingerprint
import app.morphe.patcher.patch.PatchException
import app.morphe.patcher.patch.classDefBy
import app.morphe.patcher.patch.mutableClassDefBy
import app.morphe.patcher.util.proxy.mutableTypes.MutableMethod
import app.morphe.patches.shared.compat.AppCompatibilities
import app.morphe.patches.tiktok.misc.commenttools.commentBindSite
import app.morphe.patches.tiktok.misc.extension.sharedExtensionPatch
import app.morphe.patches.tiktok.misc.settings.SettingsStatusLoadFingerprint
import app.morphe.patches.tiktok.misc.settings.configurableBytecodePatch as bytecodePatch
import app.morphe.patches.tiktok.misc.settings.settingsPatch
import app.morphe.util.addInstruction
import app.morphe.util.addInstructions
import app.morphe.util.getFreeRegisterProvider
import app.morphe.util.getReference
import com.android.tools.smali.dexlib2.Opcode
import com.android.tools.smali.dexlib2.iface.ClassDef
import com.android.tools.smali.dexlib2.iface.Method
import com.android.tools.smali.dexlib2.iface.reference.FieldReference
import com.android.tools.smali.dexlib2.iface.reference.MethodReference
import com.android.tools.smali.dexlib2.iface.reference.TypeReference

private const val EXT = "Lapp/morphe/extension/tiktok/translation/CommentLanguages;"
private const val BODY = "Lcom/ss/android/ugc/aweme/comment/translation/MultiTranslationBody;"
private const val COMMENT = "Lcom/ss/android/ugc/aweme/comment/model/Comment;"
private const val STRING = "Ljava/lang/String;"
private const val OBJECT = "Ljava/lang/Object;"

/** Use the text request from TikTok's public comment translator. The audio request has a different builder. */
internal object CommentTextRequest : Fingerprint(
    parameters = listOf("Ljava/util/List;", "L", "Z"),
    returnType = "V",
    custom = { method, _ ->
        method.implementation?.instructions?.any {
            it.opcode == Opcode.IPUT_OBJECT && it.getReference<FieldReference>()?.let { field ->
                field.definingClass == BODY && field.name == "trgLang"
            } == true
        } == true
    },
)

internal fun Method.singleCommentRequest(lookup: (String) -> ClassDef): String {
    fun missing(part: String): Nothing = throw PatchException("Translate one comment: no unique $part.")
    val code = implementation?.instructions?.toList() ?: missing("text request")
    val call = code.indices.singleOrNull { index ->
        code[index].opcode == Opcode.INVOKE_INTERFACE && code[index].getReference<MethodReference>()?.let {
            it.parameterTypes.map(CharSequence::toString) == listOf(STRING, STRING, STRING, "I") &&
                it.returnType.startsWith("L")
        } == true
    } ?: missing("comment service")
    val service = code[call].getReference<MethodReference>()!!
    val before = code.take(call)
    val bodyIndex = before.indexOfLast { it.opcode == Opcode.NEW_INSTANCE && it.getReference<TypeReference>()?.type == BODY }
    if (bodyIndex < 0) missing("translation body")
    val request = before.drop(bodyIndex)
    val methods = request.mapNotNull { it.getReference<MethodReference>() }
    val put = methods.singleOrNull {
        it.definingClass == BODY && it.parameterTypes.singleOrNull() == COMMENT && it.returnType == "V"
    } ?: missing("comment writer")
    val json = methods.singleOrNull {
        it.definingClass == BODY && it.parameterTypes.singleOrNull() == "Z" && it.returnType == STRING
    } ?: missing("request serializer")
    val factory = request.filter { it.opcode == Opcode.INVOKE_STATIC }.mapNotNull { it.getReference<MethodReference>() }
        .singleOrNull { it.parameterTypes.map(CharSequence::toString) == listOf("Ljava/lang/Class;", STRING) && it.returnType == OBJECT }
        ?: missing("service factory")
    val host = request.filter { it.opcode == Opcode.SGET_OBJECT }.mapNotNull { it.getReference<FieldReference>() }
        .singleOrNull { it.type == STRING } ?: missing("translation host")
    if (request.none { it.opcode == Opcode.CONST_CLASS && it.getReference<TypeReference>()?.type == service.definingClass }) {
        missing("service class")
    }
    // The no-argument blockingFirst throws NoSuchElementException for an empty stream.
    val first = lookup(service.returnType).methods.singleOrNull { it.takesFirstResponse() }
        ?: missing("first response")
    return """
        check-cast p0, $COMMENT
        new-instance p3, $BODY
        invoke-direct {p3}, $BODY-><init>()V
        iput-object p1, p3, $BODY->trgLang:$STRING
        invoke-virtual {p3, p0}, $put
        const/4 p0, 0x0
        invoke-virtual {p3, p0}, $json
        move-result-object p3
        const-class p4, ${service.definingClass}
        sget-object p0, $host
        invoke-static {p4, p0}, $factory
        move-result-object p4
        check-cast p4, ${service.definingClass}
        const/4 p0, 0x2
        invoke-interface {p4, p1, p3, p2, p0}, $service
        move-result-object p4
        invoke-virtual {p4}, $first
        move-result-object p0
        return-object p0
    """
}

/** The first-value observer subscribes directly. The single-value adapter also throws for an empty stream. */
internal fun Method.takesFirstResponse(): Boolean {
    if (parameterTypes.isNotEmpty() || returnType != OBJECT) return false
    val code = implementation?.instructions ?: return false
    return code.any { it.opcode == Opcode.NEW_INSTANCE &&
        it.getReference<TypeReference>()?.type == "Ljava/util/NoSuchElementException;" } &&
        code.any { it.opcode == Opcode.INVOKE_VIRTUAL && it.getReference<MethodReference>()?.let { call ->
            call.definingClass == definingClass && call.parameterTypes.size == 1 && call.returnType == "V"
        } == true }
}

internal fun MutableMethod.hookLanguageRows() {
    val (index, comment) = commentBindSite()
    if (comment > 15) throw PatchException("Translate one comment: comment register v$comment is too high.")
    val cell = getFreeRegisterProvider(index, 1, listOf(comment)).getFreeRegister4Bit()
    addInstructions(
        index,
        """
            move-object/from16 v$cell, p0
            iget-object v$cell, v$cell, Landroidx/recyclerview/widget/RecyclerView${'$'}ViewHolder;->itemView:Landroid/view/View;
            invoke-static {v$cell, v$comment}, $EXT->bind(Landroid/view/View;Ljava/lang/Object;)V
        """,
    )
}

@Suppress("unused")
val commentLanguagesPatch = bytecodePatch(
    name = "Translate one comment",
    description = "Adds Translate under each comment and reply. Pick one or more languages in Comments. Starts off.",
    default = true,
) {
    category("Comments")
    dependsOn(settingsPatch, sharedExtensionPatch)
    compatibleWith(*AppCompatibilities.tiktok())

    execute {
        val send = CommentTextRequest.matchAllOrNull().orEmpty().singleOrNull()?.originalMethod
            ?: throw PatchException("Translate one comment: the text translator changed.")
        val request = send.singleCommentRequest { classDefBy(it) }
        val stub = mutableClassDefBy(EXT).methods.singleOrNull { it.name == "request" && it.parameterTypes.size == 5 }
            ?: throw PatchException("Translate one comment: missing request method.")
        stub.addInstructions(0, request)
        BaseCommentCellBindFingerprint.method.hookLanguageRows()
        SettingsStatusLoadFingerprint.method.addInstruction(
            0,
            "invoke-static {}, Lapp/morphe/extension/tiktok/settings/SettingsStatus;->enableCommentLanguages()V",
        )
    }
}

/*
 * Copyright 2026 Hushfeed contributors
 * https://github.com/SysAdminDoc/hushfeed
 */
package app.morphe.patches.tiktok.interaction.exactcounts

import app.morphe.patcher.Fingerprint
import app.morphe.patcher.patch.PatchException
import app.morphe.patcher.util.proxy.mutableTypes.MutableMethod
import app.morphe.patches.tiktok.misc.optimizer.isBranchTarget
import app.morphe.patches.tiktok.shared.requireLowRegisters
import app.morphe.util.RegisterLiveness
import app.morphe.util.addInstructions
import app.morphe.util.getReference
import com.android.tools.smali.dexlib2.Opcode
import com.android.tools.smali.dexlib2.iface.Method
import com.android.tools.smali.dexlib2.iface.instruction.OneRegisterInstruction
import com.android.tools.smali.dexlib2.iface.reference.FieldReference
import com.android.tools.smali.dexlib2.iface.reference.MethodReference

private const val NAME = "LIVE supporter scores"
private const val LIVE_PAGE_SCORES = "Lapp/morphe/extension/tiktok/live/LivePageScores;"
private const val JSON_OBJECT = "Lorg/json/JSONObject;"
private const val STRING = "Ljava/lang/String;"

/**
 * The request a LIVE web page makes through TikTok's LIVE "fetch" bridge (X.1JrZ.apply on 48.3.3,
 * #552). Viewer rankings and a battle's contributors are such pages: each asks for its own list,
 * so the server's answer goes to the page without passing TikTok's decoders or formatters. The
 * method sends the request by post or get, times it, and makes JSON of the answer's bytes.
 */
internal object LivePageRequestFingerprint : Fingerprint(
    returnType = "Ljava/lang/Object;",
    parameters = listOf("Ljava/lang/Object;"),
    strings = listOf("netWorkThreadDispatchDuration", "networkExecuteDuration", "dataParseDuration"),
)

/** One place [LivePageRequestFingerprint]'s method has an answer: the hook goes in at [index]. */
internal data class LivePageAnswer(val index: Int, val register: Int)

/** Where the method holds an answer, and the fields its hooks read. */
internal class LivePageAnswers(
    /** The page's address for the request. */
    val url: FieldReference,
    /** The answer's bytes. */
    val body: FieldReference,
    /** Right after each request, with the answer in [LivePageAnswer.register]. */
    val requests: List<LivePageAnswer>,
    /** Right after a protobuf answer became JSON, with that in [LivePageAnswer.register]. */
    val decoded: LivePageAnswer,
)

internal fun livePageAnswers(method: Method): LivePageAnswers {
    fun missing(what: String): Nothing = throw PatchException("$NAME: $what wasn't found in ${method.definingClass}")
    val code = method.implementation?.instructions?.toList() ?: missing("the page request")
    fun fields(accept: (FieldReference) -> Boolean) = code.mapNotNull { instruction ->
        instruction.takeIf { it.opcode == Opcode.IGET_OBJECT }?.getReference<FieldReference>()?.takeIf(accept)
    }.distinctBy { "${it.definingClass}->${it.name}" }
    val url = fields { it.definingClass == method.definingClass && it.type == STRING }.singleOrNull()
        ?: missing("the request's address")
    val body = fields { it.type == "[B" }.singleOrNull() ?: missing("the answer's bytes")
    fun after(call: Int): LivePageAnswer {
        val result = code.getOrNull(call + 1)?.takeIf { it.opcode == Opcode.MOVE_RESULT_OBJECT }
            ?: missing("the answer")
        if (method.isBranchTarget(call + 2)) missing("an answer nothing jumps past")
        return LivePageAnswer(call + 2, (result as OneRegisterInstruction).registerA)
    }
    val requests = code.indices.filter { index ->
        code[index].opcode == Opcode.INVOKE_INTERFACE && code[index].getReference<MethodReference>()!!.let {
            it.returnType == body.definingClass && it.parameterTypes.isEmpty()
        }
    }.map(::after)
    // One for post and one for get.
    if (requests.size != 2) missing("the two requests")
    val decoded = code.indices.singleOrNull { index ->
        code[index].opcode == Opcode.INVOKE_STATIC && code[index].getReference<MethodReference>()!!.let {
            it.returnType == JSON_OBJECT &&
                it.parameterTypes.map(CharSequence::toString) == listOf(STRING, STRING, STRING, "[B")
        }
    }?.let(::after) ?: missing("the protobuf answer")
    return LivePageAnswers(url, body, requests, decoded)
}

/** Hands each answer to LivePageScores before the page gets it, and puts back what it returns. */
internal fun MutableMethod.hookLivePageAnswers(answers: LivePageAnswers) {
    requireLowRegisters(NAME)
    val live = RegisterLiveness.of(this)
    val locals = 0 until implementation!!.registerCount - 2
    fun scratch(answer: LivePageAnswer, count: Int) =
        (locals - live.liveInto(answer.index) - answer.register).take(count).also {
            if (it.size < count) throw PatchException("$NAME: no spare register where the answer comes in")
        }
    val url = "${answers.url.definingClass}->${answers.url.name}:${answers.url.type}"
    val body = "${answers.body.definingClass}->${answers.body.name}:${answers.body.type}"
    val hooks = answers.requests.map { answer ->
        val (address, bytes) = scratch(answer, 2)
        answer.index to """
            iget-object v$address, p0, $url
            iget-object v$bytes, v${answer.register}, $body
            invoke-static {v$address, v$bytes}, $LIVE_PAGE_SCORES->body(Ljava/lang/String;[B)[B
            move-result-object v$bytes
            iput-object v$bytes, v${answer.register}, $body
        """
    } + scratch(answers.decoded, 1).let { (address) ->
        answers.decoded.index to """
            iget-object v$address, p0, $url
            invoke-static {v$address, v${answers.decoded.register}}, $LIVE_PAGE_SCORES->json(Ljava/lang/String;Ljava/lang/Object;)V
        """
    }
    // From the end, so each index still stands.
    hooks.sortedByDescending { it.first }.forEach { (index, smali) -> addInstructions(index, smali) }
}

internal const val PREFETCH_WORKER = "Lcom/bytedance/lynx/hybrid/prefetch/bridge/WorkerEnvModule;"

/**
 * Viewer rankings opens with a list a worker fetched for it beforehand (audience-rank's
 * prefetch.js on 48.3.3, #552), so that request never goes through the page's own. The worker
 * hands its list to one of these two, whole or in parts, and the page is given what they keep.
 */
internal val PREFETCH_SAVES = setOf("save", "saveSegmenting")

internal fun Method.isPrefetchSave() = definingClass == PREFETCH_WORKER && name in PREFETCH_SAVES

/** Where the worker's list has just become a map of its own, and the register it's in. */
internal fun prefetchedList(method: Method): LivePageAnswer {
    val code = method.implementation?.instructions?.toList().orEmpty()
    val copied = code.indices.singleOrNull {
        code[it].opcode == Opcode.INVOKE_INTERFACE && code[it].getReference<MethodReference>()?.name == "toHashMap"
    } ?: throw PatchException("$NAME: ${method.name} copies no list")
    val result = code.getOrNull(copied + 1)?.takeIf { it.opcode == Opcode.MOVE_RESULT_OBJECT }
        ?: throw PatchException("$NAME: ${method.name} drops its list")
    if (method.isBranchTarget(copied + 2)) throw PatchException("$NAME: ${method.name} has a way past its list")
    return LivePageAnswer(copied + 2, (result as OneRegisterInstruction).registerA)
}

internal fun MutableMethod.hookPrefetchedList(list: LivePageAnswer) {
    requireLowRegisters(NAME)
    addInstructions(list.index, "invoke-static {v${list.register}}, $LIVE_PAGE_SCORES->prefetched(Ljava/util/Map;)V")
}

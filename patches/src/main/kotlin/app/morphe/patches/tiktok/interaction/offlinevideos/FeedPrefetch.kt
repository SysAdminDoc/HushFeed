/*
 * Copyright 2026 Hushfeed contributors
 * https://github.com/SysAdminDoc/hushfeed
 */
package app.morphe.patches.tiktok.interaction.offlinevideos

import app.morphe.patcher.Fingerprint
import app.morphe.patcher.extensions.InstructionExtensions.getInstruction
import app.morphe.patcher.fieldAccess
import app.morphe.patcher.patch.PatchException
import app.morphe.patcher.string
import app.morphe.patcher.util.proxy.mutableTypes.MutableMethod
import app.morphe.patcher.util.smali.ExternalLabel
import app.morphe.patches.tiktok.misc.optimizer.isBranchTarget
import app.morphe.util.addInstructions
import app.morphe.util.addInstructionsWithLabels
import app.morphe.util.getReference
import com.android.tools.smali.dexlib2.Opcode
import com.android.tools.smali.dexlib2.iface.instruction.FiveRegisterInstruction
import com.android.tools.smali.dexlib2.iface.instruction.Instruction
import com.android.tools.smali.dexlib2.iface.instruction.OneRegisterInstruction
import com.android.tools.smali.dexlib2.iface.instruction.TwoRegisterInstruction
import com.android.tools.smali.dexlib2.iface.reference.FieldReference
import com.android.tools.smali.dexlib2.iface.reference.MethodReference
import com.android.tools.smali.dexlib2.iface.reference.StringReference
import com.android.tools.smali.dexlib2.iface.reference.TypeReference

private const val PREFETCH = "Lapp/morphe/extension/tiktok/offline/FeedPrefetch;"
private const val TASK = "Lcom/ss/android/ugc/aweme/video/preload/model/PreloadTask;"

internal object FeedStrategyFingerprint : Fingerprint(
    definingClass = "Lcom/bytedance/vcloud/strategy/StrategyCenter;",
    name = "setAlgorithmJson",
    parameters = listOf("I", "Ljava/lang/String;"),
    returnType = "V",
)

internal object FeedPlayerTasksFingerprint : Fingerprint(
    returnType = "V",
    parameters = listOf("Z", "Ljava/lang/String;", "J", "J", "L", "I", "Z"),
    filters = listOf(string("player_preload_subtitles_delay")),
)

internal object FeedRequestFingerprint : Fingerprint(
    name = "<init>",
    custom = { _, owner -> owner.superclass == "Lcom/squareup/wire/Message;" },
    filters = listOf(
        fieldAccess(name = "count"),
        fieldAccess(name = "need_relieve_aweme"),
        fieldAccess(name = "client_cache_request_count"),
    ),
)

private const val FOR_YOU = "Lcom/ss/android/ugc/aweme/feed/panel/RecommendFeedFragmentPanel;"

internal object ForYouRefreshFingerprint : Fingerprint(
    definingClass = FOR_YOU,
    parameters = listOf("Ljava/util/List;", "Z"),
    returnType = "V",
    filters = listOf(string("[onRefreshResultStart] hasMore=")),
)

internal object ForYouAppendFingerprint : Fingerprint(
    definingClass = FOR_YOU,
    parameters = listOf("Ljava/util/List;", "Z"),
    returnType = "V",
    filters = listOf(string("[onLoadMoreResult] small result, size=")),
)

private fun Instruction.readsTask(name: String) = opcode == Opcode.IGET &&
    getReference<FieldReference>()?.let { it.definingClass == TASK && it.name == name && it.type == "I" } == true

/**
 * The default player passes a JSON strategy to native code. The older player reads a progress
 * threshold and then allocates an Aweme array with either the task count or a network override.
 * Adjust the final count at their join, without touching the shared task or the reverse loop.
 * Both players need enough items in For You's response to fill the window.
 */
internal fun prepareFeedPrefetch(
    strategy: MutableMethod,
    player: MutableMethod,
    request: MutableMethod,
    checkMore: MutableMethod,
    refresh: MutableMethod,
    append: MutableMethod,
): () -> Unit {
    fun missing(what: String): Nothing = throw PatchException("Feed prefetch: could not locate $what.")
    val config = strategy.implementation ?: missing("the native strategy setter")
    if (config.instructions.none { it.getReference<MethodReference>()?.name == "_setAlgorithmJson" }) {
        missing("the native strategy call")
    }
    val json = config.registerCount - 1
    val body = request.implementation?.instructions ?: missing("the feed request")
    val store = body.indices.singleOrNull { i ->
        body[i].opcode == Opcode.IPUT_OBJECT && body[i].getReference<FieldReference>()?.let {
            it.definingClass == request.definingClass && it.name == "count" && it.type == "Ljava/lang/Integer;"
        } == true
    } ?: missing("the feed request count")
    val countField = (body[store] as TwoRegisterInstruction).registerA

    val task = player.implementation ?: missing("the legacy player")
    val forward = task.registerCount - 1
    val code = task.instructions
    val array = code.indices.singleOrNull { i ->
        i > 0 && code[i].opcode == Opcode.NEW_ARRAY && code[i - 1].readsTask("offset") &&
            code[i].getReference<TypeReference>()?.type == "[Lcom/ss/android/ugc/aweme/feed/model/Aweme;"
    } ?: missing("the legacy player's preload array")
    val count = (code[array] as TwoRegisterInstruction).registerB
    val offset = code[array - 1] as TwoRegisterInstruction
    if (code.none {
            it.readsTask("count") && (it as TwoRegisterInstruction).registerA == count && it.registerB == offset.registerB
        }) missing("the task count used to size the preload array")
    val check = (1 until array).singleOrNull { i ->
        code[i - 1].readsTask("progress") && code[i].opcode == Opcode.INT_TO_LONG &&
            (code[i - 1] as TwoRegisterInstruction).registerA == (code[i] as TwoRegisterInstruction).registerB
    } ?: missing("the legacy player's progress threshold")
    val progress = (code[check] as TwoRegisterInstruction).registerB
    if (player.isBranchTarget(check) || player.isBranchTarget(array) || request.isBranchTarget(store)) {
        missing("an unbranched read of the feed settings")
    }

    // Follow the native cutoff's guarded dispatcher. Following can also patch this cutoff.
    val pager = checkMore.implementation?.instructions ?: missing("the feed pager")
    val marker = pager.indices.singleOrNull {
        pager[it].getReference<StringReference>()?.string == "default_prefetch"
    } ?: missing("the default pager request")
    val loader = pager.getOrNull(marker + 1)?.takeIf { it.opcode == Opcode.INVOKE_VIRTUAL }
        ?.getReference<MethodReference>()?.takeIf {
            it.definingClass == checkMore.definingClass && it.returnType == "V" &&
                it.parameterTypes.singleOrNull()?.toString() == "Ljava/lang/String;"
        }?.name ?: missing("the guarded pager dispatcher")
    val deliveries = listOf(refresh, append).associateWith { method ->
        val delivery = method.implementation ?: missing("a For You delivery")
        val ops = delivery.instructions
        val handoff = ops.indices.singleOrNull { i ->
            ops[i].opcode == Opcode.INVOKE_SUPER && ops[i].getReference<MethodReference>()?.let {
                it.definingClass == checkMore.definingClass && it.name == method.name
            } == true
        } ?: missing("the For You handoff to the pager")
        val args = ops[handoff] as FiveRegisterInstruction
        val panel = delivery.registerCount - 3
        if (args.registerCount != 3 || args.registerC != panel ||
            args.registerD != panel + 1 || args.registerE != panel + 2
        ) missing("the original For You delivery arguments")
        // v0 is dead on return or overwritten by the very next isViewValid call.
        val next = ops[handoff + 1]
        val result = ops.getOrNull(handoff + 2)
        val free = next.opcode == Opcode.RETURN_VOID ||
            (next.opcode == Opcode.INVOKE_VIRTUAL && next is FiveRegisterInstruction &&
                next.registerCount == 1 && next.registerC == panel &&
                next.getReference<MethodReference>()?.name == "isViewValid" &&
                result?.opcode == Opcode.MOVE_RESULT && (result as OneRegisterInstruction).registerA == 0)
        if (!free || delivery.registerCount !in 4..16) missing("a scratch register after the For You handoff")
        handoff + 1
    }

    fun forwardOnly(at: Int, arguments: String, call: String, result: Int) {
        player.addInstructionsWithLabels(
            at,
            """
                if-eqz v$forward, :original
                invoke-static {$arguments}, $PREFETCH->$call
                move-result v$result
            """,
            ExternalLabel("original", player.getInstruction(at)),
        )
    }
    return {
        deliveries.forEach { (method, at) ->
            val event = if (method === refresh) "refreshed" else "delivered"
            method.addInstructions(
                at,
                """
                    const-string v0, "$loader"
                    invoke-static {p0, p1, p2, v0}, $PREFETCH->$event(Ljava/lang/Object;Ljava/util/List;ZLjava/lang/String;)V
                """,
            )
        }
        strategy.addInstructions(
            0,
            """
                invoke-static/range {v${json - 1} .. v$json}, $PREFETCH->strategy(ILjava/lang/String;)Ljava/lang/String;
                move-result-object v$json
            """,
        )
        request.addInstructions(
            store,
            """
                invoke-static {v$countField}, $PREFETCH->request(Ljava/lang/Integer;)Ljava/lang/Integer;
                move-result-object v$countField
            """,
        )
        forwardOnly(array, "v$count, v${offset.registerA}", "count(II)I", count)
        forwardOnly(check, "v$progress", "progress(I)I", progress)
    }
}

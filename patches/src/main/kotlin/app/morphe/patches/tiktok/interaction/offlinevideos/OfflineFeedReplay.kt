/*
 * Copyright 2026 Hushfeed contributors
 * https://github.com/SysAdminDoc/hushfeed
 */
package app.morphe.patches.tiktok.interaction.offlinevideos

import app.morphe.patcher.Fingerprint
import app.morphe.patcher.StringComparisonType
import app.morphe.patcher.extensions.InstructionExtensions.getInstruction
import app.morphe.patcher.patch.PatchException
import app.morphe.patcher.string
import app.morphe.patcher.util.proxy.mutableTypes.MutableMethod
import app.morphe.patcher.util.smali.ExternalLabel
import app.morphe.patches.tiktok.misc.optimizer.isBranchTarget
import app.morphe.util.addInstructions
import app.morphe.util.addInstructionsWithLabels
import app.morphe.util.getReference
import com.android.tools.smali.dexlib2.Opcode
import com.android.tools.smali.dexlib2.iface.ClassDef
import com.android.tools.smali.dexlib2.iface.Method
import com.android.tools.smali.dexlib2.iface.instruction.FiveRegisterInstruction
import com.android.tools.smali.dexlib2.iface.instruction.Instruction
import com.android.tools.smali.dexlib2.iface.instruction.OneRegisterInstruction
import com.android.tools.smali.dexlib2.iface.instruction.RegisterRangeInstruction
import com.android.tools.smali.dexlib2.iface.reference.FieldReference
import com.android.tools.smali.dexlib2.iface.reference.MethodReference

/** Keep offline videos coming in For You (#627). */
internal const val OFFLINE_FEED_REPLAY = "Lapp/morphe/extension/tiktok/offline/OfflineFeedReplay;"

/** The parameters of For You's query for unwatched saved videos: how many, two times, the account. */
internal val OFFLINE_UNWATCHED_QUERY = listOf("I", "J", "J", "Ljava/lang/String;")

/**
 * The lazy value both of For You's offline fallbacks compare the unwatched count with before they
 * hand over a single saved video: the server's `offline_cache_self_keep_count`, boxed.
 */
internal object OfflineSelfKeepCountFingerprint : Fingerprint(
    returnType = "Ljava/lang/Object;",
    filters = listOf(string("offline_cache_self_keep_count")),
    // 48.3.3 shared the invoke dispatcher, and its static branches each take that lambda. 48.4.2's
    // count has a lazy class of its own again.
    custom = { method, owner ->
        (method.name == "invoke" && method.parameterTypes.isEmpty()) ||
            (method.name.startsWith("invoke\$") && method.parameterTypes.singleOrNull()?.toString() == owner.type)
    },
)

/** Room's shared statement that marks every saved video unwatched again, by its query. */
internal object ResetWatchedOfflineStatementFingerprint : Fingerprint(
    name = "createQuery",
    returnType = "Ljava/lang/String;",
    parameters = listOf(),
    filters = listOf(string("SET score = 0 , has_watched = 0", StringComparisonType.CONTAINS)),
)

/** Where the two hooks go, read before either is written. */
internal class OfflineFeedReplaySites(
    /** The held-back count's lazy value, and the `Integer.valueOf` that boxes the count. */
    val keep: Method,
    val keepIndex: Int,
    val keepRegister: Int,
    /** For You's offline cache, and the instruction right after its query's answer is moved. */
    val feed: Method,
    val feedIndex: Int,
    /** The register the query's answer is moved to. */
    val list: Int,
    /** The query's interface and name, and the registers it was asked with. */
    val query: MethodReference,
    val queryRegisters: List<Int>,
    val queryRange: Boolean,
    /** The DAO's method that runs the reset statement. */
    val reset: String,
)

/**
 * Finds the two places: the box in [keep], and in [feed] the query for unwatched saved videos,
 * asked of an interface [dao] implements, whose own no-argument method holding [statement] is
 * the reset. [interfaceOf] reads a class for the check that the interface declares the reset too.
 */
internal fun offlineFeedReplaySites(
    keep: Method,
    feed: Method,
    statement: String,
    dao: ClassDef,
    interfaceOf: (String) -> ClassDef?,
    patch: String,
): OfflineFeedReplaySites {
    val keepInstructions = keep.implementation?.instructions?.toList().orEmpty()
    val boxes = keepInstructions.indices.filter { index ->
        keepInstructions[index].opcode == Opcode.INVOKE_STATIC &&
            keepInstructions[index].getReference<MethodReference>()?.let {
                it.definingClass == "Ljava/lang/Integer;" && it.name == "valueOf" &&
                    it.parameterTypes.map(CharSequence::toString) == listOf("I")
            } == true
    }
    val box = boxes.singleOrNull()
        ?: throw PatchException("$patch: expected one boxed count in ${keep.definingClass}->${keep.name}, found ${boxes.size}.")
    if (keep.isBranchTarget(box)) {
        throw PatchException("$patch: something branches onto the box of the held-back offline count.")
    }
    val keepRegister = (keepInstructions[box] as FiveRegisterInstruction).registerC

    val instructions = feed.implementation?.instructions?.toList().orEmpty()
    val queries = instructions.indices.filter { index -> isUnwatchedQuery(instructions, index) }
    val at = queries.singleOrNull()
        ?: throw PatchException("$patch: expected one query for unwatched saved videos in ${feed.definingClass}->${feed.name}, found ${queries.size}.")
    val call = instructions[at]
    val query = call.getReference<MethodReference>()!!
    if (query.definingClass !in dao.interfaces) {
        throw PatchException("$patch: For You asks ${query.definingClass} for saved videos, which ${dao.type} doesn't implement.")
    }
    val registers = when (call) {
        is RegisterRangeInstruction -> (call.startRegister until call.startRegister + call.registerCount).toList()
        is FiveRegisterInstruction ->
            listOf(call.registerC, call.registerD, call.registerE, call.registerF, call.registerG).take(call.registerCount)
        else -> throw PatchException("$patch: For You's offline query is a ${call.opcode}.")
    }
    val list = (instructions[at + 1] as OneRegisterInstruction).registerA
    if (list in registers) {
        throw PatchException("$patch: For You's offline query writes its answer over what it was asked with.")
    }
    val index = at + 2
    if (index >= instructions.size || feed.isBranchTarget(index)) {
        throw PatchException("$patch: something branches in right after For You's offline query.")
    }

    val resets = dao.methods.filter { method ->
        method.parameterTypes.isEmpty() && method.returnType == "V" &&
            method.implementation?.instructions?.any {
                it.opcode == Opcode.IGET_OBJECT && it.getReference<FieldReference>()?.type == statement
            } == true
    }
    val reset = resets.singleOrNull()
        ?: throw PatchException("$patch: expected one method of ${dao.type} to run $statement, found ${resets.size}.")
    val declared = interfaceOf(query.definingClass)?.methods?.any {
        it.name == reset.name && it.parameterTypes.isEmpty() && it.returnType == "V"
    } == true
    if (!declared) throw PatchException("$patch: ${query.definingClass} doesn't declare ${reset.name}()V.")

    return OfflineFeedReplaySites(
        keep, box, keepRegister,
        feed, index, list, query, registers, call is RegisterRangeInstruction, reset.name,
    )
}

/** An interface call `(int, long, long, String) -> List` whose answer is moved straight after it. */
private fun isUnwatchedQuery(instructions: List<Instruction>, index: Int): Boolean {
    val call = instructions[index]
    if (call.opcode != Opcode.INVOKE_INTERFACE && call.opcode != Opcode.INVOKE_INTERFACE_RANGE) return false
    val reference = call.getReference<MethodReference>() ?: return false
    return reference.returnType == "Ljava/util/List;" &&
        reference.parameterTypes.map(CharSequence::toString) == OFFLINE_UNWATCHED_QUERY &&
        instructions.getOrNull(index + 1)?.opcode == Opcode.MOVE_RESULT_OBJECT
}

/** The held-back count goes through the extension before it's boxed. */
internal fun MutableMethod.keepNoOfflineVideosBack(sites: OfflineFeedReplaySites) {
    val count = sites.keepRegister
    addInstructions(
        sites.keepIndex,
        """
            invoke-static/range {v$count .. v$count}, $OFFLINE_FEED_REPLAY->selfKeepCount(I)I
            move-result v$count
        """,
    )
}

/**
 * The query's answer goes through the extension, and a null back means none were left unwatched
 * with the switch on: the DAO marks every saved video unwatched and the same query runs again.
 */
internal fun MutableMethod.startOfflineFeedOver(sites: OfflineFeedReplaySites) {
    val list = sites.list
    val dao = sites.queryRegisters.first()
    val arguments = if (sites.queryRange) {
        "invoke-interface/range {v${sites.queryRegisters.first()} .. v${sites.queryRegisters.last()}}"
    } else {
        "invoke-interface {${sites.queryRegisters.joinToString { "v$it" }}}"
    }
    val query = sites.query
    addInstructionsWithLabels(
        sites.feedIndex,
        """
            invoke-static/range {v$list .. v$list}, $OFFLINE_FEED_REPLAY->unwatchedOrStartOver(Ljava/util/List;)Ljava/util/List;
            move-result-object v$list
            if-nez v$list, :kept
            invoke-interface/range {v$dao .. v$dao}, ${query.definingClass}->${sites.reset}()V
            $arguments, ${query.definingClass}->${query.name}(${OFFLINE_UNWATCHED_QUERY.joinToString("")})Ljava/util/List;
            move-result-object v$list
        """,
        ExternalLabel("kept", getInstruction(sites.feedIndex)),
    )
}

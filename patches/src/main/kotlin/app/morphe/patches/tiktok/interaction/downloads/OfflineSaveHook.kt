/*
 * Copyright 2026 Hushfeed contributors
 * https://github.com/SysAdminDoc/hushfeed
 */
package app.morphe.patches.tiktok.interaction.downloads

import app.morphe.patcher.Fingerprint
import app.morphe.patcher.extensions.InstructionExtensions.getInstruction
import app.morphe.patcher.patch.PatchException
import app.morphe.patcher.util.proxy.mutableTypes.MutableMethod
import app.morphe.util.addInstructions
import app.morphe.util.getReference
import com.android.tools.smali.dexlib2.AccessFlags
import com.android.tools.smali.dexlib2.Opcode
import com.android.tools.smali.dexlib2.iface.Method
import com.android.tools.smali.dexlib2.iface.instruction.FiveRegisterInstruction
import com.android.tools.smali.dexlib2.iface.instruction.Instruction
import com.android.tools.smali.dexlib2.iface.instruction.OffsetInstruction
import com.android.tools.smali.dexlib2.iface.instruction.OneRegisterInstruction
import com.android.tools.smali.dexlib2.iface.reference.FieldReference
import com.android.tools.smali.dexlib2.iface.reference.MethodReference

internal const val OFFLINE_SAVE_PLAYER_CACHE = "Lapp/morphe/extension/tiktok/download/PlayerCache;"
private const val OFFLINE_SAVE_SHARE_PACKAGE = "Lcom/ss/android/ugc/aweme/share/base/model/BaseSharePackage;"
private const val OFFLINE_SAVE_AWEME = "Lcom/ss/android/ugc/aweme/feed/model/Aweme;"

/**
 * Where TikTok's share and long press menus run an action (#647): one static method, given the
 * context, the share package and the action. It asks the action whether it needs a connection
 * and, with none, says "No internet connection" and logs NETWORK_ERROR instead of running it.
 * Download always answers yes, so with the phone offline a video the player already holds whole
 * was never saved. The only method of that shape that reads NETWORK_ERROR.
 */
internal object ShareActionRunFingerprint : Fingerprint(
    returnType = "V",
    parameters = listOf("Landroid/content/Context;", OFFLINE_SAVE_SHARE_PACKAGE, "L"),
    custom = { method, _ -> AccessFlags.STATIC.isSet(method.accessFlags) && method.readsNetworkError() },
)

internal fun Method.readsNetworkError(): Boolean = readsStatic("NETWORK_ERROR")

private fun Method.readsStatic(name: String): Boolean = implementation?.instructions?.any { it.isStaticRead(name) } == true

private fun Instruction.isStaticRead(name: String): Boolean =
    opcode == Opcode.SGET_OBJECT && getReference<FieldReference>()?.name == name

/**
 * The check each of TikTok's downloads of a video runs before it starts (#647), given the context,
 * the video and where the save came from. It says no, with a message, when the account can't
 * download, when the phone is offline ("No internet connection", logged as NETWORK) and when
 * storage is short (logged as SDCARD). The one static method of that shape that logs both.
 */
internal object DownloadCheckFingerprint : Fingerprint(
    returnType = "Z",
    parameters = listOf("Landroid/content/Context;", OFFLINE_SAVE_AWEME, "Ljava/lang/String;"),
    custom = { method, _ ->
        AccessFlags.STATIC.isSet(method.accessFlags) && method.readsStatic("NETWORK") && method.readsStatic("SDCARD")
    },
)

/**
 * The index of the move-result that takes the download check's question to the phone: the one
 * no-argument boolean call TikTok branches on right after, where the branch for no runs into the
 * NETWORK log before the method returns.
 */
internal fun Method.connectionAnswerIndex(): Int {
    val code = implementation?.instructions?.toList()
        ?: throw PatchException("Advanced downloads: the download check has no code.")
    var at = 0
    val offsets = code.map { instruction -> at.also { at += instruction.codeUnits } }
    val byOffset = offsets.withIndex().associate { (index, offset) -> offset to index }
    fun landing(index: Int): Int? = byOffset[offsets[index] + (code[index] as OffsetInstruction).codeOffset]
    fun reachesNetworkLog(start: Int?): Boolean {
        var index = start ?: return false
        repeat(code.size) {
            val instruction = code.getOrNull(index) ?: return false
            index = when {
                instruction.isStaticRead("NETWORK") -> return true
                instruction.opcode in GOTOS -> landing(index) ?: return false
                !instruction.opcode.canContinue() -> return false
                else -> index + 1
            }
        }
        return false
    }
    val calls = code.indices.filter { index ->
        val call = code[index]
        val result = code.getOrNull(index + 1)
        val branch = code.getOrNull(index + 2)
        call is FiveRegisterInstruction &&
            call.getReference<MethodReference>()?.let { it.returnType == "Z" && it.parameterTypes.isEmpty() } == true &&
            result?.opcode == Opcode.MOVE_RESULT && branch?.opcode == Opcode.IF_EQZ &&
            (branch as OneRegisterInstruction).registerA == (result as OneRegisterInstruction).registerA &&
            reachesNetworkLog(landing(index + 2))
    }
    val call = calls.singleOrNull()
        ?: throw PatchException("Advanced downloads: the download check asks ${calls.size} questions that lead to its network message, not one.")
    return call + 1
}

/**
 * After the phone answers whether it's online, the extension may answer yes for a video it can
 * save from the phone. The storage checks after it still run.
 */
internal fun MutableMethod.countAHeldVideoAsOnline() {
    val answer = connectionAnswerIndex()
    val register = getInstruction<OneRegisterInstruction>(answer).registerA
    addInstructions(
        answer + 1,
        """
            invoke-static { v$register, p1 }, $OFFLINE_SAVE_PLAYER_CACHE->connectedOrOnPhone(ILjava/lang/Object;)Z
            move-result v$register
        """,
    )
}

private val GOTOS = setOf(Opcode.GOTO, Opcode.GOTO_16, Opcode.GOTO_32)

/**
 * The index of the move-result that takes the action's answer: the one call on the action (the
 * last parameter) that takes nothing and answers a boolean.
 */
internal fun Method.networkAnswerIndex(): Int {
    val implementation = implementation ?: throw PatchException("Advanced downloads: the menu's run method has no code.")
    val action = implementation.registerCount - 1
    val code = implementation.instructions.toList()
    val calls = code.indices.filter { index ->
        val call = code[index]
        call.opcode == Opcode.INVOKE_INTERFACE && call is FiveRegisterInstruction &&
            call.registerCount == 1 && call.registerC == action &&
            call.getReference<MethodReference>()?.let { it.returnType == "Z" && it.parameterTypes.isEmpty() } == true
    }
    val call = calls.singleOrNull()
        ?: throw PatchException("Advanced downloads: the menu asks its action ${calls.size} yes or no questions, not one.")
    if (code.getOrNull(call + 1)?.opcode != Opcode.MOVE_RESULT) {
        throw PatchException("Advanced downloads: the menu doesn't keep its action's answer.")
    }
    return call + 1
}

/**
 * After the action answers, the extension may answer no for a Download it can make from the
 * phone. Nothing in the method branches onto the instruction after the answer, so every run
 * passes through the call.
 */
internal fun MutableMethod.askPlayerCacheBeforeTheNetwork() {
    val answer = networkAnswerIndex()
    val register = getInstruction<OneRegisterInstruction>(answer).registerA
    addInstructions(
        answer + 1,
        """
            invoke-static { v$register, p2 }, $OFFLINE_SAVE_PLAYER_CACHE->needsNetwork(ILjava/lang/Object;)Z
            move-result v$register
        """,
    )
}

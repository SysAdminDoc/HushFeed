/*
 * Copyright 2026 Hushfeed contributors
 * https://github.com/SysAdminDoc/hushfeed
 */
package app.morphe.patches.tiktok.profile

import app.morphe.patcher.Fingerprint
import app.morphe.patcher.util.proxy.mutableTypes.MutableMethod
import app.morphe.patches.tiktok.interaction.live.LIVE_USER
import app.morphe.util.addInstructions
import app.morphe.util.getReference
import com.android.tools.smali.dexlib2.Opcode
import com.android.tools.smali.dexlib2.iface.Method
import com.android.tools.smali.dexlib2.iface.instruction.FiveRegisterInstruction
import com.android.tools.smali.dexlib2.iface.instruction.TwoRegisterInstruction
import com.android.tools.smali.dexlib2.iface.reference.FieldReference
import com.android.tools.smali.dexlib2.iface.reference.MethodReference

/** The top of the card a tap on a name opens in LIVE, a class TikTok keeps by name. */
internal const val LIVE_CARD_HEADER = "Lcom/bytedance/android/livesdk/profile/cell/HeaderCell;"
private const val FOLLOW_INFO = "Lcom/bytedance/android/live/base/model/user/FollowInfo;"
private const val TEXT_VIEW = "Landroid/widget/TextView;"

/**
 * Where the card's header writes "12K Followers 32 Following" (#549): the setText its following
 * count ends up in, the line's view and text registers, and the header's field and register for
 * the account it reads the counts from.
 */
internal data class LiveCountsLine(val setText: Int, val view: Int, val text: Int, val header: Int, val user: FieldReference)

internal fun Method.liveCountsLine(): LiveCountsLine? {
    val code = implementation?.instructions?.toList() ?: return null
    val count = code.indices.singleOrNull { i ->
        code[i].getReference<MethodReference>()?.let {
            it.definingClass == FOLLOW_INFO && it.name == "getFollowingCount"
        } == true
    } ?: return null
    val read = (count - 1 downTo 0).firstOrNull {
        code[it].opcode == Opcode.IGET_OBJECT && code[it].getReference<FieldReference>()?.type == LIVE_USER
    } ?: return null
    val write = (count + 1 until code.size).firstOrNull { i ->
        code[i].getReference<MethodReference>()?.let { it.definingClass == TEXT_VIEW && it.name == "setText" } == true
    } ?: return null
    val call = code[write] as? FiveRegisterInstruction ?: return null
    return LiveCountsLine(
        write, call.registerC, call.registerD,
        (code[read] as TwoRegisterInstruction).registerB, code[read].getReference<FieldReference>()!!,
    )
}

internal object LiveCardHeaderBindFingerprint : Fingerprint(
    definingClass = LIVE_CARD_HEADER,
    returnType = "Z",
    parameters = listOf(LIVE_USER, "Ljava/lang/Object;"),
    custom = { method, _ -> method.liveCountsLine() != null },
)

/** Hands the line and its account to the extension. The text's register is done with once it's set. */
internal fun MutableMethod.hookLiveCardCounts() {
    val line = liveCountsLine()!!
    addInstructions(
        line.setText + 1,
        """
            iget-object v${line.text}, v${line.header}, ${line.user.definingClass}->${line.user.name}:${line.user.type}
            invoke-static { v${line.view}, v${line.text} }, $PRIVATE_LISTS->onLiveCounts(${TEXT_VIEW}Ljava/lang/Object;)V
        """,
    )
}

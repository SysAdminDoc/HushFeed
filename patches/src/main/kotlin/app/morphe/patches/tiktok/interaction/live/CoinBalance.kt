/*
 * Copyright 2026 Hushfeed contributors
 * https://github.com/SysAdminDoc/hushfeed
 */
package app.morphe.patches.tiktok.interaction.live

import app.morphe.patcher.Fingerprint
import app.morphe.patcher.methodCall
import app.morphe.patcher.patch.PatchException
import app.morphe.patcher.util.proxy.mutableTypes.MutableMethod
import app.morphe.util.addInstructionsAtControlFlowLabel
import app.morphe.util.getReference
import com.android.tools.smali.dexlib2.iface.Method
import com.android.tools.smali.dexlib2.iface.instruction.FiveRegisterInstruction
import com.android.tools.smali.dexlib2.iface.reference.MethodReference

internal const val COIN_BALANCE_EXTENSION = "Lapp/morphe/extension/tiktok/live/CoinBalance;"
private const val USER_SERVICE = "Lcom/bytedance/android/livesdk/userservice/UserService;"

/**
 * The gift panel's writes of your coin count, "0" signed out and "12.3K" past ten thousand. 48.4.2 has two,
 * X.13aI.LJIIJ for the upright panel and LiveNewGiftBottomWidget.Z0 for the sideways one.
 */
internal object CoinCountFingerprint : Fingerprint(
    returnType = "V",
    strings = listOf("%.1f", "0"),
    filters = listOf(
        methodCall(definingClass = USER_SERVICE, name = "user"),
        methodCall(definingClass = "Landroid/widget/TextView;", name = "setText"),
    ),
)

/** The one write of the count, and the one screen reader text for it when there is one. */
internal class CoinCountWrites(val text: Int, val reader: Int?)

internal fun coinCountWrites(method: Method): CoinCountWrites {
    val code = method.implementation!!.instructions.toList()
    fun calls(name: String) = code.indices.filter { index ->
        code[index].getReference<MethodReference>()?.let {
            it.name == name && it.parameterTypes.map { type -> type.toString() } == listOf("Ljava/lang/CharSequence;")
        } == true
    }
    val texts = calls("setText")
    val readers = calls("setContentDescription")
    if (texts.size != 1 || readers.size > 1) {
        throw PatchException(
            "LIVE controls: ${method.definingClass}->${method.name} writes your coins ${texts.size} times " +
                "and describes them ${readers.size} times, expected one and at most one.",
        )
    }
    return CoinCountWrites(texts.single(), readers.singleOrNull())
}

/** Hide your coin balance (#868): the count goes through the extension on its way to the panel. */
internal fun MutableMethod.hideCoinCount() {
    val writes = coinCountWrites(this)
    fun swap(index: Int, name: String, type: String) {
        val text = (implementation!!.instructions.elementAt(index) as FiveRegisterInstruction).registerD
        addInstructionsAtControlFlowLabel(
            index,
            """
                invoke-static { v$text }, $COIN_BALANCE_EXTENSION->$name($type)$type
                move-result-object v$text
            """,
        )
    }
    // From the end, so the first index still points at its own write.
    writes.reader?.let { swap(it, "read", "Ljava/lang/CharSequence;") }
    swap(writes.text, "shown", "Ljava/lang/String;")
}

internal fun hookCoinBalance() {
    val panels = CoinCountFingerprint.matchAllOrNull().orEmpty()
    if (panels.isEmpty()) throw PatchException("LIVE controls: the gift panel's coin count wasn't found.")
    panels.forEach { it.method.hideCoinCount() }
}

/*
 * Copyright 2026 Hushfeed contributors
 * https://github.com/SysAdminDoc/hushfeed
 */
package app.morphe.patches.tiktok.interaction.live

import app.morphe.patcher.util.proxy.mutableTypes.MutableMethod
import app.morphe.patcher.util.smali.ExternalLabel
import app.morphe.patches.tiktok.misc.optimizer.isBranchTarget
import app.morphe.patches.tiktok.shared.requireLocals
import app.morphe.patches.tiktok.shared.requireLowRegisters
import app.morphe.util.addInstructions
import app.morphe.util.addInstructionsWithLabels
import app.morphe.util.getReference
import app.morphe.util.namedRegisters
import com.android.tools.smali.dexlib2.AccessFlags
import com.android.tools.smali.dexlib2.Opcode
import com.android.tools.smali.dexlib2.iface.ClassDef
import com.android.tools.smali.dexlib2.iface.Method
import com.android.tools.smali.dexlib2.iface.reference.FieldReference
import com.android.tools.smali.dexlib2.iface.reference.MethodReference
import com.android.tools.smali.dexlib2.iface.reference.TypeReference

private const val AUDIENCE = "Lcom/bytedance/android/livesdk/chatroom/ui/AbsAudienceInteractionFragment;"
private const val PORTRAIT = "Lcom/bytedance/android/livesdk/chatroom/ui/PortraitAudienceInteractionFragment;"
private const val WATCH = "Lcom/bytedance/android/livesdk/livesetting/watchlive/"
private const val ZOOM = "${WATCH}LivePinchZoomConfigSetting;"
private const val CONFIG = "${WATCH}LivePortraitPinchZoomConfigSetting\$PinchConfig;"
private const val CHAT = "Lapp/morphe/extension/tiktok/live/LiveChat;"

/** #749. Only the two viewer gates change. Keep the room checks and TikTok's own scale limits. */
internal fun installLivePinch(lookup: (String) -> ClassDef, edit: (Method) -> MutableMethod) {
    val audience = lookup(AUDIENCE)
    val portrait = lookup(PORTRAIT)
    fun gate(owner: ClassDef, field: String, params: List<String>, result: String): MutableMethod {
        val method = owner.methods.single { candidate ->
            candidate.returnType == result && candidate.parameterTypes.map { it.toString() } == params &&
                candidate.implementation?.instructions?.any {
                    it.getReference<FieldReference>()?.let { ref ->
                        ref.definingClass == CONFIG && ref.name == field && ref.type == "Z"
                    } == true
                } == true
        }
        check(!AccessFlags.STATIC.isSet(method.accessFlags))
        return edit(method)
    }
    val setup = gate(audience, "enablePinch", emptyList(), "V")
    val touch = gate(portrait, "enableOnlyInClearScreen", listOf("Landroid/view/MotionEvent;"), "Z")
    val code = setup.implementation!!.instructions.toList()
    val shared = code.indices.single {
        val call = code[it].getReference<MethodReference>()
        call?.definingClass == ZOOM && call.name == "enablePinch" && call.parameterTypes.isEmpty() && call.returnType == "Z"
    } + 1
    check(code[shared].opcode == Opcode.MOVE_RESULT)
    val inner = code.indices.single { code[it].getReference<FieldReference>()?.name == "enablePinch" }
    check(inner > shared && code[inner].opcode == Opcode.IGET_BOOLEAN)
    // The listener factory called as the portrait detector is built has a portrait override.
    val factory = code.drop(inner).mapNotNull { it.getReference<MethodReference>() }
        .first { it.definingClass == AUDIENCE && it.parameterTypes.isEmpty() }
    val create = portrait.methods.single { it.name == factory.name && it.parameterTypes.isEmpty() &&
        it.returnType == factory.returnType }
    val listener = lookup(create.implementation!!.instructions.single { it.opcode == Opcode.NEW_INSTANCE }
        .getReference<TypeReference>()!!.type)
    val owner = listener.fields.single { it.type == PORTRAIT }
    val channel = audience.fields.single {
        it.type == "Lcom/bytedance/ies/sdk/datachannel/DataChannel;" && AccessFlags.PUBLIC.isSet(it.accessFlags)
    }
    val callbacks = listener.methods.filter { method ->
        method.returnType == "V" && method.implementation?.instructions?.any {
            val call = it.getReference<MethodReference>()
            call?.definingClass == "Landroid/view/ViewPropertyAnimator;" && call.name == "alpha"
        } == true
    }
    check(callbacks.size == 2)
    fun notifyChat(method: Method, call: String) {
        val callback = edit(method)
        callback.requireLocals("LIVE pinch", 1)
        callback.requireLowRegisters("LIVE pinch")
        callback.addInstructions(0, """
            iget-object v0, p0, $owner
            iget-object v0, v0, $channel
            $call
        """)
    }
    notifyChat(callbacks.single { it.parameterTypes.isEmpty() },
        "invoke-static {v0}, $CHAT->onPinchStart(Ljava/lang/Object;)V")
    notifyChat(callbacks.single { it.parameterTypes.firstOrNull()?.toString() == "F" },
        "invoke-static {v0}, $CHAT->onPinchEnd(Ljava/lang/Object;)V")

    // The outer call is shared with landscape. A stock yes always stands. For a stock no,
    // only the portrait fragment may opt in. The separate enablePinch(Z) landscape call stays intact.
    setup.requireLowRegisters("LIVE pinch")
    for (at in listOf(inner, shared)) {
        val reg = code[at].namedRegisters().first()
        check(code[at + 1].opcode == Opcode.IF_EQZ && code[at + 1].namedRegisters().single() == reg &&
            !setup.isBranchTarget(at + 1))
        val scope = if (at == shared) """
            instance-of v$reg, p0, $PORTRAIT
            if-eqz v$reg, :native_gate
        """ else ""
        setup.addInstructionsWithLabels(at + 1, """
            if-nez v$reg, :native_gate
            $scope
            invoke-static {}, $CHAT->pinchZoomEnabled()Z
            move-result v$reg
        """, ExternalLabel("native_gate", code[at + 1]))
    }
    val checks = touch.implementation!!.instructions.toList()
    val only = checks.indices.single { checks[it].getReference<FieldReference>()?.name == "enableOnlyInClearScreen" }
    val reg = checks[only].namedRegisters().first()
    check(checks[only].opcode == Opcode.IGET_BOOLEAN && checks[only + 1].opcode == Opcode.IF_EQZ &&
        checks[only + 1].namedRegisters().single() == reg && !touch.isBranchTarget(only + 1))
    touch.addInstructions(only + 1, """
        invoke-static/range {v$reg .. v$reg}, $CHAT->pinchOnlyInClearScreen(Z)Z
        move-result v$reg
    """)
}

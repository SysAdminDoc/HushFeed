/*
 * Copyright 2026 Hushfeed contributors
 * https://github.com/SysAdminDoc/hushfeed
 */
package app.morphe.patches.tiktok.interaction.live

import app.morphe.patcher.patch.classDefBy
import app.morphe.patcher.patch.classDefByStrings
import app.morphe.patcher.patch.mutableClassDefBy
import app.morphe.patcher.util.proxy.mutableTypes.MutableMethod
import app.morphe.patcher.util.smali.ExternalLabel
import app.morphe.patches.tiktok.shared.requireLowRegisters
import app.morphe.util.addInstructions
import app.morphe.util.addInstructionsAtControlFlowLabel
import app.morphe.util.addInstructionsWithLabels
import app.morphe.util.findMutableMethodOf
import app.morphe.util.getReference
import app.morphe.util.namedRegisters
import com.android.tools.smali.dexlib2.Opcode
import com.android.tools.smali.dexlib2.iface.ClassDef
import com.android.tools.smali.dexlib2.iface.Method
import com.android.tools.smali.dexlib2.iface.instruction.Instruction
import com.android.tools.smali.dexlib2.iface.instruction.OffsetInstruction
import com.android.tools.smali.dexlib2.iface.reference.FieldReference
import com.android.tools.smali.dexlib2.iface.reference.MethodReference
import com.android.tools.smali.dexlib2.iface.reference.StringReference
import com.android.tools.smali.dexlib2.iface.reference.TypeReference

internal const val CHAT_INTERVAL = "public_screen_first_interval"
private const val DATA_CHANNEL = "Lcom/bytedance/ies/sdk/datachannel/DataChannel;"
private const val CONTROLS = "Lapp/morphe/extension/tiktok/live/LiveControls;"

internal fun hookLiveChatTranslation() {
    val owner = classDefByStrings(CHAT_INTERVAL).distinctBy { it.type }.single { chatSetup(it) != null }
    installChatTranslation(owner, { classDefBy(it) }) { mutableClassDefBy(it.definingClass).findMutableMethodOf(it) }
}

/**
 * The public screen's setup: it loads [CHAT_INTERVAL] and builds the two chat translators. Up to
 * 48.3.3 it was also known by the LiveAutoTranslateNotify channel it reads, but 48.4.2's R8
 * renamed every livesdk dataChannel class, and androidx.lifecycle with them.
 */
internal fun chatSetup(owner: ClassDef) = owner.methods.singleOrNull { method ->
    method.returnType == "V" && method.parameterTypes.size == 1 &&
        method.implementation?.instructions?.any { it.getReference<StringReference>()?.string == CHAT_INTERVAL } == true &&
        translatorInits(method.implementation!!.instructions.toList()).size == 2
}

/**
 * The translators' constructors, `(owner, J, J, String, Z, Looper)`. The owner is androidx's
 * LifecycleOwner up to 48.3.3 and R8's `LX/00HB;` for it on 48.4.2, so any object type passes.
 */
internal fun translatorInits(code: List<Instruction>) = code.indices.filter { i ->
    val method = code[i].getReference<MethodReference>()
    val types = method?.parameterTypes?.map { it.toString() }
    method?.name == "<init>" && types != null && types.size == 6 && types[0].startsWith("L") &&
        types.drop(1) == listOf("J", "J", "Ljava/lang/String;", "Z", "Landroid/os/Looper;")
}

/**
 * The public screen builds two translators together (incoming and backlog). When neither
 * the audience rollout nor the room enables them, take the same construction path but
 * jump over the code that initializes TikTok's saved preference. Keep its actual gate
 * intact so Pause can use the original decision even in an already open room.
 */
internal fun installChatTranslation(owner: ClassDef, lookup: (String) -> ClassDef, edit: (Method) -> MutableMethod) {
    val setup = edit(checkNotNull(chatSetup(owner)))
    val code = setup.implementation!!.instructions.toList()
    val inits = translatorInits(code)
    check(inits.size == 2)
    val translator = lookup(inits.map { code[it].getReference<MethodReference>()!!.definingClass }.distinct().single())
    val stores = inits.map { code[it + 1].getReference<FieldReference>()!! }
    check(stores.all { it.definingClass == owner.type && it.type == translator.type })
    val create = code.indices.first { code[it].opcode == Opcode.NEW_INSTANCE &&
        code[it].getReference<TypeReference>()?.type == translator.type }
    val offsets = code.runningFold(0) { address, op -> address + op.codeUnits }
    val branch = (1 until create).single { i ->
        code[i - 1].opcode == Opcode.IGET_BOOLEAN && code[i].opcode == Opcode.IF_EQZ &&
            offsets[i] + (code[i] as OffsetInstruction).codeOffset == offsets[inits.last() + 2]
    }
    val offered = code[branch - 1].getReference<FieldReference>()!!
    val (answer, receiver) = code[branch - 1].namedRegisters()
    check(offered.definingClass == owner.type && code[branch].namedRegisters().single() == answer)
    // Whether the viewer hosts the room: the setup's first Boolean read from the room's data
    // channel (UserIsAnchorChannel, real-named up to 48.3.3 and renamed by 48.4.2's R8).
    val anchor = code.indices.firstOrNull { i ->
        i >= 3 && code[i].opcode == Opcode.CHECK_CAST &&
            code[i].getReference<TypeReference>()?.type == "Ljava/lang/Boolean;" &&
            code[i - 3].opcode == Opcode.CONST_CLASS && code[i - 2].getReference<MethodReference>()?.let {
                it.definingClass == DATA_CHANNEL && it.parameterTypes.map(CharSequence::toString) == listOf("Ljava/lang/Class;")
            } == true
    } ?: -1
    check(anchor in 0 until branch)
    val role = (anchor until branch).first { code[it].getReference<MethodReference>()?.name == "booleanValue" } + 1
    val host = code[role].namedRegisters().single()
    check(code[role].opcode == Opcode.MOVE_RESULT && (role + 1 until branch).none {
        code[it].opcode.setsRegister() && code[it].namedRegisters().first() == host
    })
    val prefs = (branch until create).single { code[it].getReference<MethodReference>()?.name == "getSecUid" } + 2
    check(code[prefs].opcode == Opcode.IGET_BOOLEAN && code[prefs].namedRegisters() == listOf(answer, receiver))
    setup.addInstructionsAtControlFlowLabel(prefs, """
        iget-boolean v$answer, v$receiver, $offered
        if-eqz v$answer, :build_translators
    """, ExternalLabel("build_translators", code[create]))
    setup.addInstructionsWithLabels(branch, """
        if-nez v$answer, :native_gate
        if-nez v$host, :native_gate
        invoke-static {}, $CONTROLS->autoTranslateChat()Z
        move-result v$answer
    """, ExternalLabel("native_gate", code[branch]))

    // The first branch skips the viewer's preference when hosting. An already open room
    // may not have a translator yet, in which case the original check must stand.
    val active = edit(owner.methods.single { method ->
        method.returnType == "Z" && method.parameterTypes.isEmpty() &&
            method.implementation?.instructions?.any { it.getReference<FieldReference>() == offered } == true
    })
    active.requireLowRegisters("LIVE chat translation")
    val gate = active.implementation!!.instructions.toList()
    val viewer = gate.indexOfFirst { it.opcode == Opcode.IF_NEZ } + 1
    check(viewer == 3 && gate[1].opcode == Opcode.IGET_BOOLEAN && gate[viewer].opcode == Opcode.SGET_OBJECT)
    val scratch = gate[viewer].namedRegisters().single()
    check(scratch < active.implementation!!.registerCount - 1)
    active.addInstructionsWithLabels(viewer, """
        invoke-static {}, $CONTROLS->autoTranslateChat()Z
        move-result v$scratch
        if-eqz v$scratch, :native_chat
        iget-object v$scratch, p0, ${stores.first()}
        if-eqz v$scratch, :native_chat
        iget-object v$scratch, p0, ${stores.last()}
        if-eqz v$scratch, :native_chat
        const/4 v$scratch, 0x1
        return v$scratch
    """, ExternalLabel("native_chat", gate[viewer]))

    // Only the chat subclass. Its sibling also uses the base preference. Leave the
    // language check and the separate manual request flag in the native queue intact.
    val language = translator.methods.single { method ->
        method.implementation?.instructions?.any {
            it.getReference<FieldReference>()?.let { ref -> ref.name == "contentLanguage" &&
                ref.definingClass == "Lcom/bytedance/android/livesdk/model/message/ChatMessage;" } == true
        } == true
    }
    val hosting = language.implementation!!.instructions.mapNotNull { it.getReference<FieldReference>() }
        .single { it.definingClass == translator.superclass && it.type == "Z" }
    val read = edit(translator.methods.single { method ->
        method.implementation?.instructions?.any { it.getReference<MethodReference>() == language } == true
    })
    read.requireLowRegisters("LIVE chat translation")
    val body = read.implementation!!.instructions.toList()
    val call = body.indices.single { body[it].opcode == Opcode.INVOKE_SUPER &&
        body[it].getReference<MethodReference>()?.returnType == "Z" }
    val result = body[call + 1].namedRegisters().single()
    val item = read.implementation!!.registerCount - 1
    check(body[call + 1].opcode == Opcode.MOVE_RESULT && body[call].namedRegisters() == listOf(item - 1, item) &&
        body.drop(call + 2).none { item in it.namedRegisters() })
    read.addInstructions(call + 2, """
        iget-boolean p1, p0, $hosting
        invoke-static {p1, v$result}, $CONTROLS->translateChat(ZZ)Z
        move-result v$result
    """)
}

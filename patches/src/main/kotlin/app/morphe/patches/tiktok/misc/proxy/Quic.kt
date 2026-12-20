/*
 * Copyright 2026 Hushfeed contributors
 * https://github.com/SysAdminDoc/hushfeed
 */
package app.morphe.patches.tiktok.misc.proxy

import app.morphe.patcher.Fingerprint
import app.morphe.patcher.patch.PatchException
import app.morphe.patcher.util.proxy.mutableTypes.MutableMethod
import app.morphe.patcher.util.smali.ExternalLabel
import app.morphe.util.addInstructions
import app.morphe.util.addInstructionsWithLabels
import app.morphe.util.getReference
import com.android.tools.smali.dexlib2.Opcode
import com.android.tools.smali.dexlib2.iface.instruction.FiveRegisterInstruction
import com.android.tools.smali.dexlib2.iface.instruction.Instruction
import com.android.tools.smali.dexlib2.iface.instruction.NarrowLiteralInstruction
import com.android.tools.smali.dexlib2.iface.instruction.OneRegisterInstruction
import com.android.tools.smali.dexlib2.iface.reference.FieldReference
import com.android.tools.smali.dexlib2.iface.reference.MethodReference
import com.android.tools.smali.dexlib2.iface.reference.StringReference

internal object VideoLoaderFingerprint : Fingerprint(
    definingClass = "Lcom/ss/mediakit/medialoader/AVMDLDataLoader;",
    name = "setConfigureInternal",
    parameters = listOf("Lcom/ss/mediakit/medialoader/AVMDLDataLoaderConfigure;"),
    returnType = "V",
    strings = listOf("ttquiche"),
)

internal object LiveProtocolFingerprint : Fingerprint(
    parameters = listOf("Ljava/lang/String;", "Ljava/lang/String;"),
    strings = listOf("ProtocolSelector: selectProtocol url=", "h2q", "tls", ", QUIC load failed"),
)

internal object LivePreloadFingerprint : Fingerprint(
    definingClass = "Lcom/ss/videoarch/live/ttquic/PreloadManager;",
    name = "parseSdkParams",
    returnType = "I",
    strings = listOf("SuggestProtocol", "h2q", "tls"),
)

internal object WebSocketTransportFingerprint : Fingerprint(
    definingClass = "Lorg/chromium/wschannel/MySelfChannelImpl;",
    name = "openConnection",
    returnType = "V",
    strings = listOf("transport_mode"),
)

private fun missing(site: String): Nothing =
    throw PatchException("Network proxy: expected one unambiguous QUIC choice at $site.")

private fun List<Instruction>.stringIndex(value: String) =
    indices.singleOrNull { this[it].getReference<StringReference>()?.string == value } ?: missing(value)

/**
 * Cronet seeds the builder from its caller, then may turn QUIC on again. Both the direct and
 * reflective provider paths lead to that second call. Identify the setter there, between the
 * QUIC and HTTP/2 checks, then verify both arguments are fresh copies before rewriting either.
 */
private fun cronetChoices(code: List<Instruction>): List<Int> {
    val start = code.stringIndex("isEnableQuic")
    val end = code.stringIndex("isEnableHttp2")
    val setter = (start until end).mapNotNull { i ->
        code[i].getReference<MethodReference>()?.takeIf {
            code[i].opcode == Opcode.INVOKE_VIRTUAL && it.returnType == it.definingClass &&
                it.parameterTypes.map(CharSequence::toString) == listOf("Z")
        }
    }.singleOrNull() ?: missing("Cronet's provider")
    val calls = code.indices.filter { code[it].getReference<MethodReference>() == setter }
    if (calls.size != 2 || calls.first() !in 1 until start || code[calls.first() - 1].opcode != Opcode.MOVE_FROM16 ||
        (code[calls.last() - 1] as? NarrowLiteralInstruction)?.narrowLiteral != 1
    ) missing("Cronet's builder")
    for (i in calls) {
        val call = code[i] as? FiveRegisterInstruction ?: missing("Cronet's setter")
        if (call.registerD != (code[i - 1] as? OneRegisterInstruction)?.registerA ||
            call.registerC == call.registerD
        ) missing("Cronet's flag")
    }
    return calls
}

private fun MutableMethod.filterQuic(at: Int, hook: String, result: String = "move-result") {
    val register = (implementation!!.instructions[at - 1] as OneRegisterInstruction).registerA
    addInstructions(at, """
        invoke-static/range { v$register .. v$register }, $NETWORK_PROXY->$hook
        $result v$register
    """)
}

/** Resolve all five paths before writing. Media and LIVE don't depend on the proxy selector. */
internal fun hookQuic(
    engine: MutableMethod,
    loader: MutableMethod,
    selector: MutableMethod,
    preload: MutableMethod,
    channel: MutableMethod,
) {
    val cronet = cronetChoices(engine.implementation!!.instructions)
    val video = loader.implementation!!.instructions
    val flag = video.indices.singleOrNull {
        video[it].opcode == Opcode.IGET && video[it].getReference<FieldReference>()?.toString() ==
            "Lcom/ss/mediakit/medialoader/AVMDLDataLoaderConfigure;->mEnableTTQuicHeLoader:I"
    } ?: missing("the media loader")
    val write = video.getOrNull(flag + 1)
    if (write?.getReference<MethodReference>()?.toString() != "${loader.definingClass}->_setIntValue(JII)V" ||
        (write as? FiveRegisterInstruction)?.registerF != (video[flag] as OneRegisterInstruction).registerA
    ) missing("the media loader's native option")

    // The URL can replace the old transport before LIVE asks for a fresh suggestion.
    // A null or unknown suggestion keeps the fallback, so check both inputs.
    val live = selector.implementation!!.instructions
    val fallback = live.stringIndex("https") - 2
    val suggestion = live.indices.singleOrNull { i ->
        live[i].opcode == Opcode.MOVE_RESULT_OBJECT &&
            live.getOrNull(i + 1)?.getReference<StringReference>()?.string == "tcp" &&
            live.getOrNull(i - 1)?.getReference<MethodReference>()?.returnType == "Ljava/lang/String;"
    } ?: missing("the LIVE protocol suggestion")
    if (live.getOrNull(fallback)?.opcode != Opcode.IGET_OBJECT ||
        live[fallback].getReference<FieldReference>()?.type != "Ljava/lang/String;" ||
        live[fallback + 1].opcode != Opcode.IF_EQZ || suggestion <= fallback
    ) missing("the LIVE protocol selector")

    val pre = preload.implementation!!.instructions
    val protocol = pre.indices.singleOrNull {
        pre[it].opcode == Opcode.IPUT_OBJECT && pre[it].getReference<FieldReference>()?.toString() ==
            "Lcom/ss/videoarch/live/ttquic/TTRequestParam;->protocol:Ljava/lang/String;"
    } ?: missing("LIVE preload")
    if (pre.getOrNull(protocol - 1)?.opcode != Opcode.MOVE_RESULT_OBJECT ||
        (pre[protocol - 1] as OneRegisterInstruction).registerA != (pre[protocol] as OneRegisterInstruction).registerA
    ) missing("the LIVE preload protocol")

    val ws = channel.implementation!!.instructions
    fun transport(name: String) = ws.indices.singleOrNull { i ->
        val field = ws[i].getReference<FieldReference>()
        ws[i].opcode == Opcode.SGET_OBJECT && field?.name == name && field.type == field.definingClass
    } ?: missing("websocket $name")
    val quic = transport("QUIC")
    val tls = transport("TLS")
    val register = (ws[quic] as OneRegisterInstruction).registerA
    if (ws[quic].getReference<FieldReference>()!!.type != ws[tls].getReference<FieldReference>()!!.type ||
        (ws[tls] as OneRegisterInstruction).registerA != register
    ) missing("websocket transport")

    for (at in cronet.asReversed()) engine.filterQuic(at, "allowQuic(I)Z")
    loader.filterQuic(flag + 1, "quicLoader(I)I")
    val protocolHook = "liveProtocol(Ljava/lang/String;)Ljava/lang/String;"
    selector.filterQuic(suggestion + 1, protocolHook, "move-result-object")
    selector.filterQuic(fallback + 1, protocolHook, "move-result-object")
    preload.filterQuic(protocol, protocolHook, "move-result-object")
    channel.addInstructionsWithLabels(
        quic,
        """
            invoke-static {}, $NETWORK_PROXY->disableQuic()Z
            move-result v$register
            if-nez v$register, :tls
        """,
        ExternalLabel("tls", ws[tls]),
    )
}

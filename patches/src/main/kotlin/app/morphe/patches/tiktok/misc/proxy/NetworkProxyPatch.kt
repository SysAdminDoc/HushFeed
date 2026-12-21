/*
 * Copyright 2026 Hushfeed contributors
 * https://github.com/SysAdminDoc/hushfeed
 */
package app.morphe.patches.tiktok.misc.proxy

import app.morphe.patcher.Fingerprint
import app.morphe.patcher.patch.classDefByOrNull
import app.morphe.patcher.patch.mutableClassDefBy
import app.morphe.patcher.util.proxy.mutableTypes.MutableMethod
import app.morphe.patcher.util.smali.ExternalLabel
import app.morphe.util.addInstructionsWithLabels
import app.morphe.util.findMutableMethodOf
import app.morphe.util.replaceInstruction
import com.android.tools.smali.dexlib2.iface.ClassDef
import app.morphe.patcher.extensions.InstructionExtensions.getInstruction
import app.morphe.patcher.patch.PatchException
import app.morphe.patches.tiktok.misc.settings.configurableBytecodePatch as bytecodePatch
import app.morphe.patches.shared.compat.AppCompatibilities
import app.morphe.patches.tiktok.misc.extension.HostApplicationAttachBaseContextFingerprint
import app.morphe.patches.tiktok.misc.extension.sharedExtensionPatch
import app.morphe.patches.tiktok.misc.settings.SettingsStatusLoadFingerprint
import app.morphe.patches.tiktok.misc.settings.settingsPatch
import app.morphe.util.addInstruction
import app.morphe.util.addInstructions
import app.morphe.util.getReference
import com.android.tools.smali.dexlib2.AccessFlags
import com.android.tools.smali.dexlib2.Opcode
import com.android.tools.smali.dexlib2.iface.Method
import com.android.tools.smali.dexlib2.iface.instruction.FiveRegisterInstruction
import com.android.tools.smali.dexlib2.iface.instruction.Instruction
import com.android.tools.smali.dexlib2.iface.instruction.OneRegisterInstruction
import com.android.tools.smali.dexlib2.iface.reference.MethodReference
import com.android.tools.smali.dexlib2.iface.reference.StringReference

internal const val NETWORK_PROXY = "Lapp/morphe/extension/tiktok/network/NetworkProxy;"

internal const val PROXY_LISTENER = "Lcom/ttnet/org/chromium/net/ProxyChangeListener;"
private const val STRING = "Ljava/lang/String;"

private fun missingProxy(site: String): Nothing =
    throw PatchException("Network proxy: TTNet's $site changed.")

/** Validate both sources of a fixed proxy and the platform callback before changing anything. */
internal fun localProxyHooks(
    engine: MutableMethod,
    listener: ClassDef?,
    mutable: (Method) -> MutableMethod,
): () -> Unit {
    if (listener == null) missingProxy("Android proxy listener")
    val code = engine.implementation!!.instructions
    val key = code.indices.singleOrNull { code[it].getReference<StringReference>()?.string == TTNET_PROXY_KEY }
        ?: missingProxy("proxy key")
    val initial = code.indices.singleOrNull {
        val ref = code[it].getReference<MethodReference>()
        ref?.definingClass == engine.definingClass && ref.name == "getProxyConfig" &&
            ref.parameterTypes == listOf(STRING) && ref.returnType == STRING
    } ?: missingProxy("initial proxy read")
    val fromJson = (key + 1..minOf(key + 3, code.lastIndex)).singleOrNull {
        code[it].getReference<MethodReference>()?.toString() ==
            "Lorg/json/JSONObject;->optString($STRING$STRING)$STRING"
    } ?: missingProxy("JSON proxy read")
    val results = listOf(fromJson, initial).map { call ->
        if (code[call + 1].opcode != Opcode.MOVE_RESULT_OBJECT) missingProxy("proxy result")
        val result = code[call + 1]
        val reg = (result as OneRegisterInstruction).registerA
        val empty = code[call + 2]
        if (empty.getReference<MethodReference>()?.toString() != "Landroid/text/TextUtils;->isEmpty(Ljava/lang/CharSequence;)Z"
            || (empty as? FiveRegisterInstruction)?.registerC != reg
        ) missingProxy("proxy check")
        result to reg
    }
    val read = listener.methods.singleOrNull { method ->
        method.name == "getProperty" && AccessFlags.STATIC.isSet(method.accessFlags) &&
            method.parameterTypes == listOf(STRING) && method.returnType == STRING &&
            method.implementation?.registerCount == 1 &&
            method.implementation?.instructions?.firstOrNull()?.getReference<MethodReference>()?.toString() ==
                "Ljava/lang/System;->getProperty($STRING)$STRING"
    } ?: missingProxy("property lookup")
    val change = listener.methods.singleOrNull { method ->
        val body = method.implementation ?: return@singleOrNull false
        if (method.returnType != "V" || AccessFlags.STATIC.isSet(method.accessFlags) ||
            method.parameterTypes.size != 1 || !method.parameterTypes.single().startsWith("L") ||
            body.registerCount !in 3..16
        ) return@singleOrNull false
        val native = body.instructions.mapNotNull { it.getReference<MethodReference>() }
            .filter { it.definingClass == "LJ/N;" && it.returnType == "V" }
        native.any { it.parameterTypes == listOf("J", "Ljava/lang/Object;", STRING, "I", STRING, "[$STRING") } &&
            native.any { it.parameterTypes == listOf("J", "Ljava/lang/Object;") } &&
            body.instructions.any { it.opcode == Opcode.IF_EQZ && (it as OneRegisterInstruction).registerA == body.registerCount - 1 }
    } ?: missingProxy("network change callback")
    val property = mutable(read)
    val callback = mutable(change)
    return {
        // QUIC inserts earlier in the same method. Locate the instructions again by identity.
        for ((result, register) in results) {
            val index = engine.implementation!!.instructions.indexOfFirst { it === result }
            if (index < 0) missingProxy("proxy read")
            engine.addInstructions(index + 1, """
                invoke-static/range { v$register .. v$register }, $NETWORK_PROXY->fixedProxy($STRING)$STRING
                move-result-object v$register
            """)
        }
        property.replaceInstruction(0, "invoke-static { p0 }, $NETWORK_PROXY->proxyProperty($STRING)$STRING")
        // A null update tells Chromium to reread the properties. Otherwise a change of Wi-Fi
        // replaces the selected route with the new network's proxy (usually a direct connection).
        callback.addInstructionsWithLabels(
            0,
            """
                invoke-static {}, $NETWORK_PROXY->routes()Z
                move-result v0
                if-eqz v0, :original
                const/4 p1, 0x0
            """,
            ExternalLabel("original", callback.getInstruction(0)),
        )
    }
}

/** The framework call the host application's attachBaseContext makes, which the install follows. */
internal const val FRAMEWORK_ATTACH = "Landroid/app/Application;->attachBaseContext(Landroid/content/Context;)V"

/**
 * TTNet's own key for the proxy its Cronet engine starts with, read from the debug config file
 * TTNet looks for in the APK's assets (ttnet_config.json). Release builds ship no such file, so
 * the read hands back "" and the engine starts with no proxy.
 */
internal const val TTNET_PROXY_KEY = "ttnet_proxy"

internal const val JSON_FROM_STRING = "Lorg/json/JSONObject;-><init>(Ljava/lang/String;)V"

/** How far before `new JSONObject(config)` the config read's result may sit (five on every declared build). */
private const val CONFIG_LOOKBACK = 6

/**
 * TTNet's one builder of TikTok's Cronet engine, org.chromium.CronetClient.tryCreateCronetEngine,
 * on every declared build. TikTok's API client goes through the engine this builds once a process;
 * whether its image loader and LIVE websocket share that engine is a device check. The read runs
 * when isBOEProxyEnabled(), ByteDance's internal test environment, is off, as it is in release.
 */
internal object CronetEngineCreateFingerprint : Fingerprint(
    definingClass = "Lorg/chromium/CronetClient;",
    name = "tryCreateCronetEngine",
    returnType = "V",
    strings = listOf(TTNET_PROXY_KEY, "boe_proxy_enabled"),
)

/**
 * Where [method] takes in TTNet's debug config: the index of the `move-result-object` after a
 * static `(Context)String` call whose result goes, untouched, into the `new JSONObject(String)`
 * that sits just before the `const-string` of [TTNET_PROXY_KEY]. TikTok hands that field to
 * the engine builder's proxy setter. A read in any other shape isn't counted, so the patch
 * stops instead of wrapping something else.
 */
internal fun ttnetConfigReads(method: Method): List<Int> {
    val instructions = method.implementation?.instructions?.toList() ?: return emptyList()
    return instructions.indices.mapNotNull { keyIndex ->
        val key = instructions[keyIndex]
        if (key.getReference<StringReference>()?.string != TTNET_PROXY_KEY) {
            return@mapNotNull null
        }
        val parseIndex = keyIndex - 1
        val parse = instructions.getOrNull(parseIndex) ?: return@mapNotNull null
        if (parse.opcode != Opcode.INVOKE_DIRECT || parse.getReference<MethodReference>()?.toString() != JSON_FROM_STRING) {
            return@mapNotNull null
        }
        val config = (parse as FiveRegisterInstruction).registerD
        val written = (parseIndex - 1 downTo maxOf(0, parseIndex - CONFIG_LOOKBACK))
            .firstOrNull { writes(instructions[it], config) } ?: return@mapNotNull null
        if (instructions[written].opcode != Opcode.MOVE_RESULT_OBJECT) return@mapNotNull null
        val call = instructions.getOrNull(written - 1) ?: return@mapNotNull null
        val read = call.getReference<MethodReference>() ?: return@mapNotNull null
        val readsConfig = call.opcode == Opcode.INVOKE_STATIC &&
            read.parameterTypes.map(CharSequence::toString) == listOf("Landroid/content/Context;") &&
            read.returnType == "Ljava/lang/String;"
        if (readsConfig) written else null
    }
}

private fun writes(instruction: Instruction, register: Int): Boolean {
    if (!instruction.opcode.setsRegister()) return false
    val target = (instruction as? OneRegisterInstruction)?.registerA ?: return false
    return target == register || (instruction.opcode.setsWideRegister() && target + 1 == register)
}

/**
 * Where the proxy is put in place for the rest of the process: just past the host application's
 * one call to the framework's attachBaseContext, before TikTok's own start-up builds a network
 * client. The shared extension hook anchors on the same call and inserts the context setter
 * there in its finalize, after every patch's execute, so the setter lands ahead of this call
 * and the settings can be read by the time it runs. App lock is placed the same way. The method
 * has to be the application's own, so p1 is the Context.
 */
internal fun proxyInstallIndex(method: Method): Int {
    if (AccessFlags.STATIC.isSet(method.accessFlags)) {
        throw PatchException("Network proxy: the host application's attachBaseContext is static, so p1 isn't its Context.")
    }
    val instructions = method.implementation?.instructions?.toList()
        ?: throw PatchException("Network proxy: the host application's attachBaseContext has no code.")
    val superCalls = instructions.indices.filter { index ->
        instructions[index].getReference<MethodReference>()?.toString() == FRAMEWORK_ATTACH
    }
    if (superCalls.size != 1) {
        throw PatchException(
            "Network proxy: expected one call to Application.attachBaseContext in the host application, found ${superCalls.size}.",
        )
    }
    return superCalls.single() + 1
}

@Suppress("unused")
val networkProxyPatch = bytecodePatch(
    name = "Network proxy",
    description = "Sends TikTok's feed, search and comments through a proxy server you set " +
        "up. Videos and LIVEs still load directly, and so do Hushfeed's own saves and short-link " +
        "lookups. HTTP and SOCKS5 both work, with or without a password. Other apps aren't " +
        "affected. You can also turn off QUIC without a proxy. Both switches start off. " +
        "Choose them in Hushfeed settings > Region, then restart TikTok.",
) {
    category("Settings")
    dependsOn(settingsPatch, sharedExtensionPatch)
    compatibleWith(*AppCompatibilities.tiktok())

    execute {
        // Everything is found and checked before the first write: the patcher doesn't take a
        // failed patch's writes back out.
        val engine = CronetEngineCreateFingerprint.method
        val reads = ttnetConfigReads(engine)
        if (reads.size != 1) {
            throw PatchException(
                "Network proxy: ${engine.definingClass}->${engine.name} no longer reads TTNet's " +
                    "debug config into the JSON its $TTNET_PROXY_KEY field comes from exactly once (found ${reads.size}).",
            )
        }
        val platform = localProxyHooks(engine, classDefByOrNull(PROXY_LISTENER)) {
            mutableClassDefBy(it.definingClass).findMutableMethodOf(it)
        }
        val host = HostApplicationAttachBaseContextFingerprint.method
        val installAt = proxyInstallIndex(host)
        val status = SettingsStatusLoadFingerprint.method
        hookQuic(
            engine, VideoLoaderFingerprint.method, LiveProtocolFingerprint.method,
            LivePreloadFingerprint.method, WebSocketTransportFingerprint.method,
        )

        status.addInstruction(
            0,
            "invoke-static {}, Lapp/morphe/extension/tiktok/settings/SettingsStatus;->enableNetworkProxy()V",
        )
        // A range invoke, so the parameter register's number never has to fit a 4-bit operand.
        host.addInstruction(
            installAt,
            "invoke-static/range { p1 .. p1 }, $NETWORK_PROXY->install(Landroid/content/Context;)V",
        )
        platform()
    }
}

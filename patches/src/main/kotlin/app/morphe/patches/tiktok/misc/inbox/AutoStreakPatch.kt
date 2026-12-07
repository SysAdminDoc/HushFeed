/*
 * Copyright 2026 Hushfeed contributors
 * https://github.com/SysAdminDoc/hushfeed
 */
package app.morphe.patches.tiktok.misc.inbox

import app.morphe.patcher.patch.classDefByOrNull
import app.morphe.patcher.patch.mutableClassDefBy
import app.morphe.patcher.patch.document
import app.morphe.patcher.patch.patch
import app.morphe.patcher.Fingerprint
import app.morphe.patcher.patch.PatchException
import app.morphe.patches.tiktok.misc.settings.configurableBytecodePatch as bytecodePatch
import app.morphe.patches.shared.compat.AppCompatibilities
import app.morphe.patches.tiktok.misc.extension.sharedExtensionPatch
import app.morphe.patches.tiktok.misc.settings.SettingsStatusLoadFingerprint
import app.morphe.patches.tiktok.misc.settings.settingsPatch
import app.morphe.util.addInstruction
import app.morphe.util.addInstructionsWithLabels
import app.morphe.util.addInstructionsAtControlFlowLabel
import app.morphe.util.getReference
import app.morphe.util.releaseResourceTable
import com.android.tools.smali.dexlib2.Opcode
import com.android.tools.smali.dexlib2.iface.ClassDef
import com.android.tools.smali.dexlib2.iface.Method
import com.android.tools.smali.dexlib2.iface.reference.FieldReference
import com.android.tools.smali.dexlib2.iface.reference.MethodReference
import org.w3c.dom.Element

private const val AUTO_STREAK = "Lapp/morphe/extension/tiktok/inbox/AutoStreak;"
private const val MESSENGER = "Lapp/morphe/extension/tiktok/inbox/StreakMessenger;"
private const val GROUP_CHATS = "Lapp/morphe/extension/tiktok/inbox/GroupChats;"
private const val RECEIVER = "app.morphe.extension.tiktok.inbox.AutoStreakReceiver"
internal const val QUICK_REPLY_RECEIVER = "Lcom/ss/android/ugc/aweme/im/sdk/notification/PushQuickActionReceiver;"
internal const val IM_CORE_PROXY = "Lcom/bytedance/ies/im/core/api/proxy/IIMCoreProxyService;"

/**
 * The notification quick reply's send: the method on the receiver that reads the chat and the
 * reply text out of the link it is handed. The receiver kept its name and its query keys.
 */
internal object QuickReplySendFingerprint : Fingerprint(
    definingClass = QUICK_REPLY_RECEIVER,
    strings = listOf("conv_id", "reply_text"),
)

/**
 * The IM core's conversation model: the setter TikTok calls with a chat's core info (its name
 * among them) as the chat is loaded. The class is obfuscated but keeps its members' names, so it
 * is found by those: the chat id, the core info and the group test.
 */
internal object ConversationCoreInfoSetterFingerprint : Fingerprint(
    name = "setCoreInfo",
    returnType = "V",
    custom = { method, classDef ->
        method.parameterTypes.size == 1 && method.parameterTypes[0].startsWith("L") &&
            classDef.methods.any { it.name == "isGroupChat" && it.returnType == "Z" && it.parameterTypes.isEmpty() } &&
            classDef.methods.any { it.name == "getConversationId" && it.returnType == "Ljava/lang/String;" } &&
            classDef.methods.any { it.name == "getCoreInfo" && it.parameterTypes.isEmpty() }
    },
)

/**
 * How the quick reply finds the sender it hands a message to: TikTok's IM core, the chat
 * business on it, and that business's sender. The quick reply sends nothing when any of them
 * is missing, which is exactly the state of a process an alarm has just started.
 */
internal class ReadyLookup(
    val core: MethodReference,
    val business: FieldReference,
    val chat: MethodReference,
    val sender: MethodReference,
)

/** The lookup in the quick reply's send, or a message saying which step is missing. */
internal fun readyLookupIn(method: Method): Result<ReadyLookup> {
    val instructions = method.implementation?.instructions?.toList()
        ?: return Result.failure(IllegalStateException("the send has no body"))
    val business = instructions.firstNotNullOfOrNull { instruction ->
        instruction.takeIf { it.opcode == Opcode.SGET_OBJECT }
            ?.getReference<FieldReference>()?.takeIf { it.name == "TIKTOK_SOCIAL_IM" }
    } ?: return Result.failure(IllegalStateException("no TIKTOK_SOCIAL_IM read"))
    val chats = instructions.withIndex().filter { (_, instruction) ->
        instruction.opcode == Opcode.INVOKE_INTERFACE &&
            instruction.getReference<MethodReference>()?.let {
                it.definingClass == IM_CORE_PROXY && it.parameterTypes == listOf(business.type) &&
                    it.returnType.startsWith("L")
            } == true
    }
    if (chats.size != 1) {
        return Result.failure(IllegalStateException("${chats.size} chat lookups on the IM core"))
    }
    val (chatIndex, chatCall) = chats.single()
    val chat = chatCall.getReference<MethodReference>()!!
    val core = instructions.subList(0, chatIndex).lastOrNull { instruction ->
        instruction.opcode == Opcode.INVOKE_STATIC &&
            instruction.getReference<MethodReference>()?.let {
                it.parameterTypes.isEmpty() && it.returnType == IM_CORE_PROXY
            } == true
    }?.getReference<MethodReference>()
        ?: return Result.failure(IllegalStateException("no IM core getter before the chat lookup"))
    val sender = instructions.subList(chatIndex + 1, minOf(instructions.size, chatIndex + 6)).firstOrNull { instruction ->
        instruction.opcode == Opcode.INVOKE_INTERFACE &&
            instruction.getReference<MethodReference>()?.let {
                it.definingClass == chat.returnType && it.parameterTypes.isEmpty() && it.returnType.startsWith("L")
            } == true
    }?.getReference<MethodReference>()
        ?: return Result.failure(IllegalStateException("no sender asked for after the chat lookup"))
    return Result.success(ReadyLookup(core, business, chat, sender))
}

internal const val ACTION_BAR_LIGHT_INTERACTION =
    "Lcom/ss/android/ugc/aweme/im/actionbar/common/viewmodel/SocialActionBarLightInteractionViewModel;"
internal const val LIGHT_INTERACTION_SERVICE =
    "Lcom/ss/android/ugc/aweme/im/lightinteract/api/platform/service/ILightInteractionPlatformService;"

/**
 * A chat's action bar button press. The streak button sends its spark from here (#626), naming it
 * spark_v1 when the button's config names nothing better. The class kept its name.
 */
internal object SparkButtonClickFingerprint : Fingerprint(
    definingClass = ACTION_BAR_LIGHT_INTERACTION,
    returnType = "V",
    strings = listOf("spark_v1"),
)

/**
 * The calls the button makes to send a light interaction: the service it sends on, the clock
 * that says whether to stamp it with the phone's time or the server's, the two kinds it names
 * (a chat, and a press of its action bar) and the send itself.
 */
internal class LightInteractionSend(
    val service: MethodReference,
    val spi: MethodReference,
    val clock: MethodReference,
    val serverClock: MethodReference,
    val serverTime: MethodReference,
    val kind: FieldReference,
    val action: FieldReference,
    val send: MethodReference,
)

/** The send in the button's press, or a message saying which part is missing. */
internal fun lightInteractionSendIn(click: Method, classOf: (String) -> ClassDef?): Result<LightInteractionSend> {
    fun missing(what: String) = Result.failure<LightInteractionSend>(IllegalStateException(what))
    val instructions = click.implementation?.instructions?.toList() ?: return missing("the press has no body")
    fun calls(vararg opcodes: Opcode) =
        instructions.filter { it.opcode in opcodes }.mapNotNull { it.getReference<MethodReference>() }
    val interfaceCalls = calls(Opcode.INVOKE_INTERFACE, Opcode.INVOKE_INTERFACE_RANGE)
    val staticCalls = calls(Opcode.INVOKE_STATIC, Opcode.INVOKE_STATIC_RANGE)
    val sends = interfaceCalls.filter { call ->
        val parameters = call.parameterTypes.map { it.toString() }
        call.returnType == "V" && parameters.size == 5 && parameters[0] == "Ljava/lang/String;" &&
            parameters[3] == "Ljava/lang/String;" && parameters[4] == "J"
    }.distinctBy { it.toString() }
    if (sends.size != 1) return missing("${sends.size} light interaction sends")
    val send = sends.single()
    val reads = instructions.filter { it.opcode == Opcode.SGET_OBJECT }.mapNotNull { it.getReference<FieldReference>() }
    val kind = reads.firstOrNull { it.name == "CONVERSATION" && it.type == send.parameterTypes[1].toString() }
        ?: return missing("no CONVERSATION kind")
    val action = reads.firstOrNull { it.name == "ACTION_BAR_CLICK" && it.type == send.parameterTypes[2].toString() }
        ?: return missing("no ACTION_BAR_CLICK kind")
    val spi = staticCalls.firstOrNull {
        it.name == "pluggableSpiForReal" && it.parameterTypes.map(CharSequence::toString) == listOf("Ljava/lang/Class;")
    } ?: return missing("no pluggableSpiForReal")
    val clock = interfaceCalls.firstOrNull { it.name == "useLocalTime" && it.returnType == "Z" && it.parameterTypes.isEmpty() }
        ?: return missing("no useLocalTime")
    val serverTime = interfaceCalls.firstOrNull { it.name == "getServerTime" && it.returnType == "I" && it.parameterTypes.isEmpty() }
        ?: return missing("no getServerTime")
    val serverClock = staticCalls.firstOrNull { it.parameterTypes.isEmpty() && it.returnType == serverTime.definingClass }
        ?: return missing("nothing hands over the server clock")
    // The press asks its own getter for the service, which asks the service's companion.
    val getter = calls(Opcode.INVOKE_VIRTUAL).firstOrNull {
        it.definingClass == click.definingClass && it.parameterTypes.isEmpty() && it.returnType == LIGHT_INTERACTION_SERVICE
    } ?: return missing("no service getter")
    val service = classOf(getter.definingClass)?.methods
        ?.firstOrNull { it.name == getter.name && it.parameterTypes.isEmpty() && it.returnType == getter.returnType }
        ?.implementation?.instructions
        ?.filter { it.opcode == Opcode.INVOKE_STATIC }
        ?.mapNotNull { it.getReference<MethodReference>() }
        ?.firstOrNull { it.parameterTypes.isEmpty() && it.returnType == LIGHT_INTERACTION_SERVICE }
        ?: return missing("the service getter asks nothing for the service")
    return Result.success(LightInteractionSend(service, spi, clock, serverClock, serverTime, kind, action, send))
}

/**
 * The button's send as the body of the extension's `sendLightInteraction` stub, a static
 * (Object, String, Object, Object, String, long) that answers whether it sent. The stub's
 * parameters sit in the order the send takes them, so the copy ends in one range call over them,
 * and before that they hold its working values. The stamp is in seconds, from the phone's clock
 * when the service says so and from TikTok's server clock otherwise, as the button does.
 */
internal fun LightInteractionSend.bridge() = """
    invoke-static {}, $service
    move-result-object p0
    if-eqz p0, :no_service
    const-class p2, $LIGHT_INTERACTION_SERVICE
    invoke-static {p2}, $spi
    move-result-object p2
    if-eqz p2, :server_time
    check-cast p2, ${clock.definingClass}
    invoke-interface {p2}, $clock
    move-result p2
    if-eqz p2, :server_time
    invoke-static {}, Ljava/lang/System;->currentTimeMillis()J
    move-result-wide p5
    const-wide/16 p2, 0x3e8
    div-long/2addr p5, p2
    goto :send
    :server_time
    invoke-static {}, $serverClock
    move-result-object p2
    invoke-interface {p2}, $serverTime
    move-result p2
    int-to-long p5, p2
    :send
    check-cast p0, ${send.definingClass}
    sget-object p2, $kind
    sget-object p3, $action
    invoke-interface/range {p0 .. p6}, $send
    const/4 p0, 0x1
    return p0
    :no_service
    const/4 p0, 0x0
    return p0
"""

private fun Element.child(tag: String, attributes: Map<String, String>): Element {
    val element = ownerDocument.createElement(tag)
    attributes.forEach { (name, value) -> element.setAttribute(name, value) }
    appendChild(element)
    return element
}

/**
 * The alarm's receiver, declared switched off so it starts nothing until the streak is turned
 * on, and the permissions an alarm needs to come on time and to survive a reboot.
 */
private val autoStreakManifestPatch = patch {
    execute {
        document("AndroidManifest.xml").use { xml ->
            val manifest = xml.documentElement
            val declared = (0 until xml.getElementsByTagName("uses-permission").length)
                .map { (xml.getElementsByTagName("uses-permission").item(it) as Element).getAttribute("android:name") }
                .toSet()
            // Exact alarms: asked for by name below Android 13, where it is granted on install,
            // and the alarm-clock form from 13 on, which is granted without a prompt.
            mapOf(
                "android.permission.RECEIVE_BOOT_COMPLETED" to null,
                "android.permission.SCHEDULE_EXACT_ALARM" to "32",
                "android.permission.USE_EXACT_ALARM" to null,
            ).forEach { (permission, maxSdk) ->
                if (permission in declared) return@forEach
                val attributes = mutableMapOf("android:name" to permission)
                if (maxSdk != null) attributes["android:maxSdkVersion"] = maxSdk
                val element = xml.createElement("uses-permission")
                attributes.forEach { (name, value) -> element.setAttribute(name, value) }
                manifest.insertBefore(element, manifest.firstChild)
            }

            val application = xml.getElementsByTagName("application").item(0) as? Element
                ?: throw PatchException("Keep a streak going: the manifest has no application")
            val receiver = application.child(
                "receiver",
                mapOf("android:name" to RECEIVER, "android:enabled" to "false", "android:exported" to "false"),
            )
            val filter = receiver.child("intent-filter", emptyMap())
            listOf(
                "android.intent.action.BOOT_COMPLETED",
                "android.intent.action.MY_PACKAGE_REPLACED",
                "android.intent.action.TIME_SET",
                "android.intent.action.TIMEZONE_CHANGED",
            ).forEach { action -> filter.child("action", mapOf("android:name" to action)) }
        }
        releaseResourceTable()
    }
}

@Suppress("unused")
val autoStreakPatch = bytecodePatch(
    name = "Keep a streak going",
    description = "Sends a daily message you choose, or TikTok's own spark, to people you pick, at " +
        "a time you set, so your message streaks keep going on days you don't open TikTok. Starts " +
        "off. Turn it on in Hushfeed settings > Inbox.",
) {
    category("Inbox")
    dependsOn(settingsPatch, sharedExtensionPatch, autoStreakManifestPatch)

    compatibleWith(*AppCompatibilities.tiktok())

    execute {
        val lookup = readyLookupIn(QuickReplySendFingerprint.method).getOrElse {
            throw PatchException("Keep a streak going: the quick reply changed, ${it.message}.")
        }
        val ready = mutableClassDefBy(MESSENGER).methods.singleOrNull {
            it.name == "messagingReady" && it.returnType == "Z" &&
                it.parameterTypes == listOf("Ljava/lang/Object;", "Ljava/lang/Object;")
        } ?: throw PatchException("Keep a streak going: the extension has no messagingReady to fill in.")
        // The quick reply's own lookup, in the stub's two spare parameter registers. What the
        // stub did before this is left behind as unreachable code.
        ready.addInstructionsWithLabels(
            0,
            """
                invoke-static {}, ${lookup.core}
                move-result-object p0
                if-eqz p0, :not_ready
                sget-object p1, ${lookup.business}
                invoke-interface {p0, p1}, ${lookup.chat}
                move-result-object p0
                if-eqz p0, :not_ready
                invoke-interface {p0}, ${lookup.sender}
                move-result-object p0
                if-eqz p0, :not_ready
                const/4 p0, 0x1
                return p0
                :not_ready
                const/4 p0, 0x0
                return p0
            """,
        )

        // Send a spark instead (#626): the streak button's own send, copied into the stub. What
        // the stub did before this is left behind as unreachable code.
        val spark = lightInteractionSendIn(SparkButtonClickFingerprint.method) { classDefByOrNull(it) }.getOrElse {
            throw PatchException("Keep a streak going: the chat's spark button changed, ${it.message}.")
        }
        val sendStub = mutableClassDefBy(MESSENGER).methods.singleOrNull {
            it.name == "sendLightInteraction" && it.returnType == "Z"
        } ?: throw PatchException("Keep a streak going: the extension has no sendLightInteraction to fill in.")
        sendStub.addInstructionsWithLabels(0, spark.bridge())

        // Opening TikTok puts back an alarm a reboot or a force stop cleared, and sends a
        // message the alarm missed.
        MainActivityOnCreateFingerprint.method.addInstruction(
            0,
            "invoke-static/range { p0 .. p0 }, $AUTO_STREAK->onAppOpened(Landroid/app/Activity;)V",
        )

        SettingsStatusLoadFingerprint.method.addInstruction(
            0,
            "invoke-static {}, Lapp/morphe/extension/tiktok/settings/SettingsStatus;->enableAutoStreak()V",
        )

        // Every group chat TikTok loads is noted by name and id, so a group can be messaged. After
        // the setter's store, on its only return.
        ConversationCoreInfoSetterFingerprint.method.let { setter ->
            val returns = setter.implementation!!.instructions.withIndex()
                .filter { it.value.opcode == Opcode.RETURN_VOID }.map { it.index }.toList()
            if (returns.size != 1) {
                throw PatchException("Keep a streak going: the chat setter has ${returns.size} returns, not one.")
            }
            setter.addInstructionsAtControlFlowLabel(
                returns.single(),
                "invoke-static { p0 }, $GROUP_CHATS->seen(Ljava/lang/Object;)V",
            )
        }
    }
}

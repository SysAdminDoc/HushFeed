/*
 * Copyright 2026 Hushfeed contributors
 * https://github.com/SysAdminDoc/hushfeed
 */
package app.morphe.patches.tiktok.misc.inbox

import app.morphe.patcher.extensions.InstructionExtensions.getInstruction
import app.morphe.patcher.patch.mutableClassDefBy
import app.morphe.patcher.patch.classDefBy
import app.morphe.patches.tiktok.interaction.downloads.SAVED_STICKER_SAVES
import app.morphe.patches.tiktok.interaction.downloads.savedStickerRead
import app.morphe.patches.tiktok.interaction.downloads.swapSavedStickerStubs
import app.morphe.patches.tiktok.misc.comment.STICKER_API
import app.morphe.patches.tiktok.misc.comment.StickerApiGetterFingerprint
import app.morphe.patcher.patch.document
import app.morphe.patcher.patch.patch
import app.morphe.patcher.Fingerprint
import app.morphe.patcher.patch.PatchException
import app.morphe.patches.tiktok.misc.settings.configurableBytecodePatch as bytecodePatch
import app.morphe.patches.shared.compat.AppCompatibilities
import app.morphe.patches.tiktok.misc.extension.sharedExtensionPatch
import app.morphe.patches.tiktok.misc.settings.SettingsStatusLoadFingerprint
import app.morphe.patches.tiktok.misc.settings.settingsPatch
import app.morphe.patcher.util.proxy.mutableTypes.MutableMethod
import app.morphe.patcher.util.smali.ExternalLabel
import app.morphe.util.addInstruction
import app.morphe.util.addInstructions
import app.morphe.util.addInstructionsWithLabels
import app.morphe.util.addInstructionsAtControlFlowLabel
import app.morphe.util.getReference
import app.morphe.util.releaseResourceTable
import app.morphe.util.RegisterLiveness
import com.android.tools.smali.dexlib2.AccessFlags
import com.android.tools.smali.dexlib2.util.MethodUtil
import com.android.tools.smali.dexlib2.Opcode
import com.android.tools.smali.dexlib2.iface.Method
import com.android.tools.smali.dexlib2.iface.instruction.FiveRegisterInstruction
import com.android.tools.smali.dexlib2.iface.instruction.OneRegisterInstruction
import com.android.tools.smali.dexlib2.iface.instruction.TwoRegisterInstruction
import com.android.tools.smali.dexlib2.iface.reference.FieldReference
import com.android.tools.smali.dexlib2.iface.reference.MethodReference
import com.android.tools.smali.dexlib2.iface.reference.Reference
import com.android.tools.smali.dexlib2.iface.reference.TypeReference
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

internal const val LIGHT_INTERACTION_SERVICE =
    "Lcom/ss/android/ugc/aweme/im/lightinteract/api/platform/service/ILightInteractionPlatformService;"

/** The package of TikTok's light interactions, where the service's one implementation lives too. */
private const val LIGHT_INTERACTION_PACKAGE = "Lcom/ss/android/ugc/aweme/im/lightinteract/"

/**
 * The chat's own spark send (#626): the streak quick action in a chat, which takes TikTok's
 * SPARK_V1 light interaction and hands it, with the spark tracking, to the light interaction
 * service's message send. The action bar press that names spark_v1 only notes the tap for the
 * bar and sends nothing. 48.3.3 kept two such quick actions, making the same send; 48.4.2 keeps one.
 */
internal object ChatSparkSendFingerprint : Fingerprint(
    returnType = "V",
    strings = listOf("message_from", "spark"),
    custom = { method, _ -> lightInteractionSendIn(method).isSuccess },
)

/**
 * The calls the chat's spark makes: what hands over TikTok's light interaction service, and the
 * service's message send. The send takes the name, the chat, the person, the message's extras, the
 * tracking, five things the chat leaves empty, a send listener and one more empty one.
 *
 * Up to 48.3.3 the service came from a static getter ([service] a method) and the send went
 * through the service's interface. 48.4.2's R8 folded the interface into its one implementation,
 * `LightInteractionManager`: the chat reads that class's static instance ([service] a field) and
 * calls the send on the class itself ([interfaceSend] false).
 */
internal class LightInteractionSend(
    val service: Reference,
    val send: MethodReference,
    val interfaceSend: Boolean,
) {
    /** The send listener's type, which TikTok calls as the send goes, or fails. */
    val listener: String get() = send.parameterTypes[9].toString()

    /** The type the service is handed over as: the interface, or the class R8 folded it into. */
    val serviceType: String get() = when (service) {
        is MethodReference -> service.returnType
        is FieldReference -> service.type
        else -> throw IllegalStateException("the service comes from $service")
    }
}

/** The spark send in a chat's quick action, or a message saying which part is missing. */
internal fun lightInteractionSendIn(method: Method): Result<LightInteractionSend> {
    fun missing(what: String) = Result.failure<LightInteractionSend>(IllegalStateException(what))
    val instructions = method.implementation?.instructions?.toList() ?: return missing("the send has no body")
    if (instructions.none { it.opcode == Opcode.SGET_OBJECT && it.getReference<FieldReference>()?.name == "SPARK_V1" }) {
        return missing("no SPARK_V1 read")
    }
    val calls = instructions.mapNotNull { instruction ->
        val interfaceCall = instruction.opcode == Opcode.INVOKE_INTERFACE || instruction.opcode == Opcode.INVOKE_INTERFACE_RANGE
        val virtualCall = instruction.opcode == Opcode.INVOKE_VIRTUAL || instruction.opcode == Opcode.INVOKE_VIRTUAL_RANGE
        if (!interfaceCall && !virtualCall) return@mapNotNull null
        instruction.getReference<MethodReference>()?.let { it to interfaceCall }
    }
    val sends = calls.filter { (call, interfaceCall) ->
        val parameters = call.parameterTypes.map { it.toString() }
        (if (interfaceCall) call.definingClass == LIGHT_INTERACTION_SERVICE else call.definingClass.startsWith(LIGHT_INTERACTION_PACKAGE)) &&
            call.returnType == "V" && parameters.size == 11 &&
            parameters.subList(0, 3).all { it == "Ljava/lang/String;" } &&
            parameters[3] == "Ljava/util/Map;" && parameters[4] == "Ljava/util/Map;" &&
            parameters[9].startsWith("L")
    }.distinctBy { it.first.toString() }
    if (sends.size != 1) return missing("${sends.size} light interaction message sends")
    val (send, interfaceSend) = sends.single()
    val service: Reference = if (interfaceSend) {
        instructions.filter { it.opcode == Opcode.INVOKE_STATIC }
            .mapNotNull { it.getReference<MethodReference>() }
            .firstOrNull { it.parameterTypes.isEmpty() && it.returnType == LIGHT_INTERACTION_SERVICE }
    } else {
        // The class's own static instance of itself, the singleton the folded getter returned.
        instructions.filter { it.opcode == Opcode.SGET_OBJECT }
            .mapNotNull { it.getReference<FieldReference>() }
            .firstOrNull { it.definingClass == send.definingClass && it.type == send.definingClass }
    } ?: return missing("nothing hands over the light interaction service")
    return Result.success(LightInteractionSend(service, send, interfaceSend))
}

/**
 * The chat's spark send as the body of the extension's `sendLightInteraction` stub, a static
 * (Object, String, String, String, Map, Map, Object x6) that answers whether it sent. After the
 * service the stub's parameters sit in the order the send takes them, so the copy ends in one
 * range call over them. The five the chat leaves empty, and the last, are cleared to null so each
 * passes as the type the send names, and the listener is cast to TikTok's.
 */
internal fun LightInteractionSend.bridge(): String {
    val handOver = when (service) {
        is MethodReference -> "invoke-static {}, $service\n    move-result-object p0"
        else -> "sget-object p0, $service"
    }
    val call = if (interfaceSend) "invoke-interface/range" else "invoke-virtual/range"
    return """
    $handOver
    if-eqz p0, :no_service
    const/16 p6, 0x0
    const/16 p7, 0x0
    const/16 p8, 0x0
    const/16 p9, 0x0
    const/16 p11, 0x0
    check-cast p10, $listener
    $call {p0 .. p11}, $send
    const/4 p0, 0x1
    return p0
    :no_service
    const/4 p0, 0x0
    return p0
"""
}

/**
 * Where the quick reply's send ends (#626): the call to the chat sender and the register the
 * result lands in, the comparison with the suspended marker right after, and the register that
 * holds the chat id. A send that suspended comes back at the top of the method, where the chat id
 * is read back and the result goes through a throw-on-failure check: that check and its
 * registers too.
 */
internal class QuickReplyAnswer(
    val sendIndex: Int,
    val result: Int,
    val suspended: Int,
    val scratch: Int,
    val resumeIndex: Int,
    val resumedResult: Int,
    val resumedScratch: Int,
)

/** The quick reply's send end, or a message saying which part is missing. */
internal fun quickReplyAnswerIn(method: Method, lookup: ReadyLookup): Result<QuickReplyAnswer> {
    fun missing(what: String) = Result.failure<QuickReplyAnswer>(IllegalStateException(what))
    val instructions = method.implementation?.instructions?.toList() ?: return missing("the send has no body")
    val sends = instructions.withIndex().filter { (_, instruction) ->
        (instruction.opcode == Opcode.INVOKE_INTERFACE || instruction.opcode == Opcode.INVOKE_INTERFACE_RANGE) &&
            instruction.getReference<MethodReference>()?.let {
                it.definingClass == lookup.sender.returnType && it.returnType == "Ljava/lang/Object;"
            } == true
    }
    if (sends.size != 1) return missing("${sends.size} suspending sends on the chat sender")
    val sendIndex = sends.single().index
    val moved = instructions.getOrNull(sendIndex + 1)
    if (moved?.opcode != Opcode.MOVE_RESULT_OBJECT) return missing("the send's result isn't kept")
    val result = (moved as OneRegisterInstruction).registerA
    val compare = instructions.getOrNull(sendIndex + 2) as? TwoRegisterInstruction
    if (compare == null || instructions[sendIndex + 2].opcode != Opcode.IF_NE || compare.registerA != result) {
        return missing("the send's result isn't compared with the suspended marker")
    }
    val savedIndex = (sendIndex - 1 downTo maxOf(0, sendIndex - 8)).firstOrNull {
        instructions[it].opcode == Opcode.IPUT_OBJECT &&
            instructions[it].getReference<FieldReference>()?.type == "Ljava/lang/Object;"
    } ?: return missing("the chat id isn't kept across the send")
    val saved = instructions[savedIndex]
    val field = saved.getReference<FieldReference>()!!
    val kept = (saved as TwoRegisterInstruction).registerA
    // The chat id's register still holds it after the send, so nothing between may write it.
    val overwritten = instructions.subList(savedIndex + 1, sendIndex + 2).any {
        it is OneRegisterInstruction && (
            it.opcode.setsRegister() && it.registerA == kept ||
                it.opcode.setsWideRegister() && it.registerA + 1 == kept
            )
    }
    if (overwritten || kept == result) return missing("the chat id's register is reused before the send ends")
    val reads = instructions.withIndex().filter { (_, instruction) ->
        instruction.opcode == Opcode.IGET_OBJECT && instruction.getReference<FieldReference>()?.let {
            it.definingClass == field.definingClass && it.name == field.name
        } == true
    }
    if (reads.size != 1) return missing("${reads.size} reads of the kept chat id")
    val readIndex = reads.single().index
    val resumedConversation = (reads.single().value as TwoRegisterInstruction).registerA
    val cast = instructions.getOrNull(readIndex + 1)
        ?: return missing("the method ends at the chat id's read")
    if (cast.opcode != Opcode.CHECK_CAST || (cast as OneRegisterInstruction).registerA != resumedConversation ||
        cast.getReference<TypeReference>()?.type != "Ljava/lang/String;"
    ) return missing("the resumed chat id isn't read as text")
    val check = instructions.getOrNull(readIndex + 2)
        ?: return missing("the method ends at the chat id's cast")
    val checked = check.getReference<MethodReference>()
    if (check.opcode != Opcode.INVOKE_STATIC || checked == null ||
        checked.parameterTypes.map(CharSequence::toString) != listOf("Ljava/lang/Object;") || checked.returnType != "V"
    ) return missing("the resumed result isn't checked")
    val resumedResult = (check as FiveRegisterInstruction).registerC
    if (AccessFlags.STATIC.isSet(method.accessFlags)) return missing("no receiver instance")
    val receiver = method.implementation!!.registerCount - MethodUtil.getParameterRegisterCount(method)
    if (instructions.any {
            it is OneRegisterInstruction && (it.opcode.setsRegister() && it.registerA == receiver ||
                it.opcode.setsWideRegister() && it.registerA + 1 == receiver)
        }) return missing("the receiver register is overwritten")
    val live = RegisterLiveness.of(method)
    fun scratchAt(index: Int): Int? {
        val used = live.liveInto(index)
        return (0 until minOf(16, receiver)).firstOrNull { it !in used }
    }
    val scratch = scratchAt(sendIndex + 2) ?: return missing("no scratch register after sending")
    val resumedScratch = scratchAt(readIndex + 2) ?: return missing("no scratch register after resuming")
    val registers = listOf(result, compare.registerB, resumedResult)
    if (registers.any { it > 15 }) return missing("a register past v15: $registers")
    return Result.success(
        QuickReplyAnswer(sendIndex, result, compare.registerB, scratch, readIndex + 2, resumedResult, resumedScratch),
    )
}

private const val ANSWERED = "$AUTO_STREAK->quickReplyAnswered(Ljava/lang/Object;Ljava/lang/Object;)V"

/** Hands the extension what the quick reply's send returned, as it returns. */
internal fun QuickReplyAnswer.hookAtSend(method: MutableMethod) {
    method.addInstructionsWithLabels(
        sendIndex + 2,
        """
            if-eq v$result, v$suspended, :morphe_streak_suspended
            move-object/from16 v$scratch, p0
            invoke-static {v$scratch, v$result}, $ANSWERED
        """,
        ExternalLabel("morphe_streak_suspended", method.getInstruction(sendIndex + 2)),
    )
}

/** Hands the extension what the quick reply's suspended send returned, as it resumes. */
internal fun QuickReplyAnswer.hookAtResume(method: MutableMethod) {
    method.addInstructions(
        resumeIndex,
        """
            move-object/from16 v$resumedScratch, p0
            invoke-static {v$resumedScratch, v$resumedResult}, $ANSWERED
        """,
    )
}

/** Hands the extension what the quick reply's send returned, as it returns and as it resumes. */
internal fun QuickReplyAnswer.hookInto(method: MutableMethod) {
    // The later spot first, so the earlier index still holds.
    if (resumeIndex > sendIndex) {
        hookAtResume(method)
        hookAtSend(method)
    } else {
        hookAtSend(method)
        hookAtResume(method)
    }
}

private const val REFERENCE_INFO = "Lcom/bytedance/im/core/proto/ReferenceInfo;"

/**
 * Where the quick reply hands its message to TikTok's older sender (#626), and a register free
 * right after. With the account's `im_send_msg_refactor` setting off, the reply skips the send
 * that returns a result and fills in a message on the older sender instead, the reply's
 * reference info among it, then sends it with a call that returns nothing. No answer ever comes
 * from that path, so the extension is told the hand-off happened.
 */
internal class QuickReplyHandOver(val sendIndex: Int, val scratch: Int)

/** The quick reply's hand-off to the older sender, or a message saying which part is missing. */
internal fun quickReplyHandOverIn(method: Method): Result<QuickReplyHandOver> {
    fun missing(what: String) = Result.failure<QuickReplyHandOver>(IllegalStateException(what))
    val instructions = method.implementation?.instructions?.toList() ?: return missing("the send has no body")
    val builders = instructions.mapNotNull { instruction ->
        instruction.getReference<MethodReference>()?.takeIf {
            instruction.opcode == Opcode.INVOKE_INTERFACE && it.returnType == it.definingClass &&
                it.parameterTypes.map(CharSequence::toString) == listOf(REFERENCE_INFO)
        }?.definingClass
    }.distinct()
    if (builders.size != 1) return missing("${builders.size} older senders taking the reply's reference")
    val sends = instructions.withIndex().filter { (_, instruction) ->
        instruction.opcode == Opcode.INVOKE_INTERFACE && instruction.getReference<MethodReference>()?.let {
            it.definingClass == builders.single() && it.parameterTypes.isEmpty() && it.returnType == "V"
        } == true
    }
    if (sends.size != 1) return missing("${sends.size} sends on the older sender")
    val sendIndex = sends.single().index
    if (sendIndex + 1 >= instructions.size) return missing("the method ends at the older send")
    if (AccessFlags.STATIC.isSet(method.accessFlags)) return missing("no receiver instance")
    val receiver = method.implementation!!.registerCount - MethodUtil.getParameterRegisterCount(method)
    if (instructions.any {
            it is OneRegisterInstruction && (it.opcode.setsRegister() && it.registerA == receiver ||
                it.opcode.setsWideRegister() && it.registerA + 1 == receiver)
        }) return missing("the receiver register is overwritten")
    val used = RegisterLiveness.of(method).liveInto(sendIndex + 1)
    val scratch = (0 until minOf(16, receiver)).firstOrNull { it !in used }
        ?: return missing("no scratch register after the older send")
    return Result.success(QuickReplyHandOver(sendIndex, scratch))
}

/** Tells the extension the older sender took the message, right after its send. */
internal fun QuickReplyHandOver.hookInto(method: MutableMethod) {
    method.addInstructions(
        sendIndex + 1,
        """
            move-object/from16 v$scratch, p0
            invoke-static {v$scratch}, $AUTO_STREAK->quickReplyHandedOver(Ljava/lang/Object;)V
        """,
    )
}

/** All three of the quick reply's hooks, from the last spot back, so each earlier index still holds. */
internal fun hookQuickReply(method: MutableMethod, answer: QuickReplyAnswer, handOver: QuickReplyHandOver) {
    listOf<Pair<Int, (MutableMethod) -> Unit>>(
        answer.sendIndex + 2 to answer::hookAtSend,
        answer.resumeIndex to answer::hookAtResume,
        handOver.sendIndex + 1 to handOver::hookInto,
    ).sortedByDescending { it.first }.forEach { (_, hook) -> hook(method) }
}

private fun Element.child(tag: String, attributes: Map<String, String>): Element {
    val element = ownerDocument.createElement(tag)
    attributes.forEach { (name, value) -> element.setAttribute(name, value) }
    appendChild(element)
    return element
}

/**
 * What an alarm needs to come on time and to survive a reboot, each with the last API level that
 * asks for it, or null. Exact alarms are asked for by name below Android 13, where it is granted
 * on install, and in the alarm-clock form from 13 on, which is granted without a prompt.
 */
internal val AUTO_STREAK_PERMISSIONS = mapOf(
    "android.permission.RECEIVE_BOOT_COMPLETED" to null,
    "android.permission.SCHEDULE_EXACT_ALARM" to "32",
    "android.permission.USE_EXACT_ALARM" to null,
)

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
            AUTO_STREAK_PERMISSIONS.forEach { (permission, maxSdk) ->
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

        // A streak message counts as sent only once TikTok's send says so (#626): the quick
        // reply hands the extension what its send returned, or that its older sender, which
        // never answers, took the message.
        val answer = quickReplyAnswerIn(QuickReplySendFingerprint.method, lookup).getOrElse {
            throw PatchException("Keep a streak going: the quick reply's send changed, ${it.message}.")
        }
        val handOver = quickReplyHandOverIn(QuickReplySendFingerprint.method).getOrElse {
            throw PatchException("Keep a streak going: the quick reply's older sender changed, ${it.message}.")
        }
        hookQuickReply(QuickReplySendFingerprint.method, answer, handOver)

        // Send a spark instead (#626): the chat's own spark send, copied into the stub, with
        // TikTok's send listener type for the extension to answer to. What the stubs did before
        // this is left behind as unreachable code.
        val spark = lightInteractionSendIn(ChatSparkSendFingerprint.method).getOrElse {
            throw PatchException("Keep a streak going: the chat's spark changed, ${it.message}.")
        }
        val messenger = mutableClassDefBy(MESSENGER)
        val sendStub = messenger.methods.singleOrNull {
            it.name == "sendLightInteraction" && it.returnType == "Z" && it.parameterTypes.size == 12
        } ?: throw PatchException("Keep a streak going: the extension has no sendLightInteraction to fill in.")
        sendStub.addInstructionsWithLabels(0, spark.bridge())

        // The Saved list reader also works in a build without the Downloads patch.
        val savedRead = savedStickerRead(StickerApiGetterFingerprint.originalMethod, classDefBy(STICKER_API))
        val sticker = stickerBridge(StreakStickerFingerprint.method, spark.listener) { origin ->
            classDefBy(origin).fields.any { it.name == "FAVOURITE_TAB_FAVOURITES" && it.type == origin }
        }
        val stickerStub = messenger.methods.singleOrNull {
            it.name == "sendSavedSticker" && it.returnType == "Z" && it.parameterTypes.size == 14
        } ?: throw PatchException("Keep a streak going: missing sticker dispatch stub.")
        mutableClassDefBy(SAVED_STICKER_SAVES).swapSavedStickerStubs(savedRead)
        stickerStub.addInstructionsWithLabels(0, sticker)

        val listenerStub = messenger.methods.singleOrNull {
            it.name == "sparkListenerType" && it.returnType == "Ljava/lang/Class;" && it.parameterTypes.isEmpty()
        } ?: throw PatchException("Keep a streak going: the extension has no sparkListenerType to fill in.")
        // Reuse the stub's Class return and its own verified destination.
        val listenerBody = listenerStub.implementation?.instructions
            ?: throw PatchException("Keep a streak going: missing spark listener body.")
        val result = listenerBody.indices.singleOrNull { listenerBody[it].opcode == Opcode.RETURN_OBJECT }
            ?: throw PatchException("Keep a streak going: expected a single listener return.")
        val register = (listenerBody[result] as OneRegisterInstruction).registerA
        listenerStub.addInstructionsAtControlFlowLabel(result, "const-class v$register, ${spark.listener}")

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

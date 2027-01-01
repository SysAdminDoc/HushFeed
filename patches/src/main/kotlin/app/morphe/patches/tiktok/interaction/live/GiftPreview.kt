/*
 * Copyright 2026 Hushfeed contributors
 * https://github.com/SysAdminDoc/hushfeed
 */
package app.morphe.patches.tiktok.interaction.live

import app.morphe.patcher.Fingerprint
import app.morphe.patcher.methodCall
import app.morphe.patcher.patch.PatchException
import app.morphe.patcher.patch.mutableClassDefBy
import app.morphe.patches.tiktok.shared.guardAtEntry
import app.morphe.util.addInstructionsWithLabels
import app.morphe.util.cloneMutable
import app.morphe.util.findMutableMethodOf
import app.morphe.util.singleOrPatchException
import com.android.tools.smali.dexlib2.AccessFlags
import com.android.tools.smali.dexlib2.Opcode
import com.android.tools.smali.dexlib2.iface.ClassDef
import com.android.tools.smali.dexlib2.iface.Method
import com.android.tools.smali.dexlib2.iface.instruction.NarrowLiteralInstruction
import com.android.tools.smali.dexlib2.iface.instruction.OneRegisterInstruction
import com.android.tools.smali.dexlib2.iface.instruction.ReferenceInstruction
import com.android.tools.smali.dexlib2.iface.instruction.TwoRegisterInstruction
import com.android.tools.smali.dexlib2.iface.reference.FieldReference
import com.android.tools.smali.dexlib2.iface.reference.MethodReference
import com.android.tools.smali.dexlib2.iface.reference.TypeReference

internal const val GIFT_PREVIEW_EXTENSION = "Lapp/morphe/extension/tiktok/live/GiftPreview;"
internal const val GIFT_API = "Lcom/bytedance/android/livesdk/gift/base/platform/core/manager/GiftRetrofitApi;"
internal const val GIFT_SEND_CALL = "sendGiftWithParams"
internal const val GIFT_RESULT = "Lcom/bytedance/android/livesdk/gift/model/SendGiftResult;"
internal const val GIFT_MESSAGE = "Lcom/bytedance/android/livesdk/model/message/GiftMessage;"
private const val MESSAGE_MANAGER = "Lcom/ss/ugc/live/sdk/message/interfaces/IMessageManager;"
private const val GIFT_CHANNEL = "Lcom/bytedance/ies/sdk/datachannel/DataChannel;"
private const val JAVA_CLASS = "Ljava/lang/Class;"

/** The one method that puts a gift on the network (X.14pC.LJIILLIIL on 48.4.2), and so the class every gift goes through. */
internal object GiftNetworkSendFingerprint : Fingerprint(
    returnType = "V",
    filters = listOf(
        methodCall(definingClass = GIFT_API, name = GIFT_SEND_CALL),
    ),
)

/** What Preview gifts needs from TikTok's gift sender: where to stop a gift, and how a sent one is shown. */
internal class GiftSender(
    /** Every method that takes a gift and ends in the network call. */
    val sends: List<Method>,
    val request: String,
    /** The request's room, and the person it's for with the read of their TikTok user. */
    val room: MethodReference,
    val receiver: MethodReference,
    val receiverUser: MethodReference,
    /** TikTok's own message for a gift you sent. */
    val message: MethodReference,
    /**
     * The message's mark that the app put it in the room itself. TikTok skips your own gift without it,
     * because the one coming back from the server is already on screen by then.
     */
    val shownHere: FieldReference,
    /** The read of the room's message list from the room's channel, and the class it's kept under. */
    val channelRead: MethodReference,
    val listKey: String,
)

private fun Method.code() = implementation?.instructions?.toList().orEmpty()

private fun Method.calls() = code().mapNotNull { (it as? ReferenceInstruction)?.reference as? MethodReference }

private fun MethodReference.takes(vararg types: String) = parameterTypes.map { it.toString() } == types.toList()

internal fun giftSender(sender: ClassDef): GiftSender {
    fun <T> List<T>.only(what: String): T =
        distinct().singleOrNull() ?: throw PatchException("LIVE controls: $what wasn't found in ${sender.type}: $this")

    val network = sender.methods.filter { method ->
        method.calls().any { it.definingClass == GIFT_API && it.name == GIFT_SEND_CALL }
    }.only("the gift network call")
    val request = network.parameterTypes.first().toString()

    // The network call has callers in this class only, so following them back finds every way in.
    val leads = mutableSetOf(network.name to network.parameterTypes.map { it.toString() })
    do {
        val found = sender.methods.filter { method ->
            method.returnType == "V" && method.parameterTypes.firstOrNull()?.toString() == request &&
                !AccessFlags.STATIC.isSet(method.accessFlags) &&
                method.calls().any { call ->
                    call.definingClass == sender.type && (call.name to call.parameterTypes.map { it.toString() }) in leads
                }
        }.map { it.name to it.parameterTypes.map { type -> type.toString() } }
    } while (leads.addAll(found))
    val sends = sender.methods.filter { method ->
        method != network && (method.name to method.parameterTypes.map { it.toString() }) in leads
    }
    if (sends.isEmpty()) throw PatchException("LIVE controls: nothing in ${sender.type} sends a gift.")

    // What TikTok does with the answer to a sent gift, which ends in the message for the room.
    val answered = sender.methods.filter { method ->
        val types = method.parameterTypes.map { it.toString() }
        types.take(2) == listOf(GIFT_RESULT, request) && method.calls().any { it.definingClass == MESSAGE_MANAGER }
    }.only("what follows a sent gift")
    val calls = answered.calls()
    val message = calls.filter {
        it.returnType == GIFT_MESSAGE && it.takes("J", GIFT_RESULT, LIVE_USER, LIVE_USER, "Ljava/lang/String;")
    }.only("the message for a sent gift")
    // The one yes-or-no TikTok answers yes itself here. The others are copied from the result.
    val answer = answered.code()
    val shownHere = answer.zipWithNext().mapNotNull { (value, write) ->
        val field = (write as? ReferenceInstruction)?.reference as? FieldReference
        field?.takeIf {
            write.opcode == Opcode.IPUT_BOOLEAN && it.definingClass == GIFT_MESSAGE &&
                value.opcode == Opcode.CONST_4 && (value as NarrowLiteralInstruction).narrowLiteral == 1 &&
                (value as OneRegisterInstruction).registerA == (write as TwoRegisterInstruction).registerA
        }
    }.only("the mark of a gift shown by the app itself")
    val receiverUser = calls.filter { call ->
        call.returnType == LIVE_USER && call.parameterTypes.isEmpty() &&
            calls.any { it.definingClass == request && it.parameterTypes.isEmpty() && it.returnType == call.definingClass }
    }.only("the receiver's user")
    val receiver = calls.filter { it.definingClass == request && it.returnType == receiverUser.definingClass }
        .only("the gift's receiver")
    val room = sender.methods.flatMap { it.calls() }
        .filter { it.definingClass == request && it.parameterTypes.isEmpty() && it.returnType == LIVE_ROOM_TYPE }
        .only("the gift's room")

    // const-class key, channel read, its result, then the cast to the message list.
    val cast = answer.indices.filter {
        answer[it].opcode == Opcode.CHECK_CAST && (answer[it] as ReferenceInstruction).reference.toString() == MESSAGE_MANAGER
    }.only("the room's message list")
    val channelRead = (answer.getOrNull(cast - 2) as? ReferenceInstruction)?.reference as? MethodReference
    val listKey = (answer.getOrNull(cast - 3) as? ReferenceInstruction)?.takeIf { it.opcode == Opcode.CONST_CLASS }
        ?.reference as? TypeReference
    if (listKey == null || channelRead == null || channelRead.definingClass != GIFT_CHANNEL ||
        !channelRead.takes(JAVA_CLASS)
    ) {
        throw PatchException("LIVE controls: the read of the room's message list isn't the one Preview gifts knows.")
    }
    if (sender.methods.none { it.name == "getDataChannel" && it.returnType == GIFT_CHANNEL && it.parameterTypes.isEmpty() }) {
        throw PatchException("LIVE controls: ${sender.type} has no getDataChannel.")
    }
    return GiftSender(sends, request, room, receiver, receiverUser, message, shownHere, channelRead, listKey.type)
}

/** TikTok's message for this gift, from the request in p0 and the result in p1. */
internal fun GiftSender.messageBody() = """
    move-object/from16 v0, p0
    check-cast v0, $request
    invoke-interface {v0}, $room
    move-result-object v1
    if-eqz v1, :no_room
    invoke-virtual {v1}, $LIVE_ROOM_TYPE->getId()J
    move-result-wide v2
    move-object/from16 v4, p1
    check-cast v4, $GIFT_RESULT
    const/4 v5, 0x0
    invoke-interface {v0}, $receiver
    move-result-object v1
    if-eqz v1, :to_the_host
    invoke-virtual {v1}, $receiverUser
    move-result-object v5
    :to_the_host
    const/4 v6, 0x0
    const-string v7, ""
    invoke-static/range {v2 .. v7}, $message
    move-result-object v0
    const/4 v1, 0x1
    iput-boolean v1, v0, $shownHere
    return-object v0
    :no_room
    const/4 v0, 0x0
    return-object v0
"""

/** Puts the message in p1 in the list of the room the sender in p0 is in. */
internal fun GiftSender.showBody(sender: String) = """
    move-object/from16 v0, p0
    check-cast v0, $sender
    invoke-virtual {v0}, $sender->getDataChannel()$GIFT_CHANNEL
    move-result-object v0
    if-eqz v0, :no_room
    const-class v1, $listKey
    invoke-virtual {v0, v1}, $channelRead
    move-result-object v0
    check-cast v0, $MESSAGE_MANAGER
    if-eqz v0, :no_room
    move-object/from16 v1, p1
    check-cast v1, $LIVE_MESSAGE
    invoke-interface {v0, v1}, $MESSAGE_MANAGER->insertMessage($LIVE_MESSAGE)V
    const/4 v0, 0x1
    return v0
    :no_room
    const/4 v0, 0x0
    return v0
"""

/** Preview gifts (#868): every way into TikTok's gift sender asks the extension first. */
internal fun hookGiftPreview() {
    val type = GiftNetworkSendFingerprint.originalClassDef
    val route = giftSender(type)
    val sender = mutableClassDefBy(type.type)
    route.sends.forEach { send ->
        sender.findMutableMethodOf(send).guardAtEntry(
            "LIVE controls",
            "invoke-static/range {p0 .. p1}, $GIFT_PREVIEW_EXTENSION->instead(Ljava/lang/Object;Ljava/lang/Object;)Z",
            "return-void",
        )
    }
    val extension = mutableClassDefBy(GIFT_PREVIEW_EXTENSION)
    fun bridge(name: String) = extension.methods.filter { it.name == name }
        .singleOrPatchException("LIVE controls: extension bridge $name")
    listOf(
        bridge("roomMessage") to route.messageBody(),
        bridge("putInRoom") to route.showBody(type.type),
    ).forEach { (stub, body) ->
        // Room for the message's six arguments in a row, and the request beside them.
        val filled = stub.cloneMutable(additionalRegisters = 8)
        extension.methods.remove(stub)
        extension.methods.add(filled)
        filled.addInstructionsWithLabels(0, body)
    }
}

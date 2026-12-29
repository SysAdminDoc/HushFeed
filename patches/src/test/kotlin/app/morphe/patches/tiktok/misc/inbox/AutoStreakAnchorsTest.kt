/*
 * Copyright 2026 Hushfeed contributors
 * https://github.com/SysAdminDoc/hushfeed
 */
package app.morphe.patches.tiktok.misc.inbox

import app.morphe.BridgeTypeFlow
import app.morphe.Fixtures
import app.morphe.patcher.util.proxy.mutableTypes.MutableMethod
import app.morphe.takes
import app.morphe.util.addInstructionsWithLabels
import app.morphe.util.addInstructions
import com.android.tools.smali.dexlib2.iface.instruction.TwoRegisterInstruction
import com.android.tools.smali.dexlib2.iface.reference.MethodReference
import com.android.tools.smali.dexlib2.iface.reference.FieldReference
import com.android.tools.smali.dexlib2.util.MethodUtil
import com.android.tools.smali.dexlib2.AccessFlags
import com.android.tools.smali.dexlib2.Opcode
import com.android.tools.smali.dexlib2.Opcodes
import com.android.tools.smali.dexlib2.builder.BuilderOffsetInstruction
import com.android.tools.smali.dexlib2.iface.ClassDef
import com.android.tools.smali.dexlib2.iface.Method
import com.android.tools.smali.dexlib2.iface.instruction.FiveRegisterInstruction
import com.android.tools.smali.dexlib2.iface.instruction.OffsetInstruction
import com.android.tools.smali.dexlib2.iface.instruction.ReferenceInstruction
import com.android.tools.smali.dexlib2.iface.instruction.RegisterRangeInstruction
import com.android.tools.smali.dexlib2.iface.instruction.SwitchPayload
import com.android.tools.smali.dexlib2.immutable.ImmutableMethod
import com.android.tools.smali.dexlib2.immutable.ImmutableMethodImplementation
import com.android.tools.smali.dexlib2.immutable.ImmutableMethodParameter
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

private const val SERVICE_MANAGER = "Lcom/ss/android/ugc/aweme/framework/services/ServiceManager;"
private const val IM_SERVICE = "Lcom/ss/android/ugc/aweme/im/service/IIMService;"
private const val IM_START_TASK = "Lcom/ss/android/ugc/aweme/im/service/provider/IMService\$IdleTask;"
private const val IM_SERVICE_IMPL = "Lcom/ss/android/ugc/aweme/im/service/provider/IMService;"
private const val IM_PROXY = "Lcom/ss/android/ugc/aweme/im/IMProxyImpl;"
private const val MESSENGER_STUB = "Lapp/morphe/extension/tiktok/inbox/StreakMessenger;"

/**
 * Keep a streak going sends through TikTok's notification quick reply and starts TikTok's
 * messaging by the names TikTok kept. The patch copies the quick reply's own sender lookup into
 * the extension, and the extension reaches the rest by reflection, where a rename would only
 * show on a phone as a message that never went. Both are held to each declared build here.
 */
class AutoStreakAnchorsTest {
    @Test
    fun `the quick reply's send and its sender lookup resolve on each build`() {
        Fixtures.forEachDeclared { apk ->
            val version = Fixtures.versionOf(apk)
            val receiver = wanted(apk)[QUICK_REPLY_RECEIVER] ?: error("$version: no quick reply receiver")
            val sends = receiver.methods.filter { QuickReplySendFingerprint.takes(it, receiver) }
            assertEquals("$version: quick reply sends matched", 1, sends.size)

            val lookup = readyLookupIn(sends.single()).getOrElse {
                throw AssertionError("$version: ${it.message}")
            }
            assertEquals(IM_CORE_PROXY, lookup.core.returnType)
            assertEquals("TIKTOK_SOCIAL_IM", lookup.business.name)
            assertEquals(lookup.chat.returnType, lookup.sender.definingClass)

            // The extension builds one and calls it the way Android would.
            assertTrue("$version: no public no-argument constructor", receiver.methods.any {
                it.name == "<init>" && it.parameterTypes.isEmpty() && AccessFlags.PUBLIC.isSet(it.accessFlags)
            })
            assertTrue("$version: no onReceive", receiver.methods.any {
                it.name == "onReceive" &&
                    it.parameterTypes == listOf("Landroid/content/Context;", "Landroid/content/Intent;")
            })
        }
    }

    @Test
    fun `the classes that start messaging keep their names on each build`() {
        Fixtures.forEachDeclared { apk ->
            val version = Fixtures.versionOf(apk)
            val classes = wanted(apk)

            val manager = classes[SERVICE_MANAGER] ?: error("$version: no ServiceManager")
            assertTrue("$version: no ServiceManager.get()", manager.methods.any {
                it.name == "get" && it.parameterTypes.isEmpty() && AccessFlags.STATIC.isSet(it.accessFlags)
            })
            assertTrue("$version: no ServiceManager.getService(Class)", manager.methods.any {
                it.name == "getService" && it.parameterTypes == listOf("Ljava/lang/Class;")
            })
            val service = classes[IM_SERVICE] ?: error("$version: no IIMService")
            assertTrue("$version: IIMService is no longer an interface", AccessFlags.INTERFACE.isSet(service.accessFlags))

            val task = classes[IM_START_TASK] ?: error("$version: no IMService\$IdleTask")
            assertTrue("$version: the start task takes no delay", task.methods.any {
                it.name == "<init>" && it.parameterTypes == listOf("J") && AccessFlags.PUBLIC.isSet(it.accessFlags)
            })
            assertTrue("$version: the start task has no run(Context)", task.methods.any {
                it.name == "run" && it.parameterTypes == listOf("Landroid/content/Context;") &&
                    AccessFlags.PUBLIC.isSet(it.accessFlags)
            })

            // A process an alarm started catches the host proxy IMProxyImpl hands the service and
            // passes it to initIM itself.
            val handOver = classes[IM_PROXY] ?: error("$version: no IMProxyImpl")
            assertTrue("$version: IMProxyImpl has no public no-argument constructor", handOver.methods.any {
                it.name == "<init>" && it.parameterTypes.isEmpty() && AccessFlags.PUBLIC.isSet(it.accessFlags)
            })
            assertEquals("$version: IMProxyImpl hand-overs", 1, handOver.methods.count {
                it.parameterTypes == listOf(IM_SERVICE) && !AccessFlags.STATIC.isSet(it.accessFlags)
            })
            val impl = classes[IM_SERVICE_IMPL] ?: error("$version: no IMService")
            val initialize = impl.methods.singleOrNull { it.name == "initialize" && it.parameterTypes.size == 1 }
                ?: error("$version: no IMService.initialize")
            assertTrue("$version: initIM doesn't take what initialize is handed", impl.methods.any {
                it.name == "initIM" && it.parameterTypes == initialize.parameterTypes &&
                    AccessFlags.PUBLIC.isSet(it.accessFlags)
            })
        }
    }

    @Test
    fun `the chat setter that notes group chats is found once and returns once on each build`() {
        Fixtures.forEachDeclared { apk ->
            val version = Fixtures.versionOf(apk)
            val container = Fixtures.dexContainer(apk, Opcodes.getDefault())
            val hits = ArrayList<String>()
            for (entry in container.dexEntryNames) {
                for (classDef in container.getEntry(entry)!!.dexFile.classes) {
                    for (method in classDef.methods) {
                        if (!ConversationCoreInfoSetterFingerprint.takes(method, classDef)) continue
                        hits.add(classDef.type)
                        val returns = method.implementation!!.instructions.count { it.opcode == Opcode.RETURN_VOID }
                        assertEquals("$version: returns in ${classDef.type}", 1, returns)
                        assertTrue("$version: setter is static", !AccessFlags.STATIC.isSet(method.accessFlags))
                    }
                }
            }
            assertEquals("$version: chat setters matched: $hits", 1, hits.size)
        }
    }

    @Test
    fun `the chat's spark send resolves once on each build and copies into the stub`() {
        // Send a spark instead (#626) copies the chat's own spark send into the extension. The
        // action bar press that names spark_v1 only notes the tap for the bar and sends nothing.
        Fixtures.forEachDeclared { apk ->
            val version = Fixtures.versionOf(apk)
            val container = Fixtures.dexContainer(apk, Opcodes.getDefault())
            val sends = ArrayList<LightInteractionSend>()
            val stickers = ArrayList<Method>()
            val classes = HashMap<String, ClassDef>()
            for (entry in container.dexEntryNames) {
                for (classDef in container.getEntry(entry)!!.dexFile.classes) {
                    classes.putIfAbsent(classDef.type, classDef)
                    for (method in classDef.methods) {
                        if (StreakStickerFingerprint.takes(method, classDef)) stickers += method
                        if (!ChatSparkSendFingerprint.takes(method, classDef)) continue
                        sends += lightInteractionSendIn(method).getOrElse { throw AssertionError("$version: ${it.message}") }
                    }
                }
            }
            assertTrue("$version: no chat spark send", sends.isNotEmpty())
            // 48.3.3 kept two quick actions that send the spark, making the same send; 48.4.2 keeps one.
            assertEquals("$version: chat spark sends", 1, sends.map { "${it.service} ${it.send}" }.distinct().size)
            val spark = sends.first()
            // The service is the interface, or on 48.4.2 the one class R8 folded it into, which
            // still declares the interface and hands itself over through a static instance.
            val service = classes[spark.serviceType] ?: error("$version: no light interaction service ${spark.serviceType}")
            assertTrue("$version: ${spark.serviceType} isn't the light interaction service",
                spark.serviceType == LIGHT_INTERACTION_SERVICE || LIGHT_INTERACTION_SERVICE in service.interfaces)
            assertEquals("$version: the send's class", spark.serviceType, spark.send.definingClass)
            assertEquals("$version: an interface send", AccessFlags.INTERFACE.isSet(service.accessFlags), spark.interfaceSend)
            assertTrue("$version: the service has no such send", service.methods.any {
                it.name == spark.send.name &&
                    it.parameterTypes.map(CharSequence::toString) == spark.send.parameterTypes.map(CharSequence::toString)
            })
            // The extension answers TikTok's send listener with a proxy, which needs an interface.
            val listener = classes[spark.listener]
            assertTrue("$version: the send listener ${spark.listener} isn't an interface",
                listener != null && AccessFlags.INTERFACE.isSet(listener.accessFlags))

            // The copy in the extension's stub, typed the way ART's verifier types it.
            val stub = MutableMethod(ImmutableMethod(
                MESSENGER_STUB, "sendLightInteraction",
                (listOf("Ljava/lang/Object;", "Ljava/lang/String;", "Ljava/lang/String;", "Ljava/lang/String;",
                    "Ljava/util/Map;", "Ljava/util/Map;") + List(6) { "Ljava/lang/Object;" })
                    .map { ImmutableMethodParameter(it, null, null) },
                "Z", AccessFlags.STATIC.value, null, null,
                ImmutableMethodImplementation(13, emptyList(), null, null),
            )).apply { addInstructionsWithLabels(0, spark.bridge()) }
            assertEquals("$version: the copied send", emptyList<BridgeTypeFlow.Problem>(), BridgeTypeFlow.check(stub))
            val sendCall = stub.implementation!!.instructions.single {
                it.opcode == (if (spark.interfaceSend) Opcode.INVOKE_INTERFACE_RANGE else Opcode.INVOKE_VIRTUAL_RANGE)
            }
            assertEquals("$version: the send gets the stub's parameters", 1, (sendCall as RegisterRangeInstruction).startRegister)
            assertEquals(12, sendCall.registerCount)

            val sticker = stickers.single()
            val body = stickerBridge(sticker, spark.listener) { origin ->
                classes[origin]?.fields?.any { it.name == "FAVOURITE_TAB_FAVOURITES" && it.type == origin } == true
            }
            assertTrue(body.contains("FAVOURITE_TAB_FAVOURITES"))
            val signature = MutableList(14) { "Ljava/lang/Object;" }
            signature[1] = "Landroid/content/Context;"
            signature[9] = "Ljava/lang/String;"
            val bridge = MutableMethod(ImmutableMethod(
                MESSENGER_STUB, "sendSavedSticker", signature.map { ImmutableMethodParameter(it, null, null) },
                "Z", AccessFlags.STATIC.value, null, null,
                ImmutableMethodImplementation(15, emptyList(), null, null),
            )).apply { addInstructionsWithLabels(0, body) }
            assertEquals(emptyList<BridgeTypeFlow.Problem>(), BridgeTypeFlow.check(bridge))
            val dispatch = bridge.implementation!!.instructions.single { it.opcode == Opcode.INVOKE_INTERFACE_RANGE }
            assertEquals(14, (dispatch as RegisterRangeInstruction).registerCount)
            assertEquals(1, dispatch.startRegister)
            val method = (dispatch as ReferenceInstruction).reference as MethodReference
            assertEquals(spark.listener, method.parameterTypes[1].toString())
            assertEquals(STICKER_ITEM, method.parameterTypes[4].toString())
        }
    }

    @Test
    fun `both paths identify an attempt by receiver and leave the saved chat intact`() {
        val method = MutableMethod(
            ImmutableMethod(QUICK_REPLY_RECEIVER, "send", emptyList(), "Ljava/lang/Object;", AccessFlags.PUBLIC.value,
                null, null, ImmutableMethodImplementation(28, emptyList(), null, null)),
        ).apply {
            addInstructions(0, """
                if-eqz v7, :send
                iget-object v1, v0, LX/State;->saved:Ljava/lang/Object;
                check-cast v1, Ljava/lang/String;
                invoke-static {v2}, LX/Check;->check(Ljava/lang/Object;)V
                return-object v1
                :send
                iput-object v1, v0, LX/State;->saved:Ljava/lang/Object;
                invoke-interface {v2, v0}, LX/Sender;->send(Ljava/lang/Object;)Ljava/lang/Object;
                move-result-object v0
                if-ne v0, v11, :done
                return-object v11
                :done
                return-object v1
            """)
        }
        val code = method.implementation!!.instructions.toList()
        val saved = (code[1] as ReferenceInstruction).reference as FieldReference
        val sender = ImmutableMethod("LX/Service;", "get", emptyList(), "LX/Sender;", 0, null, null, null)
        val lookup = ReadyLookup(sender, saved, sender, sender)
        quickReplyAnswerIn(method, lookup).getOrThrow().hookInto(method)
        val after = method.implementation!!.instructions.toList()
        val callbacks = after.indices.filter {
            ((after[it] as? ReferenceInstruction)?.reference as? MethodReference)?.name == "quickReplyAnswered"
        }
        assertEquals(2, callbacks.size)
        for (index in callbacks) {
            val transfer = after[index - 1] as TwoRegisterInstruction
            assertEquals(27, transfer.registerB)
            assertTrue(transfer.registerA != 1)
            val callback = after[index] as FiveRegisterInstruction
            assertEquals(transfer.registerA, callback.registerC)
            assertTrue(transfer.registerA != callback.registerD)
        }
    }

    @Test
    fun `the quick reply hands back what its send returned on each build`() {
        // A streak message counts as sent only once TikTok's send says so (#626).
        Fixtures.forEachDeclared { apk ->
            val version = Fixtures.versionOf(apk)
            val receiver = wanted(apk)[QUICK_REPLY_RECEIVER] ?: error("$version: no quick reply receiver")
            val send = receiver.methods.single { QuickReplySendFingerprint.takes(it, receiver) }
            val lookup = readyLookupIn(send).getOrElse { throw AssertionError("$version: ${it.message}") }
            val answer = quickReplyAnswerIn(send, lookup).getOrElse { throw AssertionError("$version: ${it.message}") }

            // Nothing jumps onto either spot, so every way through passes the hooks.
            val code = send.implementation!!.instructions.toList()
            val addresses = code.runningFold(0) { at, instruction -> at + instruction.codeUnits }
            val landings = send.branchLandings() +
                send.implementation!!.tryBlocks.flatMap { block -> block.exceptionHandlers.map { it.handlerCodeAddress } }
            assertFalse("$version: something lands on the send's end", addresses[answer.sendIndex + 2] in landings)
            assertFalse("$version: something lands on the resume's check", addresses[answer.resumeIndex] in landings)

            val hooked = MutableMethod(send).also { answer.hookInto(it) }
            val after = hooked.implementation!!.instructions.toList()
            val answered = "Lapp/morphe/extension/tiktok/inbox/AutoStreak;->quickReplyAnswered(Ljava/lang/Object;Ljava/lang/Object;)V"
            val sendAt = answer.sendIndex + 2 + if (answer.resumeIndex < answer.sendIndex) 2 else 0
            val resumeAt = answer.resumeIndex + if (answer.resumeIndex > answer.sendIndex) 3 else 0
            // The same receiver survives suspension. Another send to this chat has a different one.
            val receiverRegister = send.implementation!!.registerCount - MethodUtil.getParameterRegisterCount(send)
            assertEquals(receiverRegister, (after[resumeAt] as TwoRegisterInstruction).registerB)
            assertEquals(receiverRegister, (after[sendAt + 1] as TwoRegisterInstruction).registerB)
            val resumeHook = after[resumeAt + 1]
            assertEquals(answered, (resumeHook as ReferenceInstruction).reference.toString())
            assertEquals(
                listOf(answer.resumedScratch, answer.resumedResult),
                (resumeHook as FiveRegisterInstruction).let { listOf(it.registerC, it.registerD) },
            )
            assertEquals(code[answer.resumeIndex].opcode, after[resumeAt + 2].opcode)
            // The send's: past the suspended marker, then the receiver and the result, then TikTok's own compare.
            val skip = after[sendAt]
            assertEquals(Opcode.IF_EQ, skip.opcode)
            val sendHook = after[sendAt + 2]
            assertEquals(answered, (sendHook as ReferenceInstruction).reference.toString())
            assertEquals(
                listOf(answer.scratch, answer.result),
                (sendHook as FiveRegisterInstruction).let { listOf(it.registerC, it.registerD) },
            )
            assertEquals(Opcode.IF_NE, after[sendAt + 3].opcode)
            assertEquals("$version: the suspended send skips to TikTok's compare",
                sendAt + 3, (skip as BuilderOffsetInstruction).target.location.index)
        }
    }

    @Test
    fun `the quick reply's older sender tells the extension it took the message on each build`() {
        // With im_send_msg_refactor off, the reply's message goes out through a sender that never
        // answers, and every streak message read as unconfirmed (#626).
        Fixtures.forEachDeclared { apk ->
            val version = Fixtures.versionOf(apk)
            val receiver = wanted(apk)[QUICK_REPLY_RECEIVER] ?: error("$version: no quick reply receiver")
            val send = receiver.methods.single { QuickReplySendFingerprint.takes(it, receiver) }
            val lookup = readyLookupIn(send).getOrElse { throw AssertionError("$version: ${it.message}") }
            val answer = quickReplyAnswerIn(send, lookup).getOrElse { throw AssertionError("$version: ${it.message}") }
            val handOver = quickReplyHandOverIn(send).getOrElse { throw AssertionError("$version: ${it.message}") }

            val code = send.implementation!!.instructions.toList()
            val addresses = code.runningFold(0) { at, instruction -> at + instruction.codeUnits }
            val landings = send.branchLandings() +
                send.implementation!!.tryBlocks.flatMap { block -> block.exceptionHandlers.map { it.handlerCodeAddress } }
            assertFalse("$version: something lands right after the older send", addresses[handOver.sendIndex + 1] in landings)

            val hooked = MutableMethod(send).also { hookQuickReply(it, answer, handOver) }
            val after = hooked.implementation!!.instructions.toList()
            fun calls(name: String) = after.indices.filter {
                ((after[it] as? ReferenceInstruction)?.reference as? MethodReference)?.let { called ->
                    called.definingClass == "Lapp/morphe/extension/tiktok/inbox/AutoStreak;" && called.name == name
                } == true
            }
            assertEquals("$version: TikTok's answer is still read at both spots", 2, calls("quickReplyAnswered").size)
            val call = calls("quickReplyHandedOver").single()
            assertEquals("$version: straight after the older send",
                (code[handOver.sendIndex] as ReferenceInstruction).reference.toString(),
                (after[call - 2] as ReferenceInstruction).reference.toString())
            val receiverRegister = send.implementation!!.registerCount - MethodUtil.getParameterRegisterCount(send)
            val transfer = after[call - 1] as TwoRegisterInstruction
            assertEquals(receiverRegister, transfer.registerB)
            assertEquals(handOver.scratch, transfer.registerA)
            assertEquals(handOver.scratch, (after[call] as FiveRegisterInstruction).registerC)
            assertEquals("$version: TikTok's own next step follows", code[handOver.sendIndex + 1].opcode, after[call + 1].opcode)
        }
    }

    /** Every code address a branch, goto or switch case in the method lands on. */
    private fun Method.branchLandings(): Set<Int> {
        val code = implementation!!.instructions.toList()
        val addresses = code.runningFold(0) { at, instruction -> at + instruction.codeUnits }
        val byAddress = code.indices.associateBy { addresses[it] }
        val landings = mutableSetOf<Int>()
        for ((index, instruction) in code.withIndex()) {
            if (instruction !is OffsetInstruction || instruction.opcode == Opcode.FILL_ARRAY_DATA) continue
            val target = addresses[index] + instruction.codeOffset
            if (instruction.opcode == Opcode.PACKED_SWITCH || instruction.opcode == Opcode.SPARSE_SWITCH) {
                val payload = byAddress[target]?.let { code[it] } as? SwitchPayload ?: continue
                payload.switchElements.forEach { landings += addresses[index] + it.offset }
            } else {
                landings += target
            }
        }
        return landings
    }

    private fun wanted(apk: java.io.File): Map<String, ClassDef> {
        val names = setOf(QUICK_REPLY_RECEIVER, SERVICE_MANAGER, IM_SERVICE, IM_START_TASK, IM_SERVICE_IMPL, IM_PROXY)
        val found = HashMap<String, ClassDef>()
        val container = Fixtures.dexContainer(apk, Opcodes.getDefault())
        for (entry in container.dexEntryNames) {
            for (classDef in container.getEntry(entry)!!.dexFile.classes) {
                if (classDef.type in names) found.putIfAbsent(classDef.type, classDef)
            }
            if (found.size == names.size) break
        }
        return found
    }
}

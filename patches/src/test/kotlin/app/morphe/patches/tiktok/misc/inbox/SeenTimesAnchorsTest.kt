/*
 * Copyright 2026 Hushfeed contributors
 * https://github.com/SysAdminDoc/hushfeed
 */
package app.morphe.patches.tiktok.misc.inbox

import app.morphe.BridgeTypeFlow
import app.morphe.Fixtures
import app.morphe.patcher.Fingerprint
import app.morphe.patcher.patch.PatchException
import app.morphe.patcher.util.proxy.mutableTypes.MutableMethod
import app.morphe.takes
import app.morphe.util.getReference
import com.android.tools.smali.dexlib2.Opcode
import com.android.tools.smali.dexlib2.Opcodes
import com.android.tools.smali.dexlib2.builder.BuilderOffsetInstruction
import com.android.tools.smali.dexlib2.iface.ClassDef
import com.android.tools.smali.dexlib2.iface.Method
import com.android.tools.smali.dexlib2.iface.instruction.Instruction
import com.android.tools.smali.dexlib2.iface.instruction.OneRegisterInstruction
import com.android.tools.smali.dexlib2.iface.instruction.RegisterRangeInstruction
import com.android.tools.smali.dexlib2.iface.instruction.TwoRegisterInstruction
import com.android.tools.smali.dexlib2.iface.reference.FieldReference
import com.android.tools.smali.dexlib2.iface.reference.MethodReference
import com.android.tools.smali.dexlib2.immutable.ImmutableMethod
import com.android.tools.smali.dexlib2.immutable.ImmutableMethodImplementation
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Test

private const val CHAT = "Lcom/bytedance/im/core/conversation/core/model/Conversation;"

/**
 * Show when messages were seen (#754), held to each declared build: the Inbox's Seen line counts from
 * the last message's send time, a read push and TikTok's own record of reads each go through one
 * method, and what the extension reads by name is still there.
 */
class SeenTimesAnchorsTest {
    private class Found(val line: Method, val push: Method, val cache: ClassDef, val classes: Map<String, ClassDef>)

    private fun find(apk: java.io.File): Found {
        val version = Fixtures.versionOf(apk)
        val owners = HashMap<Fingerprint, ArrayList<Pair<ClassDef, Method>>>()
        val classes = HashMap<String, ClassDef>()
        val container = Fixtures.dexContainer(apk, Opcodes.getDefault())
        val wanted = listOf(SeenLineFingerprint, ReadPushFingerprint, ReadReceiptCacheFingerprint)
        for (entry in container.dexEntryNames) {
            for (classDef in container.getEntry(entry)!!.dexFile.classes) {
                if (classDef.type in NAMED) classes[classDef.type] = classDef
                for (method in classDef.methods) {
                    wanted.filter { it.takes(method, classDef) }.forEach { owners.getOrPut(it) { ArrayList() } += classDef to method }
                }
            }
        }
        wanted.forEach { assertEquals("$version: ${it.strings}", 1, owners[it]?.size ?: 0) }
        val decorator = owners.getValue(SeenLineFingerprint).single().first
        val lines = decorator.methods.filter { it.seenLine() != null }
        assertEquals("$version: methods writing the Seen line in ${decorator.type}", 1, lines.size)
        return Found(lines.single(), owners.getValue(ReadPushFingerprint).single().second,
            owners.getValue(ReadReceiptCacheFingerprint).single().first, classes)
    }

    @Test
    fun `the seen branch asks for a line of its own and otherwise counts from the time it is handed`() {
        Fixtures.forEachDeclared { apk ->
            val version = Fixtures.versionOf(apk)
            val stock = find(apk).line
            val line = stock.seenLine()!!
            val before = stock.implementation!!.instructions.toList()
            // TikTok's own bug: the age it prints is the clock less the last message's send time.
            assertEquals("currentTimeMillis", before[line.at].getReference<MethodReference>()?.name)
            assertEquals(line.created, (before[line.at + 2] as TwoRegisterInstruction).registerB)
            assertEquals(CHAT, before.first { it.opcode == Opcode.INSTANCE_OF }.getReference<com.android.tools.smali.dexlib2.iface.reference.TypeReference>()?.type)
            // Only somebody having read it gets here: the branch before it checks for that status.
            assertTrue("$version: the seen status", before.take(line.at).any {
                it.opcode == Opcode.SGET_OBJECT && it.getReference<FieldReference>()?.name == "ALL_SEEN"
            })
            // Where every branch goes on to is right before the line is put on the row.
            val put = before.drop(line.print).first { it.opcode == Opcode.IPUT_OBJECT }
            assertEquals("Ljava/lang/CharSequence;", put.getReference<FieldReference>()?.type)
            assertEquals(line.text, (put as TwoRegisterInstruction).registerA)

            val patched = MutableMethod(stock)
            patched.showSeenTime("Hide inbox items")
            val code = patched.implementation!!.instructions.toList()
            val hook = code.subList(line.at, line.at + HOOK_SIZE)
            assertEquals("$version: the hook", listOf(
                Opcode.MOVE_OBJECT_FROM16, Opcode.IGET_OBJECT, Opcode.INVOKE_STATIC, Opcode.MOVE_RESULT_OBJECT, Opcode.IF_EQZ,
                Opcode.MOVE_OBJECT, Opcode.GOTO_16, Opcode.INVOKE_STATIC, Opcode.MOVE_RESULT_WIDE,
            ), hook.map { it.opcode })
            assertEquals("$SEEN_TIMES->text(Ljava/lang/Object;)Ljava/lang/CharSequence;", hook[2].getReference<MethodReference>().toString())
            assertEquals("$SEEN_TIMES->sentAt(J)J", hook[7].getReference<MethodReference>().toString())
            assertEquals("the chat's row", line.row, (hook[0] as TwoRegisterInstruction).registerB)
            assertEquals("the line", line.text, (hook[5] as TwoRegisterInstruction).registerA)
            assertEquals("the send time", line.created, (hook[8] as OneRegisterInstruction).registerA)
            assertEquals("$version: no line of ours", line.at + 7, (hook[4] as BuilderOffsetInstruction).target.location.index)
            assertEquals("$version: our line", line.print + HOOK_SIZE, (hook[6] as BuilderOffsetInstruction).target.location.index)
            // TikTok's code is all there, and nothing jumps into the middle of the hook.
            assertEquals(kinds(before), kinds(code.take(line.at) + code.drop(line.at + HOOK_SIZE)))
            val inside = (code.take(line.at) + code.drop(line.at + HOOK_SIZE)).mapNotNull { (it as? BuilderOffsetInstruction)?.target?.location?.index }
                .filter { it in line.at until line.at + HOOK_SIZE }
            assertEquals("$version: jumps into the hook", emptyList<Int>(), inside)
            assertEquals(BridgeTypeFlow.check(MutableMethod(stock)).size, BridgeTypeFlow.check(patched).size)
        }
    }

    @Test
    fun `both ways a read is learned are reported before TikTok uses them`() {
        Fixtures.forEachDeclared { apk ->
            val version = Fixtures.versionOf(apk)
            val found = find(apk)
            val push = MutableMethod(found.push)
            push.noteReadPush()
            val pushed = push.implementation!!.instructions.first()
            assertEquals("$SEEN_TIMES->pushed(Ljava/lang/Object;)V", pushed.getReference<MethodReference>().toString())
            assertEquals("$version: the response body", push.implementation!!.registerCount - 1, (pushed as RegisterRangeInstruction).startRegister)
            assertEquals(1, pushed.registerCount)

            val stock = readRecordIn(found.cache)
            assertNotNull("$version: the record of reads in ${found.cache.type}", stock)
            val record = MutableMethod(stock!!)
            record.noteReadRecord()
            val learned = record.implementation!!.instructions.first()
            assertEquals("$SEEN_TIMES->learned(JJLjava/lang/String;)V", learned.getReference<MethodReference>().toString())
            // Past `this`, which the call has no use for.
            assertEquals(record.implementation!!.registerCount - 5, (learned as RegisterRangeInstruction).startRegister)
            assertEquals(5, learned.registerCount)
            // The person, then how far: the second long is what it holds the last one up against.
            val second = record.implementation!!.registerCount - 3
            assertTrue("$version: how far they've read", record.implementation!!.instructions.any {
                it.opcode == Opcode.CMP_LONG && (it as com.android.tools.smali.dexlib2.iface.instruction.ThreeRegisterInstruction).let { cmp ->
                    cmp.registerB == second || cmp.registerC == second
                }
            })
            assertEquals(BridgeTypeFlow.check(MutableMethod(found.push)).size, BridgeTypeFlow.check(push).size)
            assertEquals(BridgeTypeFlow.check(MutableMethod(stock)).size, BridgeTypeFlow.check(record).size)
        }
    }

    @Test
    fun `what the extension reads by name is there`() {
        Fixtures.forEachDeclared { apk ->
            val version = Fixtures.versionOf(apk)
            val found = find(apk)
            val chat = found.classes.getValue(CHAT)
            fun ClassDef.returns(name: String) = methods.singleOrNull { it.name == name && it.parameterTypes.isEmpty() }?.returnType
            assertEquals(version, "Ljava/lang/String;", chat.returns("getConversationId"))
            assertEquals(version, "Ljava/util/List;", chat.returns("getMemberIds"))
            val message = chat.returns("getLastShowMessage")!!
            val calls = found.line.implementation!!.instructions.mapNotNull { it.getReference<MethodReference>() }
            assertTrue("$version: $message is what the line reads the send time of", calls.any {
                it.definingClass == message && it.name == "getCreatedAt" && it.returnType == "J"
            })
            val body = found.classes.getValue(BODY).fields.single { it.name == "mark_conversation_read_notify" }
            assertEquals(READ, body.type)
            val read = found.classes.getValue(READ).fields.associate { it.name to it.type }
            assertEquals("Ljava/lang/Long;", read["user_id"])
            assertEquals("Ljava/lang/Long;", read["read_index"])
            assertEquals("Ljava/lang/String;", read["conversation_id"])
            // Nothing in it says when, so the phone's own clock is all there is.
            assertEquals("$version: a read push names a time", emptyList<String>(), read.keys.filter { "time" in it })
        }
    }

    @Test
    fun `an open chat hands over both of its ways to say seen`() {
        Fixtures.forEachDeclared { apk ->
            val version = Fixtures.versionOf(apk)
            val labels = ArrayList<Method>()
            val rows = ArrayList<Method>()
            val kinds = HashMap<String, ClassDef>()
            val container = Fixtures.dexContainer(apk, Opcodes.getDefault())
            for (entry in container.dexEntryNames) {
                for (classDef in container.getEntry(entry)!!.dexFile.classes) {
                    if (classDef.superclass == "Ljava/lang/Enum;" && classDef.fields.any { it.name == "READ_STATUS" }) kinds[classDef.type] = classDef
                    for (method in classDef.methods) {
                        if (ChatLabelFingerprint.takes(method, classDef)) labels += method
                        if (ChatSeenRowFingerprint.takes(method, classDef)) rows += method
                    }
                }
            }
            assertEquals("$version: what makes a label: ${labels.map { it.definingClass }}", 1, labels.size)
            assertEquals("$version: the row with the word", 1, rows.size)

            val stock = labels.single()
            val label = stock.chatLabel()!!
            val code = stock.implementation!!.instructions.toList()
            // The kind is the enum the extension tells the seen label by.
            val cast = code.take(label.at).last { it.opcode == Opcode.CHECK_CAST && (it as OneRegisterInstruction).registerA == label.kind }
            val kind = cast.getReference<com.android.tools.smali.dexlib2.iface.reference.TypeReference>()!!.type
            assertTrue("$version: $kind is one of ${kinds.keys}", kind in kinds)
            // What the words are turned into comes after the hook, so the time is part of it.
            assertTrue("$version: the words are still to be used", code.drop(label.at).any {
                it.getReference<MethodReference>()?.let { call -> call.definingClass == "Ljava/lang/CharSequence;" && call.name == "toString" } == true
            })
            val timed = MutableMethod(stock)
            timed.timeChatLabel("Hide inbox items")
            val after = timed.implementation!!.instructions.toList()
            assertEquals(
                "$SEEN_TIMES->chatLabel(Ljava/lang/Object;Ljava/lang/Object;Ljava/lang/CharSequence;)Ljava/lang/CharSequence;",
                after[label.at].getReference<MethodReference>().toString(),
            )
            val given = after[label.at] as com.android.tools.smali.dexlib2.iface.instruction.FiveRegisterInstruction
            assertEquals(listOf(3, label.message, label.kind, label.words), listOf(given.registerCount, given.registerC, given.registerD, given.registerE))
            assertEquals(label.words, (after[label.at + 1] as OneRegisterInstruction).registerA)
            assertEquals(code.size + 2, after.size)
            assertEquals(BridgeTypeFlow.check(MutableMethod(stock)).size, BridgeTypeFlow.check(timed).size)

            val shown = rows.single()
            val row = shown.chatSeenRow()!!
            val filled = MutableMethod(shown)
            filled.timeChatSeenRow("Hide inbox items")
            val put = filled.implementation!!.instructions.toList()
            assertEquals("$SEEN_TIMES->chatRow(Landroid/view/View;Ljava/lang/Object;)V", put[row.at].getReference<MethodReference>().toString())
            assertEquals("getContainerView", put[row.at - 2].getReference<MethodReference>()?.name)
            assertEquals(shown.implementation!!.instructions.count() + 1, put.size)
            assertEquals(BridgeTypeFlow.check(MutableMethod(shown)).size, BridgeTypeFlow.check(filled).size)

            // The extension reads the message by the names it keeps.
            val message = shown.parameterTypes.first().toString()
            assertEquals("$version: both are handed the same message", message, stock.parameterTypes[1].toString())
            val reads = Fixtures.dexContainer(apk, Opcodes.getDefault()).let { all ->
                all.dexEntryNames.asSequence().flatMap { all.getEntry(it)!!.dexFile.classes.asSequence() }.first { it.type == message }
            }.methods.filter { it.parameterTypes.isEmpty() }.associate { it.name to it.returnType }
            assertEquals("Ljava/lang/String;", reads["getConversationId"])
            assertEquals("J", reads["getIndex"])
            assertEquals("J", reads["getCreatedAt"])
        }
    }

    @Test
    fun `a row that writes the line another way is refused before it is written to`() {
        val stock = find(Fixtures.declared().last()).line
        val line = stock.seenLine()!!
        // The same method without the send time taken from the clock.
        val short = ImmutableMethod(
            stock.definingClass, stock.name, stock.parameters, stock.returnType, stock.accessFlags, null, null,
            ImmutableMethodImplementation(stock.implementation!!.registerCount, stock.implementation!!.instructions.take(line.at), null, null),
        )
        assertNull(short.seenLine())
        val mutable = MutableMethod(short)
        assertThrows(PatchException::class.java) { mutable.showSeenTime("Hide inbox items") }
        assertEquals(line.at, mutable.implementation!!.instructions.toList().size)
    }

    /** Opcodes with padding left out and a widened goto read as a goto. */
    private fun kinds(code: List<Instruction>) = code.map { it.opcode }.filter { it != Opcode.NOP }
        .map { if (it == Opcode.GOTO_16 || it == Opcode.GOTO_32) Opcode.GOTO else it }

    private companion object {
        const val BODY = "Lcom/bytedance/im/core/proto/ResponseBody;"
        const val READ = "Lcom/bytedance/im/core/proto/MarkConversationReadNotify;"
        val NAMED = setOf(CHAT, BODY, READ)
        const val HOOK_SIZE = 9
    }
}

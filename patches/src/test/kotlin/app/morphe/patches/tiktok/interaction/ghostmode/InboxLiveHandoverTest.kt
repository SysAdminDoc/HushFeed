/*
 * Copyright 2026 Hushfeed contributors
 * https://github.com/SysAdminDoc/hushfeed
 */
package app.morphe.patches.tiktok.interaction.ghostmode

import app.morphe.BridgeTypeFlow
import app.morphe.Fixtures
import app.morphe.classesOf
import app.morphe.patcher.patch.PatchException
import app.morphe.patcher.util.proxy.mutableTypes.MutableMethod
import app.morphe.patches.tiktok.interaction.live.ENTER_ROOM_CONFIG
import app.morphe.takes
import app.morphe.util.getReference
import com.android.tools.smali.dexlib2.AccessFlags
import com.android.tools.smali.dexlib2.Opcode
import com.android.tools.smali.dexlib2.iface.Method
import com.android.tools.smali.dexlib2.iface.instruction.FiveRegisterInstruction
import com.android.tools.smali.dexlib2.iface.instruction.Instruction
import com.android.tools.smali.dexlib2.iface.instruction.OffsetInstruction
import com.android.tools.smali.dexlib2.iface.instruction.OneRegisterInstruction
import com.android.tools.smali.dexlib2.iface.instruction.TwoRegisterInstruction
import com.android.tools.smali.dexlib2.iface.reference.FieldReference
import com.android.tools.smali.dexlib2.iface.reference.MethodReference
import com.android.tools.smali.dexlib2.immutable.ImmutableMethod
import com.android.tools.smali.dexlib2.immutable.ImmutableMethodImplementation
import com.android.tools.smali.dexlib2.immutable.ImmutableMethodParameter
import com.android.tools.smali.dexlib2.immutable.instruction.ImmutableInstruction10x
import com.android.tools.smali.dexlib2.immutable.instruction.ImmutableInstruction11x
import com.android.tools.smali.dexlib2.immutable.instruction.ImmutableInstruction22c
import com.android.tools.smali.dexlib2.immutable.instruction.ImmutableInstruction22x
import com.android.tools.smali.dexlib2.immutable.instruction.ImmutableInstruction35c
import com.android.tools.smali.dexlib2.immutable.reference.ImmutableFieldReference
import com.android.tools.smali.dexlib2.immutable.reference.ImmutableMethodReference
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * A LIVE opened from the Inbox's LIVE row with Watch LIVEs unseen on (#620), held to each declared
 * build: the extension receives the enter config, the handover flag and the tapped notice (#744).
 * It returns the flag to the same register before the open branches on it.
 */
class InboxLiveHandoverTest {
    private val hook = "$LIVE_UNSEEN_INBOX_EXTENSION->handover(Ljava/lang/Object;ILjava/lang/Object;)I"

    @Test
    fun `each declared build has one Inbox LIVE open whose handover hangs on its first switch read`() {
        Fixtures.forEachDeclared { apk ->
            val version = Fixtures.versionOf(apk)
            val open = onlyInboxOpen(apk, version)
            val code = open.implementation!!.instructions.toList()
            val plan = planInboxHandover(open)

            assertTrue("$version: the plan stands on the switch read", code[plan.index].readsInboxHandoverSwitch())
            // The open's own branch on the switch follows, on the register the hook hands back into.
            val branch = code.drop(plan.index + 1).first { it is OffsetInstruction }
            assertEquals("$version: the open branches on the switch first", Opcode.IF_EQZ, branch.opcode)
            assertEquals(plan.flag, (branch as OneRegisterInstruction).registerA)
            // The config register is the one p3 is moved to, and what the Inbox builds lands there.
            val p3 = open.implementation!!.registerCount - 7 + 3
            val move = code.first { it.opcode == Opcode.MOVE_OBJECT_FROM16 && (it as TwoRegisterInstruction).registerB == p3 }
            assertEquals("$version: the config register", (move as TwoRegisterInstruction).registerA, plan.config)
            assertTrue("$version: the built config lands in the config register", code.take(plan.index).withIndex().any { (i, it) ->
                it.opcode == Opcode.MOVE_RESULT_OBJECT && (it as OneRegisterInstruction).registerA == plan.config &&
                    code[i - 1].getReference<MethodReference>()?.returnType == ENTER_ROOM_CONFIG
            })
            // The handover's own setup reads the config from that register.
            assertTrue("$version: the handover sets its flags on the config register", code.drop(plan.index).any {
                it.opcode == Opcode.IGET_OBJECT && (it as TwoRegisterInstruction).registerB == plan.config &&
                    it.getReference<FieldReference>()?.name == "mFeedCoverData"
            })
            assertFalse("$version: something jumps onto the instruction after the read",
                address(code, plan.index + 1) in open.branchLandings())
        }
    }

    @Test
    fun `the hidden room also receives the Inbox notice that names its host`() {
        Fixtures.forEachDeclared { apk ->
            val version = Fixtures.versionOf(apk)
            val stock = onlyInboxOpen(apk, version)
            val plan = planInboxHandover(stock)
            val method = MutableMethod(stock)
            method.openHiddenInboxLivesWithoutHandover(plan)
            val code = method.implementation!!.instructions.toList()

            val call = code[plan.index + 1]
            assertEquals("$version: the hook follows the read", hook, call.callee())
            assertEquals(Opcode.INVOKE_STATIC, call.opcode)
            call as FiveRegisterInstruction
            assertEquals(listOf(plan.config, plan.flag), listOf(call.registerC, call.registerD))
            // The config holds the IDs but not the host name. The tapped notice is p1.
            val notice = stock.implementation!!.registerCount - 7 + 1
            val copied = stock.implementation!!.instructions.take(plan.index).single {
                it.opcode == Opcode.MOVE_OBJECT_FROM16 && (it as TwoRegisterInstruction).registerB == notice
            } as TwoRegisterInstruction
            assertEquals(3, call.registerCount)
            assertEquals("$version: the notice whose user was tapped", copied.registerA, call.registerE)
            val result = code[plan.index + 2]
            assertEquals(Opcode.MOVE_RESULT, result.opcode)
            assertEquals(plan.flag, (result as OneRegisterInstruction).registerA)

            val stockCode = stock.implementation!!.instructions.toList()
            assertEquals("$version: nothing else changed",
                stockCode.map { it.opcode.kind() },
                (code.take(plan.index + 1) + code.drop(plan.index + 3)).map { it.opcode.kind() })
            assertEquals("$version: one hook", 1, code.count { it.callee() == hook })
            // ART's typing finds nothing new: the hook takes what the registers hold there.
            val patchedProblems = BridgeTypeFlow.check(method)
            assertEquals("$version: the hook's registers", emptyList<BridgeTypeFlow.Problem>(),
                patchedProblems.filter { it.index in plan.index + 1..plan.index + 2 })
            assertEquals("$version: TikTok's own code reads the same",
                BridgeTypeFlow.check(stock).map { it.message }, patchedProblems.map { it.message })
        }
    }

    @Test
    fun `an open that no longer reads the switch, or writes over its config, fails by name`() {
        val noRead = inboxOpen(
            ImmutableInstruction22x(Opcode.MOVE_OBJECT_FROM16, 3, 13),
            ImmutableInstruction10x(Opcode.RETURN_VOID),
        )
        assertTrue(assertThrows(PatchException::class.java) { planInboxHandover(noRead) }.message!!
            .contains("no longer reads its handover switch"))

        val overwritten = inboxOpen(
            ImmutableInstruction22x(Opcode.MOVE_OBJECT_FROM16, 3, 13),
            ImmutableInstruction22x(Opcode.MOVE_OBJECT_FROM16, 3, 10),
            switchRead(flag = 2, from = 0),
            ImmutableInstruction10x(Opcode.RETURN_VOID),
        )
        assertTrue(assertThrows(PatchException::class.java) { planInboxHandover(overwritten) }.message!!
            .contains("writes something else over its config"))

        val lostNotice = inboxOpen(
            ImmutableInstruction22x(Opcode.MOVE_OBJECT_FROM16, 9, 11),
            ImmutableInstruction22x(Opcode.MOVE_OBJECT_FROM16, 3, 13),
            switchRead(flag = 9, from = 0),
            ImmutableInstruction10x(Opcode.RETURN_VOID),
        )
        assertTrue(assertThrows(PatchException::class.java) { planInboxHandover(lostNotice) }.message!!
            .contains("writes something else over its notice"))

        val fine = inboxOpen(
            ImmutableInstruction22x(Opcode.MOVE_OBJECT_FROM16, 9, 11),
            ImmutableInstruction22x(Opcode.MOVE_OBJECT_FROM16, 3, 13),
            switchRead(flag = 2, from = 0),
            ImmutableInstruction10x(Opcode.RETURN_VOID),
        )
        val plan = planInboxHandover(fine)
        assertEquals(listOf(2, 2, 3, 9), listOf(plan.index, plan.flag, plan.config, plan.notice))

        // 48.4.2: a null config's register first carries the row's view (p4) into the builder.
        val builder = ImmutableMethodReference("LX/Inbox;", "build", listOf(INBOX_LIVE_NOTICE, "I", "Landroid/view/View;"), ENTER_ROOM_CONFIG)
        val viaView = inboxOpen(
            ImmutableInstruction22x(Opcode.MOVE_OBJECT_FROM16, 9, 11),
            ImmutableInstruction22x(Opcode.MOVE_OBJECT_FROM16, 3, 13),
            ImmutableInstruction22x(Opcode.MOVE_OBJECT_FROM16, 3, 14),
            ImmutableInstruction35c(Opcode.INVOKE_STATIC, 3, 9, 12, 3, 0, 0, builder),
            ImmutableInstruction11x(Opcode.MOVE_RESULT_OBJECT, 3),
            switchRead(flag = 2, from = 0),
            ImmutableInstruction10x(Opcode.RETURN_VOID),
        )
        assertEquals(listOf(5, 2, 3, 9), planInboxHandover(viaView).let { listOf(it.index, it.flag, it.config, it.notice) })
        // The view kept in that register past the builder is still something else over the config.
        val viewKept = inboxOpen(
            ImmutableInstruction22x(Opcode.MOVE_OBJECT_FROM16, 9, 11),
            ImmutableInstruction22x(Opcode.MOVE_OBJECT_FROM16, 3, 13),
            ImmutableInstruction22x(Opcode.MOVE_OBJECT_FROM16, 3, 14),
            ImmutableInstruction35c(Opcode.INVOKE_STATIC, 3, 9, 12, 3, 0, 0, builder),
            switchRead(flag = 2, from = 0),
            ImmutableInstruction10x(Opcode.RETURN_VOID),
        )
        assertTrue(assertThrows(PatchException::class.java) { planInboxHandover(viewKept) }.message!!
            .contains("writes something else over its config"))
    }

    /** A stand-in open of the real shape: 17 registers, the last 7 its parameters (p3 is v13). */
    private fun inboxOpen(vararg code: Instruction): Method = ImmutableMethod(
        "LX/Inbox;", "open",
        listOf("Landroid/content/Context;", INBOX_LIVE_NOTICE, "I", ENTER_ROOM_CONFIG, "Landroid/view/View;", "J")
            .map { ImmutableMethodParameter(it, null, null) },
        "V", AccessFlags.PUBLIC.value or AccessFlags.STATIC.value, emptySet(), emptySet(),
        ImmutableMethodImplementation(17, code.toList(), emptyList(), emptyList()),
    )

    private fun switchRead(flag: Int, from: Int) = ImmutableInstruction22c(
        Opcode.IGET_BOOLEAN, flag, from,
        ImmutableFieldReference(LIVE_HANDOVER_CONFIG, INBOX_HANDOVER_SWITCH, "Z"),
    )

    private fun onlyInboxOpen(apk: java.io.File, version: String): Method {
        val taken = classesOf(apk).flatMap { classDef ->
            classDef.methods.filter { InboxLiveOpenFingerprint.takes(it, classDef) }.map { classDef.type to it }
        }
        assertEquals("$version: the Inbox LIVE open fingerprint takes ${taken.map { "${it.first}->${it.second.name}" }}",
            1, taken.size)
        return taken.single().second
    }

    private fun Instruction.callee(): String? = getReference<MethodReference>()?.let {
        "${it.definingClass}->${it.name}(${it.parameterTypes.joinToString("")})${it.returnType}"
    }

    private fun address(code: List<Instruction>, index: Int) = code.take(index).sumOf { it.codeUnits }

    /** Every code address a branch or goto in the method lands on. */
    private fun Method.branchLandings(): Set<Int> {
        val code = implementation!!.instructions.toList()
        return code.indices.mapNotNull { index ->
            val instruction = code[index]
            if (instruction !is OffsetInstruction || instruction.opcode == Opcode.FILL_ARRAY_DATA) null
            else address(code, index) + instruction.codeOffset
        }.toSet()
    }

    /** A widened goto reads as a goto. */
    private fun Opcode.kind() = when (this) {
        Opcode.GOTO_16, Opcode.GOTO_32 -> Opcode.GOTO
        else -> this
    }
}

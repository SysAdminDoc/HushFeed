/*
 * Copyright 2026 Hushfeed contributors
 * https://github.com/SysAdminDoc/hushfeed
 */
package app.morphe.patches.tiktok.privacy

import app.morphe.Fixtures
import app.morphe.patcher.util.proxy.mutableTypes.MutableMethod
import app.morphe.takes
import app.morphe.util.getReference
import com.android.tools.smali.dexlib2.Opcode
import com.android.tools.smali.dexlib2.iface.instruction.FiveRegisterInstruction
import com.android.tools.smali.dexlib2.iface.instruction.TwoRegisterInstruction
import com.android.tools.smali.dexlib2.iface.reference.FieldReference
import com.android.tools.smali.dexlib2.iface.reference.MethodReference
import org.junit.Assert.assertEquals
import org.junit.Test

class ProfileViewHistoryAnchorsTest {
    @Test
    fun onlyTheDisplayedRowAndItsVisitDateReachTheFilter() {
        Fixtures.forEachDeclared { apk ->
            val container = Fixtures.dexContainer(apk)
            val classes = container.dexEntryNames.asSequence()
                .flatMap { container.getEntry(it)!!.dexFile.classes.asSequence() }
                .filter { it.type == PROFILE_VIEWER_CELL || it.type == PROFILE_VIEWER_INFO }
                .associateBy { it.type }
            val cell = classes.getValue(PROFILE_VIEWER_CELL)
            val method = MutableMethod(cell.methods.single { ViewerCellBindFingerprint.takes(it, cell) })
            val body = method.implementation!!
            val original = body.instructions.map { it.opcode }

            method.hookProfileViewHistory(classes.getValue(PROFILE_VIEWER_INFO))
            val code = body.instructions.toList()
            val call = code.indices.single {
                code[it].getReference<MethodReference>()?.definingClass ==
                    "Lapp/morphe/extension/tiktok/privacy/ProfileViewHistory;"
            }
            assertEquals("bind", code[call].getReference<MethodReference>()?.name)
            val args = code[call] as FiveRegisterInstruction
            val item = code.take(call).single { it.getReference<FieldReference>()?.name == "itemView" }
            val time = code[call - 1]
            assertEquals(Opcode.IGET_WIDE, time.opcode)
            assertEquals("$PROFILE_VIEWER_INFO->lastViewTime:J", time.getReference<FieldReference>().toString())
            assertEquals(3, args.registerCount)
            assertEquals((item as TwoRegisterInstruction).registerA, args.registerC)
            assertEquals((time as TwoRegisterInstruction).registerA, args.registerD)
            assertEquals(args.registerD + 1, args.registerE)
            assertEquals(original, code.drop(call + 1).map { it.opcode })
        }
    }
}

/*
 * Copyright 2026 Hushfeed contributors
 * https://github.com/SysAdminDoc/hushfeed
 */
package app.morphe.patches.tiktok.interaction.sharesheet

import app.morphe.Fixtures
import app.morphe.patcher.util.proxy.mutableTypes.MutableMethod
import app.morphe.util.getReference
import com.android.tools.smali.dexlib2.AccessFlags
import com.android.tools.smali.dexlib2.Opcode
import com.android.tools.smali.dexlib2.Opcodes
import com.android.tools.smali.dexlib2.iface.instruction.RegisterRangeInstruction
import com.android.tools.smali.dexlib2.iface.reference.MethodReference
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Test

/** The bar above the share panel's rows (#784): both of TikTok's hand over their view as it's made. */
class ShareTopBarAnchorsTest {
    @Test
    fun `both bars hand over their view first`() {
        Fixtures.forEachDeclared { apk ->
            val dex = Fixtures.dexContainer(apk, Opcodes.getDefault())
            val bars = dex.dexEntryNames.flatMap { dex.getEntry(it)!!.dexFile.classes }.filter { it.type in SHARE_TOP_BARS }
            assertEquals(SHARE_TOP_BARS.toSet(), bars.map { it.type }.toSet())
            for (bar in bars) {
                val native = bar.methods.single { it.isTopBarCreated() }
                assertFalse(AccessFlags.STATIC.isSet(native.accessFlags))
                val hooked = MutableMethod(native)
                hooked.handOverTopBar()
                val first = hooked.implementation!!.instructions.first()
                assertEquals(Opcode.INVOKE_STATIC_RANGE, first.opcode)
                assertEquals("bar", first.getReference<MethodReference>()!!.name)
                assertEquals(hooked.implementation!!.registerCount - 1, (first as RegisterRangeInstruction).startRegister)
                assertEquals(1, first.registerCount)
            }
        }
    }

    @Test
    fun `the sheet hands over its layout first`() {
        Fixtures.forEachDeclared { apk ->
            val dex = Fixtures.dexContainer(apk, Opcodes.getDefault())
            val sheet = dex.dexEntryNames.flatMap { dex.getEntry(it)!!.dexFile.classes }.single { it.type == SHARE_PANEL }
            val native = sheet.methods.single { it.isSharePanelCreated() }
            assertFalse(AccessFlags.STATIC.isSet(native.accessFlags))
            val hooked = MutableMethod(native)
            hooked.handOverPanel()
            val first = hooked.implementation!!.instructions.first()
            assertEquals("panel", first.getReference<MethodReference>()!!.name)
            // The view, with the bundle after it.
            assertEquals(hooked.implementation!!.registerCount - 2, (first as RegisterRangeInstruction).startRegister)
        }
    }
}

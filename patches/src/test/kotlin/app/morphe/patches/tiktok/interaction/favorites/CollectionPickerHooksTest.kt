/*
 * Copyright 2026 Hushfeed contributors
 * https://github.com/SysAdminDoc/hushfeed
 */
package app.morphe.patches.tiktok.interaction.favorites

import app.morphe.Fixtures
import app.morphe.patcher.util.proxy.mutableTypes.MutableMethod
import app.morphe.takes
import app.morphe.util.getReference
import com.android.tools.smali.dexlib2.Opcode
import com.android.tools.smali.dexlib2.Opcodes
import com.android.tools.smali.dexlib2.builder.BuilderOffsetInstruction
import com.android.tools.smali.dexlib2.iface.Method
import com.android.tools.smali.dexlib2.iface.instruction.OneRegisterInstruction
import com.android.tools.smali.dexlib2.iface.instruction.RegisterRangeInstruction
import com.android.tools.smali.dexlib2.iface.reference.MethodReference
import com.android.tools.smali.dexlib2.iface.reference.StringReference
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class CollectionPickerHooksTest {
    /** #783: the create row on Profile > Favorites > Collections, which the sheet's hooks never saw. */
    @Test fun theProfileListAsksBeforeItAddsItsCreateRow() {
        Fixtures.forEachDeclared { apk ->
            val container = Fixtures.dexContainer(apk, Opcodes.getDefault())
            val fills = container.dexEntryNames.flatMap { entry ->
                container.getEntry(entry)!!.dexFile.classes.flatMap { type ->
                    type.methods.filter { it.createRowCheck() != null }
                }
            }
            assertEquals("${apk.name}: ${fills.map { "${it.definingClass}->${it.name}" }}", 1, fills.size)
            val stock = fills.single()
            assertEquals("${apk.name}: the fingerprint's own checks", "Ljava/lang/Object;", stock.returnType)
            assertTrue("${apk.name}: the fingerprint's string is gone", stock.implementation!!.instructions.any {
                it.getReference<StringReference>()?.string == "personal_homepage"
            })
            val asked = stock.createRowCheck()!!
            val hooked = MutableMethod(stock)
            hooked.hookCreateRow()
            val before = stock.implementation!!.instructions.toList()
            val code = hooked.implementation!!.instructions
            val hook = code[asked + 2].getReference<MethodReference>()!!
            assertEquals("createRow", hook.name)
            assertEquals(listOf("I"), hook.parameterTypes.map { it.toString() })
            val answer = (before[asked + 1] as OneRegisterInstruction).registerA
            assertEquals(answer, (code[asked + 2] as RegisterRangeInstruction).startRegister)
            assertEquals(answer, (code[asked + 3] as OneRegisterInstruction).registerA)
            assertEquals("the check reads the new answer", Opcode.IF_EQZ, code[asked + 4].opcode)
            assertEquals(answer, (code[asked + 4] as OneRegisterInstruction).registerA)
            // A jump onto the check would skip the hook.
            assertTrue("${apk.name}: something jumps onto the check", code.none {
                (it as? BuilderOffsetInstruction)?.target?.location?.index == asked + 4
            })
            assertEquals(1, code.count { it.getReference<MethodReference>()?.name == "createRow" })
        }
    }

    @Test fun theQuickListAndCreateButtonUseTheNativeSheet() {
        Fixtures.forEachDeclared { apk ->
            val container = Fixtures.dexContainer(apk, Opcodes.getDefault())
            val popups = mutableListOf<Method>()
            val sheets = mutableListOf<Method>()
            for (entry in container.dexEntryNames) {
                for (type in container.getEntry(entry)!!.dexFile.classes) {
                    for (method in type.methods) {
                        if (method.name == "accept" && method.isQuickFavoritePanelShow()) popups += method
                        if (type.type == CHOOSE_COLLECTION_SHEET &&
                            ChooseCollectionSheetViewCreatedFingerprint.takes(method, type)
                        ) sheets += method
                    }
                }
            }
            val popup = MutableMethod(popups.single())
            val sheet = MutableMethod(sheets.single())
            hookCollectionPicker(popup, sheet)
            val calls = popup.implementation!!.instructions.mapNotNull { it.getReference<MethodReference>() }
            val own = calls.filter { it.definingClass.endsWith("/CollectionPicker;") }
            assertEquals(listOf("orderQuick", "count", "openAll", "moreAt"), own.map { it.name })
            val open = calls.indexOf(own[2])
            assertTrue(calls.drop(open + 1).takeWhile { it.name != "setOnDismissListener" }.any {
                it.definingClass == "Lkotlin/jvm/functions/Function0;" && it.name == "invoke"
            })
            assertEquals(1, sheet.implementation!!.instructions.count {
                it.getReference<MethodReference>()?.name == "hideCreate"
            })
        }
    }
}

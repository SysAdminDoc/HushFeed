/*
 * Copyright 2026 Hushfeed contributors
 * https://github.com/SysAdminDoc/hushfeed
 */
package app.morphe.patches.tiktok.interaction.favorites

import app.morphe.Fixtures
import app.morphe.patcher.util.proxy.mutableTypes.MutableMethod
import app.morphe.takes
import app.morphe.util.getReference
import com.android.tools.smali.dexlib2.Opcodes
import com.android.tools.smali.dexlib2.iface.Method
import com.android.tools.smali.dexlib2.iface.reference.MethodReference
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class CollectionPickerHooksTest {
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

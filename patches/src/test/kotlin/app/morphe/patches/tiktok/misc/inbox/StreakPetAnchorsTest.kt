/*
 * Copyright 2026 Hushfeed contributors
 * https://github.com/SysAdminDoc/hushfeed
 */
package app.morphe.patches.tiktok.misc.inbox

import app.morphe.Fixtures
import app.morphe.patcher.Fingerprint
import app.morphe.patcher.util.proxy.mutableTypes.MutableMethod
import app.morphe.takes
import app.morphe.util.getReference
import com.android.tools.smali.dexlib2.AccessFlags
import com.android.tools.smali.dexlib2.iface.instruction.FiveRegisterInstruction
import com.android.tools.smali.dexlib2.iface.instruction.Instruction
import com.android.tools.smali.dexlib2.iface.instruction.RegisterRangeInstruction
import com.android.tools.smali.dexlib2.iface.reference.FieldReference
import com.android.tools.smali.dexlib2.iface.reference.MethodReference
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class StreakPetAnchorsTest {
    @Test fun `pet controls bind only the widget and the + panel's native shortcut type`() {
        Fixtures.forEachDeclared { apk ->
            val version = Fixtures.versionOf(apk)
            val dex = Fixtures.dexContainer(apk)
            val classes = dex.dexEntryNames.asSequence()
                .flatMap { dex.getEntry(it)!!.dexFile.classes.asSequence() }
                .filter { it.type.startsWith("Lcom/ss/android/ugc/aweme/im/") }
                .associateBy { it.type }

            fun bind(fingerprint: Fingerprint): MutableMethod {
                val methods = classes.values.flatMap { owner ->
                    owner.methods.filter { fingerprint.takes(it, owner) }
                }
                assertEquals("$version $fingerprint", 1, methods.size)
                return MutableMethod(methods.single())
            }

            fun verifyType(code: List<Instruction>, type: String, model: String, field: String) {
                val owner = classes.getValue(type)
                assertTrue(owner.staticFields.any { it.name == "STREAK_PET" && it.type == type })
                assertTrue(owner.methods.any { it.name == "getValue" && it.returnType == "I" && it.parameterTypes.isEmpty() })
                assertTrue(classes.getValue(model).instanceFields.any {
                    it.name == "type" && it.type == field && AccessFlags.PUBLIC.isSet(it.accessFlags)
                })
                assertTrue(code.any { it.getReference<FieldReference>()?.toString() == "$type->STREAK_PET:$type" })
                assertTrue(code.any { it.getReference<MethodReference>()?.toString() == "$type->getValue()I" })
                assertTrue(code.any { it.getReference<FieldReference>()?.toString() == "$model->type:$field" })
            }

            val widget = bind(PetWidgetFingerprint)
            widget.hidePetWidget()
            val first = widget.implementation!!.instructions.first() as RegisterRangeInstruction
            assertEquals("onWidgetCreated", first.getReference<MethodReference>()!!.name)
            assertEquals(widget.implementation!!.registerCount - 1, first.startRegister)

            // The chat action bar's pet button went with the bar on 48.4.2: nothing but the
            // ActionBarButtonConf model itself (and a class preload list) names it anymore. A build
            // that maps the model to cells again needs that button hidden once more.
            val conf = "Lcom/ss/android/ugc/aweme/im/chatroom/api/actionbar/ActionBarButtonConf;"
            val readers = classes.values.filter { owner ->
                owner.type != conf && owner.methods.any { method ->
                    method.implementation?.instructions?.any {
                        it.getReference<FieldReference>()?.definingClass == conf ||
                            it.getReference<MethodReference>()?.let { ref -> ref.definingClass == conf && ref.name != "<init>" } == true
                    } == true
                }
            }.map { it.type }
            assertEquals("$version reads the action bar's buttons again", emptyList<String>(), readers)

            val page = bind(PetPageFingerprint)
            page.filterPetShortcut()
            val code = page.implementation!!.instructions
            verifyType(
                code, "Lcom/ss/android/ugc/aweme/im/pluspanel/api/PlusPanelItemType;",
                "Lcom/ss/android/ugc/aweme/im/strategy/businessconfig/PlusPanelItemState;", "I",
            )
            val call = code.single { it.getReference<MethodReference>()?.name == "addShortcut" } as FiveRegisterInstruction
            assertEquals("list, cell, original item's type and pet type",
                listOf(2, 8, 9, 0), listOf(call.registerC, call.registerD, call.registerE, call.registerF))
            assertEquals(0, code.count { it.getReference<MethodReference>()?.name == "add" })
        }
    }
}

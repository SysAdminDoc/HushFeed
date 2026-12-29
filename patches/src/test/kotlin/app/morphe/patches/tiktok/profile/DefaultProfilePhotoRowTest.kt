/*
 * Copyright 2026 Hushfeed contributors
 * https://github.com/SysAdminDoc/hushfeed
 */
package app.morphe.patches.tiktok.profile

import app.morphe.BridgeTypeFlow
import app.morphe.Fixtures
import app.morphe.patcher.util.proxy.mutableTypes.MutableClass
import app.morphe.patches.tiktok.profile.ProfileFixtures.classes
import app.morphe.takes
import com.android.tools.smali.dexlib2.Opcode
import com.android.tools.smali.dexlib2.iface.ClassDef
import com.android.tools.smali.dexlib2.iface.Method
import com.android.tools.smali.dexlib2.iface.instruction.FiveRegisterInstruction
import com.android.tools.smali.dexlib2.iface.instruction.Instruction
import com.android.tools.smali.dexlib2.iface.instruction.NarrowLiteralInstruction
import com.android.tools.smali.dexlib2.iface.instruction.OffsetInstruction
import com.android.tools.smali.dexlib2.iface.instruction.OneRegisterInstruction
import com.android.tools.smali.dexlib2.iface.instruction.ReferenceInstruction
import com.android.tools.smali.dexlib2.iface.instruction.RegisterRangeInstruction
import com.android.tools.smali.dexlib2.iface.instruction.TwoRegisterInstruction
import com.android.tools.smali.dexlib2.iface.reference.FieldReference
import com.android.tools.smali.dexlib2.iface.reference.MethodReference
import com.android.tools.smali.dexlib2.iface.reference.TypeReference
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertSame
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Use default photo in Change photo (#815), held to each declared build: TikTok's photo upload
 * helper and its crop step are found once, the request code handed to the crop is the default
 * scene's gallery pick, and each Change photo sheet that reads the helper gets a row built like
 * its own rows, in straight-line smali, with the helper handed to the extension as the sheet
 * reads it.
 */
class DefaultProfilePhotoRowTest {
    private companion object {
        const val PROFILE_EDIT = "Lcom/ss/android/ugc/profile/business/ur/ui/ProfileEditFragment;"
        const val LISTENER = "Landroid/view/View\$OnClickListener;"
    }

    private fun crop(classes: Map<String, ClassDef>): Method {
        val crops = classes.values.flatMap { owner -> owner.methods.filter { AvatarPickedFingerprint.takes(it, owner) } }
        assertEquals("crop steps: ${crops.map { "${it.definingClass}->${it.name}" }}", 1, crops.size)
        return crops.single()
    }

    private fun called(instruction: Instruction) = (instruction as? ReferenceInstruction)?.reference as? MethodReference

    private fun registers(instruction: Instruction) = (instruction as FiveRegisterInstruction).let {
        listOf(it.registerC, it.registerD, it.registerE, it.registerF, it.registerG).take(it.registerCount)
    }

    private fun extension(instruction: Instruction, name: String) = instruction.opcode.let {
        it == Opcode.INVOKE_STATIC || it == Opcode.INVOKE_STATIC_RANGE
    } && called(instruction)?.let { it.definingClass == DEFAULT_PHOTO_EXTENSION && it.name == name } == true

    private fun kind(instruction: Instruction) = when (instruction.opcode) {
        Opcode.GOTO_16, Opcode.GOTO_32 -> Opcode.GOTO
        else -> instruction.opcode
    }

    /** The code a scene's gallery pick comes back with, when the scene is the default one (0). */
    private fun Method.defaultSceneCode(): Int? {
        val code = implementation?.instructions?.toList() ?: return null
        val first = code.firstOrNull() as? OffsetInstruction ?: return null
        if (first.opcode != Opcode.IF_EQZ) return null
        val addresses = code.runningFold(0) { at, instruction -> at + instruction.codeUnits }
        val target = addresses.indexOf(first.codeOffset)
        val load = code.getOrNull(target) as? NarrowLiteralInstruction ?: return null
        return load.narrowLiteral.takeIf { code.getOrNull(target + 1)?.opcode == Opcode.RETURN }
    }

    @Test fun `the crop step is found once and gets the default scene's gallery pick code`() {
        Fixtures.forEachDeclared { apk ->
            val classes = classes(apk)
            val crop = crop(classes)
            val code = galleryRequestCode(crop)
            val helper = classes.getValue(crop.definingClass)
            val sceneCodes = helper.methods.filter {
                it.returnType == "I" && it.parameterTypes.map(CharSequence::toString) == listOf("I")
            }.mapNotNull { it.defaultSceneCode() }
            assertTrue("$code is the default scene's gallery pick code, among $sceneCodes", code in sceneCodes)
        }
    }

    @Test fun `each Change photo sheet gets a Use default photo row built like its own`() {
        Fixtures.forEachDeclared { apk ->
            val classes = classes(apk)
            val helper = crop(classes).definingClass
            val sheets = classes.values.flatMap { owner ->
                owner.methods.filter { ChangePhotoSheetFingerprint.takes(it, owner) }.map { owner to it }
            }
            val planned = mutableListOf<String>()
            for ((owner, found) in sheets) {
                val method = MutableClass(owner).methods.single {
                    it.name == found.name && it.parameterTypes.map(CharSequence::toString) ==
                        found.parameterTypes.map(CharSequence::toString)
                }
                val stock = method.implementation!!.instructions.toList()
                val site = planChangePhotoSheet(method, helper) { classes[it] }
                if (site == null) {
                    assertTrue("${owner.type}->${found.name} reads no upload helper", stock.none {
                        it.opcode == Opcode.IGET_OBJECT && (it as ReferenceInstruction).reference.let { field ->
                            (field as FieldReference).type == helper
                        }
                    })
                    continue
                }
                planned += owner.type
                val before = BridgeTypeFlow.check(method).map { it.message }

                assertEquals("the helper read", helper, (stock[site.helperRead] as ReferenceInstruction).reference.let {
                    (it as FieldReference).type
                })
                assertEquals(site.helperRegister, (stock[site.helperRead] as TwoRegisterInstruction).registerA)
                val rows = stock[site.rowsCall]
                assertEquals("the builder gets the rows array", "[${site.rowType}",
                    called(rows)!!.parameterTypes.single().toString())
                assertEquals(site.rowsRegister, registers(rows)[1])
                assertEquals("TikTok's own row title field", "Ljava/lang/String;", site.titleField.type)
                assertEquals("the click listener TuxActionSheet runs", LISTENER, site.tapField.type)
                assertTrue("a stock row's icon is the fallback", stock.indices.any { index ->
                    index > 0 && called(stock[index]) == site.iconSetter &&
                        (stock[index - 1] as? NarrowLiteralInstruction)?.narrowLiteral == site.fallbackIcon
                })

                method.addDefaultPhotoRow(site)
                val code = method.implementation!!.instructions.toList()

                val handOff = code[site.helperRead + 1]
                assertTrue("the helper goes to the extension right after the read", extension(handOff, "rememberHelper"))
                assertEquals(site.helperRegister, (handOff as RegisterRangeInstruction).startRegister)
                assertEquals(1, handOff.registerCount)
                assertSame("the sheet's own code follows the hand-off", stock[site.helperRead + 1], code[site.helperRead + 2])

                val at = site.rowsCall + 1
                val added = code.subList(at, at + 15)
                val row = (added[0] as OneRegisterInstruction).registerA
                val value = (added[2] as OneRegisterInstruction).registerA
                assertNotEquals(site.rowsRegister, row)
                assertNotEquals(site.rowsRegister, value)
                assertNotEquals(row, value)
                assertEquals(
                    listOf(
                        Opcode.NEW_INSTANCE, Opcode.INVOKE_DIRECT, Opcode.CONST, Opcode.INVOKE_STATIC, Opcode.MOVE_RESULT,
                        Opcode.INVOKE_VIRTUAL, Opcode.INVOKE_STATIC, Opcode.MOVE_RESULT_OBJECT, Opcode.IPUT_OBJECT,
                        Opcode.INVOKE_STATIC, Opcode.MOVE_RESULT_OBJECT, Opcode.IPUT_OBJECT, Opcode.INVOKE_STATIC,
                        Opcode.MOVE_RESULT_OBJECT, Opcode.CHECK_CAST,
                    ),
                    added.map { it.opcode },
                )
                assertEquals(site.rowType, ((added[0] as ReferenceInstruction).reference as TypeReference).type)
                assertEquals(site.rowConstructor, called(added[1]))
                assertEquals(site.fallbackIcon, (added[2] as NarrowLiteralInstruction).narrowLiteral)
                assertTrue(extension(added[3], "rowIcon"))
                assertEquals(site.iconSetter, called(added[5]))
                assertEquals(listOf(row, value), registers(added[5]))
                assertTrue(extension(added[6], "rowTitle"))
                assertEquals(site.titleField, (added[8] as ReferenceInstruction).reference)
                assertTrue(extension(added[9], "rowTap"))
                assertEquals(site.tapField, (added[11] as ReferenceInstruction).reference)
                assertTrue("the extension decides whether the row goes on", extension(added[12], "withRow"))
                assertEquals(listOf(site.rowsRegister, row), registers(added[12]))
                assertEquals(site.rowsRegister, (added[13] as OneRegisterInstruction).registerA)
                assertEquals("[${site.rowType}", ((added[14] as ReferenceInstruction).reference as TypeReference).type)
                assertSame("the rows call follows, unchanged", rows, code[at + 15])
                assertTrue("straight-line: nothing branches in or out", added.none { it is OffsetInstruction })

                val kept = (code.take(site.helperRead + 1) + code.subList(site.helperRead + 2, at) + code.drop(at + 15))
                assertEquals("nothing else moves", stock.filter { it.opcode != Opcode.NOP }.map(::kind),
                    kept.filter { it.opcode != Opcode.NOP }.map(::kind))
                assertEquals("the row adds no type problem", before, BridgeTypeFlow.check(method).map { it.message })
            }
            assertTrue("Edit profile's own Change photo sheet got the row: $planned", PROFILE_EDIT in planned)
        }
    }
}

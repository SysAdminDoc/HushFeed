/*
 * Copyright 2026 Hushfeed contributors
 * https://github.com/SysAdminDoc/hushfeed
 */
package app.morphe.patches.tiktok.misc.comment

import app.morphe.Fixtures
import app.morphe.patcher.patch.PatchException
import app.morphe.patcher.util.proxy.mutableTypes.MutableMethod
import app.morphe.takes
import app.morphe.util.getReference
import com.android.tools.smali.dexlib2.AccessFlags
import com.android.tools.smali.dexlib2.Opcode
import com.android.tools.smali.dexlib2.Opcodes
import com.android.tools.smali.dexlib2.iface.ClassDef
import com.android.tools.smali.dexlib2.iface.instruction.FiveRegisterInstruction
import com.android.tools.smali.dexlib2.iface.instruction.Instruction
import com.android.tools.smali.dexlib2.iface.instruction.NarrowLiteralInstruction
import com.android.tools.smali.dexlib2.iface.instruction.OneRegisterInstruction
import com.android.tools.smali.dexlib2.iface.instruction.ReferenceInstruction
import com.android.tools.smali.dexlib2.iface.instruction.RegisterRangeInstruction
import com.android.tools.smali.dexlib2.iface.reference.FieldReference
import com.android.tools.smali.dexlib2.iface.reference.MethodReference
import com.android.tools.smali.dexlib2.iface.reference.StringReference
import com.android.tools.smali.dexlib2.immutable.ImmutableMethod
import com.android.tools.smali.dexlib2.immutable.ImmutableMethodImplementation
import com.android.tools.smali.dexlib2.immutable.ImmutableMethodParameter
import com.android.tools.smali.dexlib2.immutable.instruction.ImmutableInstruction10x
import com.android.tools.smali.dexlib2.immutable.instruction.ImmutableInstruction21c
import com.android.tools.smali.dexlib2.immutable.reference.ImmutableTypeReference
import java.io.File
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Test

private const val STICKER_SET_CREATOR_INFO = "Lcom/ss/android/ugc/aweme/im/sticker/api/model/StickerSetCreatorInfo;"

/** StickerSetCreatorInfo's Gson field for the creator's account, read by the extension. */
private const val CREATOR_UID_FIELD = "uid"

/** StickerSets.CURATED in the extension: the setKind TikTok's own curated sets carry. */
private const val CURATED_KIND = 1

/**
 * What Hide TikTok's sticker sets (#640) rests on, held to each declared build: the sticker
 * panel's curated sets section, the StickerSetInfo fields the extension reads by name, and the
 * setKind value TikTok gives a curated set.
 */
class HideTikTokStickerSetsAnchorsTest {
    @Test
    fun `each declared build has one curated sets section and the fingerprint takes exactly it`() {
        Fixtures.forEachDeclared { apk ->
            val version = Fixtures.versionOf(apk)
            val viewModel = classesNamed(apk, setOf(STICKER_PANEL_VIEW_MODEL))[STICKER_PANEL_VIEW_MODEL]
            assertNotNull("$version: no $STICKER_PANEL_VIEW_MODEL", viewModel)
            val taken = viewModel!!.methods.filter { StickerPanelCuratedCellsFingerprint.takes(it, viewModel) }
            assertEquals("$version: sections matched ${taken.map { it.name }}", 1, taken.size)
            val section = taken.single()
            assertFalse("$version: the section is static", AccessFlags.STATIC.isSet(section.accessFlags))
            assertEquals("Ljava/util/List;", section.parameterTypes.first().toString())

            // It walks the list it's handed, one StickerSetInfo at a time, to build the cells.
            val sets = section.implementation!!.registerCount - 2
            val instructions = section.implementation!!.instructions.toList()
            assertTrue(
                "$version: the section no longer walks the list in v$sets",
                instructions.any {
                    it.getReference<MethodReference>()?.name == "iterator" && sets in registersOf(it)
                },
            )
        }
    }

    @Test
    fun `the sets carry the fields the extension reads, under their own names`() {
        Fixtures.forEachDeclared { apk ->
            val version = Fixtures.versionOf(apk)
            val classes = classesNamed(apk, setOf(STICKER_SET_INFO, STICKER_SET_CREATOR_INFO))
            val info = classes[STICKER_SET_INFO]
            assertNotNull("$version: no $STICKER_SET_INFO", info)
            val fields = info!!.fields.filterNot { AccessFlags.STATIC.isSet(it.accessFlags) }.associate { it.name to it.type }
            mapOf(
                "setId" to "Ljava/lang/Long;",
                "name" to "Ljava/lang/String;",
                "setKind" to "Ljava/lang/Integer;",
                "viewerHasAdded" to "Ljava/lang/Boolean;",
                "authorUid" to "Ljava/lang/Long;",
                "creatorUserInfo" to STICKER_SET_CREATOR_INFO,
                "tierId" to "Ljava/lang/String;",
            ).forEach { (name, type) -> assertEquals("$version: StickerSetInfo.$name", type, fields[name]) }
            val creator = classes[STICKER_SET_CREATOR_INFO]
            assertNotNull("$version: no $STICKER_SET_CREATOR_INFO", creator)
            assertEquals(
                "$version: StickerSetCreatorInfo.uid",
                "Ljava/lang/Long;",
                creator!!.fields.singleOrNull {
                    it.name == CREATOR_UID_FIELD && !AccessFlags.STATIC.isSet(it.accessFlags)
                }?.type,
            )
        }
    }

    /**
     * The section's callers and TikTok's own curated check: the enum whose CURATED a method
     * compares with StickerSetInfo.setKind builds CURATED with the kind the extension hides.
     */
    @Test
    fun `a curated set's kind is the one the extension hides and the section has callers`() {
        Fixtures.forEachDeclared { apk ->
            val version = Fixtures.versionOf(apk)
            val enums = mutableSetOf<String>()
            val byType = mutableMapOf<String, ClassDef>()
            var callers = 0
            val container = Fixtures.dexContainer(apk, Opcodes.getDefault())
            for (entry in container.dexEntryNames) {
                for (classDef in container.getEntry(entry)!!.dexFile.classes) {
                    byType[classDef.type] = classDef
                    for (method in classDef.methods) {
                        val references = method.implementation?.instructions
                            ?.mapNotNull { (it as? ReferenceInstruction)?.reference } ?: continue
                        if (references.any { it is MethodReference && it.isSectionCall() }) callers++
                        val readsKind = references.any {
                            it is FieldReference && it.definingClass == STICKER_SET_INFO && it.name == "setKind"
                        }
                        if (!readsKind) continue
                        references.filterIsInstance<FieldReference>()
                            .filter { it.name == "CURATED" && it.type == it.definingClass }
                            .forEach { enums += it.definingClass }
                    }
                }
            }
            assertTrue("$version: nothing calls the curated sets section", callers > 0)
            assertEquals("$version: curated kinds compared with setKind $enums", 1, enums.size)
            val clinit = byType[enums.single()]!!.methods.single { it.name == "<clinit>" }
            val instructions = clinit.implementation!!.instructions.toList()
            val name = instructions.indexOfFirst {
                it.opcode == Opcode.CONST_STRING && it.getReference<StringReference>()?.string == "CURATED"
            }
            assertTrue("$version: no CURATED in ${enums.single()}'s <clinit>", name >= 0)
            val init = (name until instructions.size).first {
                instructions[it].opcode == Opcode.INVOKE_DIRECT && instructions[it].getReference<MethodReference>()?.name == "<init>"
            }
            val arguments = instructions[init].getReference<MethodReference>()!!.parameterTypes.map { it.toString() }
            assertEquals("$version: CURATED's constructor", listOf("Ljava/lang/String;", "I", "I"), arguments)
            val kindRegister = registersOf(instructions[init])[3]
            val kind = (init - 1 downTo name).map { instructions[it] }.first {
                it is OneRegisterInstruction && it.registerA == kindRegister
            }
            assertTrue("$version: CURATED's kind isn't a constant", kind is NarrowLiteralInstruction)
            assertEquals("$version: CURATED's kind", CURATED_KIND, (kind as NarrowLiteralInstruction).narrowLiteral)
        }
    }

    @Test
    fun `the sets go through the extension at the entry and come back in the same register`() {
        Fixtures.forEachDeclared { apk ->
            val version = Fixtures.versionOf(apk)
            val viewModel = classesNamed(apk, setOf(STICKER_PANEL_VIEW_MODEL))[STICKER_PANEL_VIEW_MODEL]!!
            val native = viewModel.methods.single { StickerPanelCuratedCellsFingerprint.takes(it, viewModel) }
            val before = native.implementation!!.instructions.toList()
            val sets = native.implementation!!.registerCount - 2

            val hooked = MutableMethod(native)
            hooked.filterCuratedSets()
            val after = hooked.implementation!!.instructions.toList()

            assertEquals("$version: the hook", Opcode.INVOKE_STATIC_RANGE, after[0].opcode)
            val call = after[0] as RegisterRangeInstruction
            assertEquals("$version: the list's register", sets, call.startRegister)
            assertEquals(1, call.registerCount)
            val target = after[0].getReference<MethodReference>()!!
            assertEquals(STICKER_SETS_EXTENSION, target.definingClass)
            assertEquals("panelSets", target.name)
            assertEquals(listOf("Ljava/util/List;"), target.parameterTypes.map { it.toString() })
            assertEquals("Ljava/util/List;", target.returnType)
            assertEquals(Opcode.MOVE_RESULT_OBJECT, after[1].opcode)
            assertEquals(sets, (after[1] as OneRegisterInstruction).registerA)
            assertEquals(
                "$version: everything after the hook is TikTok's, in its own order",
                before.filter { it.opcode != Opcode.NOP }.map { it.opcode.kind() },
                after.drop(2).filter { it.opcode != Opcode.NOP }.map { it.opcode.kind() },
            )
        }
    }

    @Test
    fun `a list past move-result-object's reach stops the patch and leaves the method alone`() {
        val far = MutableMethod(
            ImmutableMethod(
                STICKER_PANEL_VIEW_MODEL, "curatedCells", listOf(parameter("Ljava/util/List;"), parameter("Z")),
                "Ljava/util/List;", AccessFlags.PUBLIC.value or AccessFlags.FINAL.value, null, null,
                ImmutableMethodImplementation(260, listOf(ImmutableInstruction10x(Opcode.RETURN_VOID)), null, null),
            ),
        )
        val before = far.implementation!!.instructions.toList()
        assertThrows(PatchException::class.java) { far.filterCuratedSets() }
        assertEquals(before, far.implementation!!.instructions.toList())
    }

    @Test
    fun `only the view model's instance method that casts to StickerSetInfo is the section`() {
        val cast = ImmutableInstruction21c(Opcode.CHECK_CAST, 0, ImmutableTypeReference(STICKER_SET_INFO))
        fun section(owner: String, flags: Int, body: List<Instruction>) = ImmutableMethod(
            owner, "curatedCells", listOf(parameter("Ljava/util/List;"), parameter("Z")), "Ljava/util/List;",
            flags, null, null, ImmutableMethodImplementation(4, body + ImmutableInstruction10x(Opcode.RETURN_VOID), null, null),
        )
        val final = AccessFlags.PUBLIC.value or AccessFlags.FINAL.value
        assertTrue(section(STICKER_PANEL_VIEW_MODEL, final, listOf(cast)).isCuratedSetCells())
        assertFalse(section(STICKER_PANEL_VIEW_MODEL, final or AccessFlags.STATIC.value, listOf(cast)).isCuratedSetCells())
        assertFalse(section(STICKER_PANEL_VIEW_MODEL, final, emptyList()).isCuratedSetCells())
        assertFalse(section("Lfixture/OtherViewModel;", final, listOf(cast)).isCuratedSetCells())
    }

    private fun parameter(type: String) = ImmutableMethodParameter(type, null, null)

    private fun MethodReference.isSectionCall() =
        definingClass == STICKER_PANEL_VIEW_MODEL && returnType == "Ljava/util/List;" &&
            parameterTypes.map { it.toString() } == listOf("Ljava/util/List;", "Z")

    /** The registers an invoke names, in order. */
    private fun registersOf(instruction: Instruction): List<Int> = when (instruction) {
        is RegisterRangeInstruction -> (instruction.startRegister until instruction.startRegister + instruction.registerCount).toList()
        is FiveRegisterInstruction -> listOf(
            instruction.registerC, instruction.registerD, instruction.registerE, instruction.registerF, instruction.registerG,
        ).take(instruction.registerCount)
        else -> emptyList()
    }

    /** GOTO_16 and GOTO_32 read as GOTO: an insert can push a plain goto past its reach. */
    private fun Opcode.kind(): Opcode = if (this == Opcode.GOTO_16 || this == Opcode.GOTO_32) Opcode.GOTO else this

    /** The classes of one build with these types, found by walking the dex once. */
    private fun classesNamed(apk: File, types: Set<String>): Map<String, ClassDef> {
        val found = mutableMapOf<String, ClassDef>()
        val container = Fixtures.dexContainer(apk, Opcodes.getDefault())
        for (entry in container.dexEntryNames) {
            for (classDef in container.getEntry(entry)!!.dexFile.classes) {
                if (classDef.type in types) found[classDef.type] = classDef
            }
        }
        return found
    }
}

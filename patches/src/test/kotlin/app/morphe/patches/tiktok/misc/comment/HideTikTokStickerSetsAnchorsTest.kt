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
import com.android.tools.smali.dexlib2.builder.BuilderOffsetInstruction
import com.android.tools.smali.dexlib2.iface.ClassDef
import com.android.tools.smali.dexlib2.iface.Method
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
import com.android.tools.smali.dexlib2.immutable.instruction.ImmutableInstruction11x
import com.android.tools.smali.dexlib2.immutable.instruction.ImmutableInstruction35c
import com.android.tools.smali.dexlib2.immutable.instruction.ImmutableInstruction3rc
import com.android.tools.smali.dexlib2.immutable.reference.ImmutableMethodReference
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

/** The setKind TikTok gives a curated set; every other set goes to the sticker sets section. */
private const val CURATED_KIND = 1

/**
 * What Hide TikTok's sticker sets (#640) rests on, held to each declared build: the sticker
 * panel's sets collector, which splits the account's sets between the curated sets section and the
 * sticker sets section by setKind, the StickerSetInfo fields the extension reads by name, and a
 * hook that hands the whole list over before that split. Up to 48.1.3 the patch hooked the curated
 * section alone, and on 48.3.2 TikTok's own sets come in the other half, so it never ran.
 */
class HideTikTokStickerSetsAnchorsTest {
    @Test
    fun `each declared build has one sets collector, and it splits the list it walks between both sections`() {
        Fixtures.forEachDeclared { apk ->
            val version = Fixtures.versionOf(apk)
            val collector = collectorOf(apk)
            val instructions = collector.implementation!!.instructions.toList()
            val iterator = collector.panelSetsIteratorIndex()
            assertNotNull("$version: the collector no longer walks a list before its curated check", iterator)
            val check = instructions.indexOfFirst { it.getReference<MethodReference>()?.isCuratedCheck() == true }
            val section = instructions.indexOfFirst { it.getReference<MethodReference>()?.isCuratedSectionCall() == true }
            assertTrue("$version: iterator $iterator, curated check $check, section $section", iterator!! < check && check < section)
            // The split loop adds each set to one of two lists, so a set the hook leaves out reaches neither section.
            val adds = instructions.subList(iterator, section).count {
                it.getReference<MethodReference>()?.let { call -> call.name == "add" && call.definingClass == "Ljava/util/ArrayList;" } == true
            }
            assertTrue("$version: the split loop adds to $adds lists", adds >= 2)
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
                "stickerType" to "Ljava/lang/Integer;",
                "setStatus" to "Ljava/lang/Integer;",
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
     * The split is TikTok's curated check: the enum whose CURATED a method compares with
     * StickerSetInfo.setKind builds CURATED with kind 1, so every other kind (TikTok's own sets on
     * 48.3.3 among them) goes to the sticker sets section, past where the old hook sat.
     */
    @Test
    fun `the split is by setKind against CURATED, kind 1`() {
        Fixtures.forEachDeclared { apk ->
            val version = Fixtures.versionOf(apk)
            val enums = mutableSetOf<String>()
            val byType = mutableMapOf<String, ClassDef>()
            val container = Fixtures.dexContainer(apk, Opcodes.getDefault())
            for (entry in container.dexEntryNames) {
                for (classDef in container.getEntry(entry)!!.dexFile.classes) {
                    byType[classDef.type] = classDef
                    for (method in classDef.methods) {
                        val references = method.implementation?.instructions
                            ?.mapNotNull { (it as? ReferenceInstruction)?.reference } ?: continue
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
    fun `the whole list goes through the extension right before the split loop and comes back in its register`() {
        Fixtures.forEachDeclared { apk ->
            val version = Fixtures.versionOf(apk)
            val native = collectorOf(apk)
            val before = native.implementation!!.instructions.toList()
            val index = native.panelSetsIteratorIndex()!!
            val sets = registersOf(before[index]).first()

            val hooked = MutableMethod(native)
            val landings = hooked.implementation!!.instructions
                .mapNotNull { (it as? BuilderOffsetInstruction)?.target?.location?.index }
            assertFalse("$version: something jumps to the iterator call the hook goes in front of", index in landings)
            hooked.filterPanelSets()
            val after = hooked.implementation!!.instructions.toList()

            assertEquals("$version: the hook", Opcode.INVOKE_STATIC_RANGE, after[index].opcode)
            val call = after[index] as RegisterRangeInstruction
            assertEquals("$version: the list's register", sets, call.startRegister)
            assertEquals(1, call.registerCount)
            val target = after[index].getReference<MethodReference>()!!
            assertEquals(STICKER_SETS_EXTENSION, target.definingClass)
            assertEquals("panelSets", target.name)
            assertEquals(listOf("Ljava/util/List;"), target.parameterTypes.map { it.toString() })
            assertEquals("Ljava/util/List;", target.returnType)
            assertEquals(Opcode.MOVE_RESULT_OBJECT, after[index + 1].opcode)
            assertEquals(sets, (after[index + 1] as OneRegisterInstruction).registerA)
            assertEquals("$version: the iterator call follows", "iterator", after[index + 2].getReference<MethodReference>()?.name)
            assertEquals(
                "$version: everything around the hook is TikTok's, in its own order",
                before.filter { it.opcode != Opcode.NOP }.map { it.opcode.kind() },
                (after.take(index) + after.drop(index + 2)).filter { it.opcode != Opcode.NOP }.map { it.opcode.kind() },
            )
            assertEquals(
                "$version: every jump still lands on the instruction it did",
                landings.map { if (it >= index) it + 2 else it },
                hooked.implementation!!.instructions.mapNotNull { (it as? BuilderOffsetInstruction)?.target?.location?.index },
            )
        }
    }

    @Test
    fun `a list past move-result-object's reach stops the patch and leaves the method alone`() {
        val far = MutableMethod(
            collector(
                listOf(
                    ImmutableInstruction3rc(Opcode.INVOKE_INTERFACE_RANGE, 260, 1, reference("Ljava/lang/Iterable;", "iterator", emptyList(), "Ljava/util/Iterator;")),
                    ImmutableInstruction11x(Opcode.MOVE_RESULT_OBJECT, 0),
                    ImmutableInstruction3rc(Opcode.INVOKE_STATIC_RANGE, 261, 1, CURATED_CHECK),
                    ImmutableInstruction3rc(Opcode.INVOKE_VIRTUAL_RANGE, 262, 3, SECTION),
                ),
                registers = 270,
            ),
        )
        val before = far.implementation!!.instructions.toList()
        assertThrows(PatchException::class.java) { far.filterPanelSets() }
        assertEquals(before, far.implementation!!.instructions.toList())
    }

    @Test
    fun `only a static method calling both the curated check and the curated section is the collector`() {
        val check = ImmutableInstruction35c(Opcode.INVOKE_STATIC, 1, 0, 0, 0, 0, 0, CURATED_CHECK)
        val section = ImmutableInstruction35c(Opcode.INVOKE_VIRTUAL, 3, 1, 2, 3, 0, 0, SECTION)
        assertTrue(collector(listOf(check, section)).isPanelSetsCollector())
        assertFalse(collector(listOf(check, section), static = false).isPanelSetsCollector())
        assertFalse(collector(listOf(check)).isPanelSetsCollector())
        assertFalse(collector(listOf(section)).isPanelSetsCollector())
        // A method with no walk before its check has nowhere for the hook.
        assertEquals(null, collector(listOf(check, section)).panelSetsIteratorIndex())
    }

    /** The one method of the build the fingerprint takes. */
    private fun collectorOf(apk: File): Method {
        val container = Fixtures.dexContainer(apk, Opcodes.getDefault())
        val taken = mutableListOf<Method>()
        for (entry in container.dexEntryNames) {
            for (classDef in container.getEntry(entry)!!.dexFile.classes) {
                classDef.methods.filterTo(taken) { StickerPanelSetsCollectorFingerprint.takes(it, classDef) }
            }
        }
        assertEquals("${apk.name}: collectors ${taken.map { "${it.definingClass}->${it.name}" }}", 1, taken.size)
        return taken.single()
    }

    private fun collector(body: List<Instruction>, static: Boolean = true, registers: Int = 4): Method {
        val flags = AccessFlags.PUBLIC.value or AccessFlags.FINAL.value or (if (static) AccessFlags.STATIC.value else 0)
        return ImmutableMethod(
            "Lfixture/Collector;", "emit", listOf(ImmutableMethodParameter("Ljava/lang/Object;", null, null)),
            "Ljava/lang/Object;", flags, null, null,
            ImmutableMethodImplementation(registers, body + ImmutableInstruction10x(Opcode.RETURN_VOID), null, null),
        )
    }

    private fun reference(owner: String, name: String, parameters: List<String>, returns: String) =
        ImmutableMethodReference(owner, name, parameters, returns)

    private val CURATED_CHECK = reference("Lfixture/Sets;", "isCurated", listOf(STICKER_SET_INFO), "Z")
    private val SECTION = reference(STICKER_PANEL_VIEW_MODEL, "curatedCells", listOf("Ljava/util/List;", "Z"), "Ljava/util/List;")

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

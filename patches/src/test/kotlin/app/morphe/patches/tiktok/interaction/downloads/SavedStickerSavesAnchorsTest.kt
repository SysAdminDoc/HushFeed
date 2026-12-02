package app.morphe.patches.tiktok.interaction.downloads

import app.morphe.BridgeTypeFlow
import app.morphe.Fixtures
import app.morphe.patcher.Fingerprint
import app.morphe.patcher.patch.PatchException
import app.morphe.patcher.util.proxy.mutableTypes.MutableClass
import app.morphe.patcher.util.proxy.mutableTypes.MutableMethod
import app.morphe.patches.tiktok.misc.comment.STICKER_API
import app.morphe.patches.tiktok.misc.comment.StickerApiGetterFingerprint
import app.morphe.takes
import com.android.tools.smali.dexlib2.AccessFlags
import com.android.tools.smali.dexlib2.Opcode
import com.android.tools.smali.dexlib2.Opcodes
import com.android.tools.smali.dexlib2.iface.ClassDef
import com.android.tools.smali.dexlib2.iface.instruction.ReferenceInstruction
import com.android.tools.smali.dexlib2.iface.instruction.RegisterRangeInstruction
import com.android.tools.smali.dexlib2.iface.reference.MethodReference
import com.android.tools.smali.dexlib2.immutable.ImmutableClassDef
import org.junit.Assert.assertEquals
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Save all saved stickers and Save stickers as you save them (#597): the sticker API's read of the
 * Saved list, its static getter, and the repository's add to Saved. TikTok's fixtures hold each
 * to one method, and the bridges and the hook to what the verifier takes.
 */
class SavedStickerSavesAnchorsTest {
    @Test
    fun `the add to Saved, the API getter and its saved read are one method each in every retained fixture`() {
        fixtures { apk, classes ->
            assertEquals("$apk: add to Saved", 1, taken(SavedStickerAddFingerprint, classes).size)
            assertEquals("$apk: sticker API getter", 1, taken(StickerApiGetterFingerprint, classes).size)
            val read = read(classes)
            assertEquals("$apk: the read's continuation", 5, read.read.parameterTypes.size)
            assertTrue("$apk: ${read.continuation}", classes.any { it.type == read.continuation })
        }
    }

    @Test
    fun `the added sticker reaches the extension before the repository uses it`() {
        fixtures { apk, classes ->
            val stock = taken(SavedStickerAddFingerprint, classes).single()
            val method = MutableMethod(stock)
            method.addSavedStickerHook()
            val code = method.implementation!!.instructions.toList()
            val hook = code.first()
            val target = (hook as ReferenceInstruction).reference as MethodReference
            assertEquals(apk, Opcode.INVOKE_STATIC_RANGE, hook.opcode)
            assertEquals(apk, "$SAVED_STICKER_SAVES->onAdded(Ljava/lang/Object;)V",
                "${target.definingClass}->${target.name}(${target.parameterTypes.joinToString("")})${target.returnType}")
            val registers = method.implementation!!.registerCount
            val range = hook as RegisterRangeInstruction
            assertEquals("$apk: the hook takes p1, the sticker", (registers - 1) to 1, range.startRegister to range.registerCount)
            assertEquals("$apk: the stock body follows unchanged",
                stock.implementation!!.instructions.map { it.opcode }, code.drop(1).map { it.opcode })
            assertEquals(apk, emptyList<BridgeTypeFlow.Problem>(), BridgeTypeFlow.check(method))
        }
    }

    @Test
    fun `the end of the add to Saved is one method in every retained fixture, with its sticker, id and id text`() {
        fixtures { apk, classes ->
            val ends = classes.flatMap { classDef ->
                classDef.methods.filter { SavedStickerAddEndFingerprint.takes(it, classDef) }.map { it to classDef }
            }
            assertEquals("$apk: the add's end", 1, ends.size)
            val (method, classDef) = ends.single()
            val end = savedStickerAddEnd(method, classDef)!!
            assertEquals(apk, listOf(classDef.type), listOf(end.sticker, end.id, end.textId).map { it.definingClass }.distinct())
            assertEquals(apk, listOf(SAVED_STICKER_ITEM, "J", "Ljava/lang/String;"), listOf(end.sticker, end.id, end.textId).map { it.type })
            for (field in listOf(end.sticker, end.id, end.textId)) {
                assertTrue("$apk: ${field.name} is a field of ${classDef.type}",
                    classDef.fields.any { it.name == field.name && it.type == field.type && !AccessFlags.STATIC.isSet(it.accessFlags) })
            }
        }
    }

    @Test
    fun `the add's end hands the extension its sticker, id and id text before anything else`() {
        fixtures { apk, classes ->
            val (stock, classDef) = classes.flatMap { classDef ->
                classDef.methods.filter { SavedStickerAddEndFingerprint.takes(it, classDef) }.map { it to classDef }
            }.single()
            val method = MutableMethod(stock)
            method.addSavedStickerAddEndHook(savedStickerAddEnd(stock, classDef)!!)
            val code = method.implementation!!.instructions.toList()
            assertEquals(apk, listOf(Opcode.MOVE_OBJECT_FROM16, Opcode.IGET_OBJECT, Opcode.IGET_WIDE, Opcode.IGET_OBJECT,
                Opcode.INVOKE_STATIC), code.take(5).map { it.opcode })
            val target = (code[4] as ReferenceInstruction).reference as MethodReference
            assertEquals(apk, "$SAVED_STICKER_SAVES->onAddFinished(Ljava/lang/Object;JLjava/lang/String;)V",
                "${target.definingClass}->${target.name}(${target.parameterTypes.joinToString("")})${target.returnType}")
            assertEquals("$apk: the stock body follows unchanged",
                stock.implementation!!.instructions.map { it.opcode }, code.drop(5).map { it.opcode })
            assertEquals(apk, emptyList<BridgeTypeFlow.Problem>(), BridgeTypeFlow.check(method))
        }
    }

    @Test
    fun `the bridges call what TikTok calls and pass the verifier's typing`() {
        val lines = mapOf("readSaved" to 11, "continuationType" to 2)
        val registers = mapOf("readSaved" to 13, "continuationType" to 1)
        fixtures { apk, classes ->
            val methods = classes.flatMap { classDef -> classDef.methods.map { it.signature() } }.toSet()
            val bridges = savedStickerBridges(read(classes))
            assertEquals(apk, lines.keys, bridges.map { it.name }.toSet())
            for (bridge in bridges) {
                val code = bridge.implementation!!
                assertEquals("$apk: ${bridge.name} keeps every line", lines.getValue(bridge.name), code.instructions.count())
                assertEquals("$apk: ${bridge.name} registers", registers.getValue(bridge.name), code.registerCount)
                assertEquals("$apk: ${bridge.name}", emptyList<BridgeTypeFlow.Problem>(), BridgeTypeFlow.check(bridge))
                for (reference in code.instructions.mapNotNull { (it as? ReferenceInstruction)?.reference as? MethodReference }) {
                    assertTrue("$apk: ${bridge.name} calls ${reference.signature()}", reference.signature() in methods)
                }
            }
        }
    }

    /** The shipped dex has R8's public static stubs, not the source's package-private ones. */
    @Test
    fun `the bridges replace public static stubs with their flags kept and refuse an instance stub`() {
        val publicStatic = AccessFlags.PUBLIC.value or AccessFlags.STATIC.value
        fixtures { apk, classes ->
            val read = read(classes)
            val stubs = savedStickerBridges(read) { publicStatic }
            val extension = MutableClass(savedStickerSaves(stubs))
            extension.swapSavedStickerStubs(read)
            assertEquals(apk, stubs.map { it.name }.toSet(), extension.methods.map { it.name }.toSet())
            for (bridge in extension.methods) {
                assertEquals("$apk: ${bridge.name}", publicStatic, bridge.accessFlags)
                assertTrue("$apk: ${bridge.name} is the bridge", stubs.none { stub -> stub === bridge })
            }

            val instance = savedStickerBridges(read) { name ->
                if (name == "readSaved") AccessFlags.PUBLIC.value else publicStatic
            }
            val refused = assertThrows(PatchException::class.java) {
                MutableClass(savedStickerSaves(instance)).swapSavedStickerStubs(read)
            }
            assertEquals(apk, "Downloads: the readSaved stub isn't static", refused.message)
        }
    }

    private fun savedStickerSaves(methods: List<MutableMethod>) = ImmutableClassDef(
        SAVED_STICKER_SAVES, AccessFlags.PUBLIC.value or AccessFlags.FINAL.value, "Ljava/lang/Object;",
        emptyList(), null, emptySet(), emptyList(), methods,
    )

    private fun read(classes: List<ClassDef>) = savedStickerRead(
        taken(StickerApiGetterFingerprint, classes).single(),
        classes.first { it.type == STICKER_API },
    )

    private fun taken(fingerprint: Fingerprint, classes: List<ClassDef>) =
        classes.flatMap { classDef -> classDef.methods.filter { fingerprint.takes(it, classDef) } }

    private fun MethodReference.signature() = "$definingClass->$name(${parameterTypes.joinToString("")})$returnType"

    private fun fixtures(check: (String, List<ClassDef>) -> Unit) {
        val apks = Fixtures.apks()
        assertTrue("fixtures: ${apks.map { it.name }}", apks.containsAll(Fixtures.declared()))
        apks.forEach { apk ->
            val container = Fixtures.dexContainer(apk, Opcodes.getDefault())
            check(apk.name, container.dexEntryNames.flatMap { container.getEntry(it)!!.dexFile.classes })
        }
    }
}

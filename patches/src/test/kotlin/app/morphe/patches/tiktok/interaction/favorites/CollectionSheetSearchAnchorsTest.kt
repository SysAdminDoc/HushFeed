package app.morphe.patches.tiktok.interaction.favorites

import app.morphe.Fixtures
import app.morphe.takes
import com.android.tools.smali.dexlib2.Opcode
import com.android.tools.smali.dexlib2.Opcodes
import com.android.tools.smali.dexlib2.iface.ClassDef
import com.android.tools.smali.dexlib2.iface.Method
import com.android.tools.smali.dexlib2.iface.instruction.ReferenceInstruction
import com.android.tools.smali.dexlib2.iface.reference.MethodReference
import java.io.File
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Where the collection search (#623) meets the "Add to collection" sheet, held to every declared
 * build: the sheet's own view setup, handed the sheet's root, which holds the list of collections.
 */
class CollectionSheetSearchAnchorsTest {
    @Test
    fun `the sheet's view setup is one method that gets the sheet's root, on every declared build`() {
        Fixtures.forEachDeclared { apk ->
            val classes = classesOf(apk)
            val taken = classes.values.flatMap { classDef ->
                classDef.methods.filter { ChooseCollectionSheetViewCreatedFingerprint.takes(it, classDef) }
            }
            assertEquals("${apk.name}: ${taken.map { "${it.definingClass}->${it.name}" }}", 1, taken.size)
            val setup = taken.single()
            assertTrue("${apk.name}: the sheet is no longer a Fragment", isFragment(CHOOSE_COLLECTION_SHEET, classes))
            // The root it's handed is the view the sheet made, and the setup looks its parts up in it.
            assertTrue("${apk.name}: the setup finds nothing in the view it's handed", calls(setup).any {
                it.definingClass == "Landroid/view/View;" && it.name == "findViewById"
            })
        }
        val root = File("src/main/kotlin").takeIf { it.isDirectory } ?: File("patches/src/main/kotlin")
        val patch = File(root, "app/morphe/patches/tiktok/interaction/favorites/KeepFavoritesTabPatch.kt").readText()
        assertTrue("the sheet is not handed to the search", patch.contains(
            "ChooseCollectionSheetViewCreatedFingerprint.method.addInstruction("))
        assertTrue("the hook does not pass the sheet's root", patch.contains(
            "invoke-static/range {p1 .. p1}, \$COLLECTION_SHEET_SEARCH->sheet(Landroid/view/View;)V"))
    }

    private fun calls(method: Method): List<MethodReference> =
        method.implementation!!.instructions
            .filter { it.opcode == Opcode.INVOKE_VIRTUAL || it.opcode == Opcode.INVOKE_VIRTUAL_RANGE }
            .mapNotNull { (it as ReferenceInstruction).reference as? MethodReference }

    private fun isFragment(type: String, classes: Map<String, ClassDef>): Boolean {
        var current: String? = type
        repeat(16) {
            if (current == "Landroidx/fragment/app/Fragment;") return true
            current = classes[current]?.superclass ?: return false
        }
        return false
    }

    private fun classesOf(apk: File): Map<String, ClassDef> {
        val byType = HashMap<String, ClassDef>()
        val container = Fixtures.dexContainer(apk, Opcodes.getDefault())
        for (entry in container.dexEntryNames) {
            for (classDef in container.getEntry(entry)!!.dexFile.classes) byType.putIfAbsent(classDef.type, classDef)
        }
        return byType
    }
}

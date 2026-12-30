package app.morphe.patches.tiktok.misc.commentsort

import app.morphe.Fixtures
import app.morphe.patches.tiktok.misc.navigation.branchTargets
import app.morphe.patches.tiktok.misc.translation.CommentListLoadedFingerprint
import app.morphe.takes
import com.android.tools.smali.dexlib2.AccessFlags
import com.android.tools.smali.dexlib2.Opcode
import com.android.tools.smali.dexlib2.Opcodes
import com.android.tools.smali.dexlib2.iface.ClassDef
import com.android.tools.smali.dexlib2.iface.Method
import com.android.tools.smali.dexlib2.iface.instruction.FiveRegisterInstruction
import java.io.File
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Where Comment sort controls hides menu options and orders Top pages by likes (#858), held to
 * every declared build: each row goes into the menu's array where nothing branches, the fallback
 * reads the sort and the change callback before any row is made, and the like order follows the
 * page handler's one call to the monitor, on the loader that holds one sort field.
 */
class CommentSortAnchorsTest {
    @Test
    fun `each hideable row and the fallback land where nothing branches, Top among the rows`() {
        Fixtures.forEachDeclared { apk ->
            val classes = classesOf(apk)
            val menu = taken(classes) { method, classDef -> CommentSortMenuFingerprint.takes(method, classDef) }
            val sortType = menu.currentSortType()
            val rows = menu.sortRowSites(sortType) { classes[it] }
            assertEquals(listOf(TOP_SORT, "TIME_SORT", "MEDIA_SORT", "CREATOR_SORT"), rows.map { it.sort })

            val instructions = menu.implementation!!.instructions.toList()
            val targets = menu.branchTargets()
            for (row in rows) {
                assertEquals("${row.sort} isn't stored with aput-object", Opcode.APUT_OBJECT, instructions[row.index].opcode)
                assertFalse("something branches onto the ${row.sort} row's store", row.index in targets)
            }

            val fallback = menu.sortFallbackSite(sortType) { classes[it] }
            assertFalse("something branches onto the fallback", fallback.index in targets)
            assertTrue("the fallback comes after a row is made", fallback.index < rows.minOf { it.index })
            val lambda = instructions.drop(fallback.index).first { it.opcode == Opcode.INVOKE_DIRECT } as FiveRegisterInstruction
            assertEquals("the first call after the fallback isn't a row lambda taking the sort", fallback.sortRegister, lambda.registerD)
        }
    }

    @Test
    fun `the like order follows the page handler's one monitor call, on a loader with one sort field`() {
        Fixtures.forEachDeclared { apk ->
            val classes = classesOf(apk)
            val sortType = taken(classes) { method, classDef -> CommentSortMenuFingerprint.takes(method, classDef) }.currentSortType()
            val monitor = taken(classes) { method, classDef -> CommentPageMonitorFingerprint.takes(method, classDef) }
            val page = taken(classes) { method, classDef -> CommentListLoadedFingerprint.takes(method, classDef) }
            assertEquals("the page handler isn't on the loader", monitor.definingClass, page.definingClass)

            val site = page.likeOrderSite(monitor)
            val call = page.implementation!!.instructions.toList()[site.index - 1] as FiveRegisterInstruction
            assertEquals(Opcode.INVOKE_VIRTUAL, call.opcode)
            assertEquals(call.registerC, site.loaderRegister)
            assertEquals(call.registerD, site.pageRegister)
            assertFalse("something branches onto the like order", site.index in page.branchTargets())

            val loader = classes.getValue(monitor.definingClass)
            val sortFields = loader.fields.filter { !AccessFlags.STATIC.isSet(it.accessFlags) && it.type == sortType }
            assertEquals("the loader's sort fields", 1, sortFields.size)
        }
    }

    private fun taken(classes: Map<String, ClassDef>, takes: (Method, ClassDef) -> Boolean): Method {
        val found = classes.values.flatMap { classDef -> classDef.methods.filter { takes(it, classDef) } }
        assertEquals(found.map { "${it.definingClass}->${it.name}" }.toString(), 1, found.size)
        return found.single()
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

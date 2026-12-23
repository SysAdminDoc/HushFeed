package app.morphe.patches.tiktok.misc.commenttools

import app.morphe.BridgeTypeFlow
import app.morphe.Fixtures
import app.morphe.patcher.util.proxy.mutableTypes.MutableMethod
import app.morphe.util.getReference
import com.android.tools.smali.dexlib2.Opcode
import com.android.tools.smali.dexlib2.iface.instruction.OneRegisterInstruction
import com.android.tools.smali.dexlib2.iface.instruction.RegisterRangeInstruction
import com.android.tools.smali.dexlib2.iface.reference.MethodReference
import java.io.File
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * The "First comment" label (#777). The comment row reads the comment's own flag to show the label
 * and to make room for it, and the switch answers for every one of those reads. TikTok also reads
 * it to keep one labeled comment per list and for its own event log, which draw nothing.
 */
class FirstCommentLabelHookTest {
    @Test
    fun `the comment row and its base are what draws from the flag, and every read goes through the switch`() {
        Fixtures.forEachDeclared { apk ->
            val container = Fixtures.dexContainer(apk)
            val readers = container.dexEntryNames.flatMap { entry ->
                container.getEntry(entry)!!.dexFile.classes.filter { it.type.startsWith("Lcom/ss/android/ugc/aweme/commentv2/") }.flatMap { owner ->
                    owner.methods.filter { it.firstCommentReads().isNotEmpty() }
                }
            }
            assertEquals("${apk.name}: ${readers.map { "${it.definingClass}->${it.name}" }}",
                FIRST_COMMENT_ROWS.toSet(), readers.map { it.definingClass }.toSet())
            for (reader in readers) {
                val patched = MutableMethod(reader)
                val before = BridgeTypeFlow.check(patched).map { it.message }
                patched.resolveFirstCommentLabel()()
                assertEquals(before, BridgeTypeFlow.check(patched).map { it.message })
                val code = patched.implementation!!.instructions.toList()
                for ((index, first) in patched.firstCommentReads()) {
                    val where = "${apk.name}: ${reader.definingClass}->${reader.name}"
                    val call = code[index + 1].getReference<MethodReference>()
                    assertEquals("$where: a read skips the switch", "$FIRST_COMMENT_LABEL_CLASS_DESCRIPTOR->shown",
                        "${call?.definingClass}->${call?.name}")
                    assertEquals(where, first, (code[index + 1] as RegisterRangeInstruction).startRegister)
                    assertEquals(where, Opcode.MOVE_RESULT, code[index + 2].opcode)
                    assertEquals(where, first, (code[index + 2] as OneRegisterInstruction).registerA)
                }
            }
        }
    }

    @Test
    fun `Comment tools hands the comment row over`() {
        val root = File("src/main/kotlin").takeIf { it.isDirectory } ?: File("patches/src/main/kotlin")
        val source = File(root, "app/morphe/patches/tiktok/misc/commenttools/CommentToolsPatch.kt").readText()
        assertTrue(source.contains("FIRST_COMMENT_ROWS.map { mutableClassDefBy(it) }"))
        assertTrue(source.contains(".map { it.resolveFirstCommentLabel() }"))
    }
}

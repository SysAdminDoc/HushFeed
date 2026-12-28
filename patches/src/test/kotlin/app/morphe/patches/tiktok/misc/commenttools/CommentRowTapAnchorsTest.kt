package app.morphe.patches.tiktok.misc.commenttools

import app.morphe.Fixtures
import app.morphe.patches.tiktok.misc.optimizer.isBranchTarget
import app.morphe.takes
import com.android.tools.smali.dexlib2.AccessFlags
import com.android.tools.smali.dexlib2.Opcode
import com.android.tools.smali.dexlib2.Opcodes
import com.android.tools.smali.dexlib2.iface.ClassDef
import com.android.tools.smali.dexlib2.iface.Method
import com.android.tools.smali.dexlib2.iface.instruction.Instruction
import com.android.tools.smali.dexlib2.iface.instruction.ReferenceInstruction
import com.android.tools.smali.dexlib2.iface.reference.MethodReference
import com.android.tools.smali.dexlib2.iface.reference.StringReference
import java.io.File
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Where Reply only from the Reply button drops a comment row's tap (#827), held to every declared
 * build.
 *
 * <p>The row's tap and Reply both end in the cell's static reply composer, the row's as
 * "click_text" and Reply's as "click_button". The patch leaves the row's method right before its
 * "click_text" load, so that method must be the row's alone (the base cell's and the reply cell's
 * override, which no Reply listener calls), and a video reply's video must open before that load.
 */
class CommentRowTapAnchorsTest {
    @Test
    fun `the row's tap is one method of the base cell and one of the reply cell, and Reply skips it`() {
        Fixtures.forEachDeclared { apk ->
            val classes = allClasses(apk)
            val cells = classes.values.filter { it.type == COMMENT_ROW_CELL || it.superclass == COMMENT_ROW_CELL }
            val taken = cells.flatMap { cell -> cell.methods.filter { CommentRowTapFingerprint.takes(it, cell) } }
            assertEquals("${apk.name}: ${taken.map { "${it.definingClass}->${it.name}" }}",
                setOf(COMMENT_ROW_CELL, REPLY_CELL), taken.map { it.definingClass }.toSet())
            assertEquals("${apk.name}: one row tap per cell", 2, taken.size)
            assertEquals("${apk.name}: the override shares the base method's name", 1, taken.map { it.name }.toSet().size)
            taken.forEach { tap ->
                // The guard goes right in front of the one "click_text" load, which nothing jumps
                // onto, and the composer call follows it with nothing in between that returns.
                val load = tap.commentRowReplyLoad()
                val name = "${apk.name}: ${tap.definingClass}->${tap.name}"
                assertTrue("$name loads click_text once", load >= 0 && tap.stringLoads().count { it == COMMENT_ROW_REPLY_SOURCE } == 1)
                assertTrue("$name branches onto its click_text load", !tap.isBranchTarget(load))
                val after = tap.implementation!!.instructions.drop(load + 1)
                val opened = after.indexOfFirst { it.call()?.definingClass == COMMENT_ROW_CELL && it.call()?.parameterTypes?.size == 5 }
                assertTrue("$name opens no composer after its click_text load", opened >= 0)
                assertTrue("$name returns before it opens the composer",
                    after.take(opened).none { it.opcode == Opcode.RETURN_VOID })
            }
            // A video reply's row opens its video before the reply load, so the guard never stops it.
            val replyTap = taken.single { it.definingClass == REPLY_CELL }
            val video = replyTap.stringLoads().indexOf("click_video_comment")
            assertTrue("${apk.name}: the reply cell's tap no longer opens a video reply's video first",
                video >= 0 && video < replyTap.stringLoads().indexOf(COMMENT_ROW_REPLY_SOURCE))

            // The composer the base row's tap opens as "click_text".
            val base = taken.single { it.definingClass == COMMENT_ROW_CELL }
            val composer = base.composerCalls().singleOrNull { it.second == "click_text" }?.first
                ?: throw AssertionError("${apk.name}: the row's tap no longer opens the composer as click_text")

            // Reply opens the same composer as "click_button" from a listener, not through the tap.
            val reply = classes.values.flatMap { owner -> owner.methods.filter { method ->
                method.composerCalls().any { it.first == composer && it.second == "click_button" }
            } }
            assertTrue("${apk.name}: no Reply listener opens the composer as click_button", reply.isNotEmpty())
            reply.forEach { listener ->
                assertTrue("${apk.name}: ${listener.definingClass}->${listener.name} goes through the row's tap",
                    listener.calls().none { it.name == base.name && it.parameterTypes.isEmpty() &&
                        (it.definingClass == COMMENT_ROW_CELL || it.definingClass == REPLY_CELL) })
            }
        }
    }

    @Test
    fun `the patch asks the switch right before every row tap opens the composer`() {
        val root = File("src/main/kotlin").takeIf { it.isDirectory } ?: File("patches/src/main/kotlin")
        val source = File(root, "app/morphe/patches/tiktok/misc/commenttools/CommentToolsPatch.kt").readText()
        assertTrue("the row's tap is not hooked", source.contains("CommentRowTapFingerprint.matchAll()"))
        assertTrue("not every row tap is guarded at its reply load",
            source.contains("taps.forEach { tap -> tap.guardRowReply(tap.commentRowReplyLoad()) }"))
        val helper = File(root, "app/morphe/patches/tiktok/misc/commenttools/CommentRowTap.kt").readText()
        assertTrue("the guard does not ask leaveClosed and leave", helper.contains(
            "invoke-static {}, \$COMMENT_ROW_TAP_CLASS_DESCRIPTOR->leaveClosed()Z\n" +
                "            move-result v\$register\n" +
                "            if-eqz v\$register, :morphe_row_reply\n" +
                "            return-void\n"))
        assertTrue("the way on does not land on the reply load itself",
            helper.contains("ExternalLabel(\"morphe_row_reply\", getInstruction(load))"))
    }

    /** Every string the method loads, in order. */
    private fun Method.stringLoads(): List<String> = implementation?.instructions?.mapNotNull { instruction ->
        if (instruction.opcode != Opcode.CONST_STRING && instruction.opcode != Opcode.CONST_STRING_JUMBO) return@mapNotNull null
        ((instruction as ReferenceInstruction).reference as StringReference).string
    }.orEmpty()

    /** Each static call to a five-parameter composer of the base cell, with the last string loaded before it. */
    private fun Method.composerCalls(): List<Pair<String, String?>> {
        val out = ArrayList<Pair<String, String?>>()
        var lastString: String? = null
        implementation?.instructions?.forEach { instruction ->
            if (instruction.opcode == Opcode.CONST_STRING || instruction.opcode == Opcode.CONST_STRING_JUMBO) {
                lastString = ((instruction as ReferenceInstruction).reference as StringReference).string
            }
            val call = instruction.call() ?: return@forEach
            if (call.definingClass == COMMENT_ROW_CELL && call.returnType == "V" &&
                call.parameterTypes.map(CharSequence::toString).let { it.size == 5 && it[0] == COMMENT_ROW_CELL && it[2] == "Ljava/lang/String;" }
            ) {
                out += "${call.name}${call.parameterTypes.joinToString("")}" to lastString
            }
        }
        return out
    }

    private fun Method.calls(): List<MethodReference> = implementation?.instructions?.mapNotNull { it.call() }.orEmpty()

    private fun Instruction.call(): MethodReference? = (this as? ReferenceInstruction)?.reference as? MethodReference

    /** Every class of one build with code, the first definition of each. */
    private fun allClasses(apk: File): Map<String, ClassDef> {
        val found = HashMap<String, ClassDef>()
        val container = Fixtures.dexContainer(apk, Opcodes.getDefault())
        for (entry in container.dexEntryNames) {
            for (classDef in container.getEntry(entry)!!.dexFile.classes) {
                if (AccessFlags.INTERFACE.isSet(classDef.accessFlags)) continue
                found.putIfAbsent(classDef.type, classDef)
            }
        }
        return found
    }

    private companion object {
        const val REPLY_CELL = "Lcom/ss/android/ugc/aweme/commentv2/commentlist/powercell/CommentSecondaryItemCell;"
    }
}

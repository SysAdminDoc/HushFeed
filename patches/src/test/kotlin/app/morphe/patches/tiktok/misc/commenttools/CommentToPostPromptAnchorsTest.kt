package app.morphe.patches.tiktok.misc.commenttools

import app.morphe.Fixtures
import app.morphe.takes
import com.android.tools.smali.dexlib2.Opcodes
import com.android.tools.smali.dexlib2.iface.ClassDef
import com.android.tools.smali.dexlib2.iface.Method
import com.android.tools.smali.dexlib2.iface.instruction.Instruction
import com.android.tools.smali.dexlib2.iface.instruction.ReferenceInstruction
import com.android.tools.smali.dexlib2.iface.reference.MethodReference
import java.io.File
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Where Hide the Post to feed prompt answers (#673), held to every declared build.
 *
 * <p>TikTok's "Comment refined by AI for faster answers" box under a comment you just posted is
 * drawn by the comment's own row once the text-to-image service says the AI's rewrite is ready.
 * The row signs up for that as it binds, with its comment id and a ready listener, and the
 * service keeps the listener for the id and calls it at once if the rewrite is already there.
 * The patch turns the sign-up down while the switch is on, so the row is never told.
 */
class CommentToPostPromptAnchorsTest {
    @Test
    fun `the banner sign-up is one method of the service on every declared build, the one the comment row calls`() {
        Fixtures.forEachDeclared { apk ->
            val classes = classesOf(apk, TEXT_TO_IMAGE_SERVICE, COMMENT_ITEM_CELL)
            val service = classes.getValue(TEXT_TO_IMAGE_SERVICE)
            val taken = service.methods.filter { CommentToPostBannerListenFingerprint.takes(it, service) }
            assertEquals("${apk.name}: ${taken.map { it.name }}", 1, taken.size)
            val signUp = taken.single()
            assertTrue("${apk.name}: the sign-up has no local for the answer",
                signUp.implementation!!.registerCount - (1 + signUp.parameterTypes.size) >= 1)
            assertTrue("${apk.name}: the sign-up no longer tells a listener the rewrite is ready",
                signUp.calls { it.definingClass == COMMENT_INLINE_BANNER_LISTENER && it.name == "onReady" })

            // The only other method with these parameters takes the listener off again, and the
            // fingerprint must not take it, or a turned-down row could never let go of one.
            val sameShape = service.methods.filter { method ->
                method.returnType == "V" &&
                    method.parameterTypes.map(CharSequence::toString) == listOf("Ljava/lang/String;", COMMENT_INLINE_BANNER_LISTENER)
            }
            assertEquals("${apk.name}: ${sameShape.map { it.name }}", 2, sameShape.size)
            val signOff = sameShape.single { it != signUp }
            assertTrue("${apk.name}: the other method no longer takes the listener off",
                signOff.calls { it.definingClass == "Ljava/util/concurrent/CopyOnWriteArrayList;" && it.name == "remove" })
            assertFalse("${apk.name}: the fingerprint took the sign-off too",
                CommentToPostBannerListenFingerprint.takes(signOff, service))

            // The comment row reaches it through the service's interface, by the same name.
            val cell = classes.getValue(COMMENT_ITEM_CELL)
            val rowSignsUp = cell.methods.any { method ->
                method.calls { call ->
                    call.definingClass == TEXT_TO_IMAGE_SERVICE_INTERFACE && call.name == signUp.name &&
                        call.parameterTypes.map(CharSequence::toString) ==
                        listOf("Ljava/lang/String;", COMMENT_INLINE_BANNER_LISTENER)
                }
            }
            assertTrue("${apk.name}: the comment row no longer signs up through ${signUp.name}", rowSignsUp)
        }
    }

    @Test
    fun `the patch turns the sign-up down first while the switch is on`() {
        val root = File("src/main/kotlin").takeIf { it.isDirectory } ?: File("patches/src/main/kotlin")
        val source = File(root, "app/morphe/patches/tiktok/misc/commenttools/CommentToolsPatch.kt").readText()
        assertTrue("the sign-up is not hooked", source.contains("val method = CommentToPostBannerListenFingerprint.method"))
        assertTrue("the sign-up does not ask the switch first", source.contains(
            "method.guardAtEntry(\n                        \"Comment tools\",\n" +
                "                        \"invoke-static {}, \$COMMENT_TO_POST_PROMPT_CLASS_DESCRIPTOR->hide()Z\",\n" +
                "                        \"return-void\","))
    }

    private fun Method.calls(predicate: (MethodReference) -> Boolean): Boolean =
        implementation?.instructions?.any { it.call()?.let(predicate) == true } == true

    private fun Instruction.call(): MethodReference? = (this as? ReferenceInstruction)?.reference as? MethodReference

    /** Only the named classes of one build, the first definition of each. */
    private fun classesOf(apk: File, vararg types: String): Map<String, ClassDef> {
        val wanted = types.toSet()
        val found = HashMap<String, ClassDef>()
        val container = Fixtures.dexContainer(apk, Opcodes.getDefault())
        for (entry in container.dexEntryNames) {
            for (classDef in container.getEntry(entry)!!.dexFile.classes) {
                if (classDef.type in wanted) found.putIfAbsent(classDef.type, classDef)
            }
        }
        return found
    }

    private companion object {
        const val COMMENT_ITEM_CELL = "Lcom/ss/android/ugc/aweme/commentv2/commentlist/powercell/CommentItemCell;"
        const val TEXT_TO_IMAGE_SERVICE_INTERFACE = "Lcom/ss/android/ugc/aweme/texttoimage/ITextToImageService;"
    }
}

package app.morphe.patches.tiktok.interaction.searchautoplay

import app.morphe.Fixtures
import app.morphe.classesOf
import app.morphe.patcher.util.proxy.mutableTypes.MutableMethod
import app.morphe.patches.tiktok.shared.guardAtEntry
import app.morphe.takes
import com.android.tools.smali.dexlib2.AccessFlags
import com.android.tools.smali.dexlib2.Opcode
import com.android.tools.smali.dexlib2.Opcodes
import com.android.tools.smali.dexlib2.builder.BuilderOffsetInstruction
import com.android.tools.smali.dexlib2.iface.ClassDef
import com.android.tools.smali.dexlib2.iface.Method
import com.android.tools.smali.dexlib2.iface.instruction.OneRegisterInstruction
import com.android.tools.smali.dexlib2.iface.instruction.ReferenceInstruction
import com.android.tools.smali.dexlib2.iface.reference.MethodReference
import java.io.File
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Stop search autoplay returns at the entry of the search list's autoplay check. Each declared
 * build has exactly one such method, it returns nothing, it already has a return of its own (so
 * an early return is a path TikTok takes), and its frame has the local the guard writes. The
 * Videos tab's grid gets the same guard on its provider.
 */
class SearchAutoplayCheckAnchorsTest {
    @Test
    fun `each declared build has one guardable search autoplay check`() {
        Fixtures.forEachDeclared { apk ->
            val container = Fixtures.dexContainer(apk, Opcodes.getDefault())
            val taken = mutableListOf<Pair<ClassDef, Method>>()
            for (entry in container.dexEntryNames) {
                for (classDef in container.getEntry(entry)!!.dexFile.classes) {
                    for (method in classDef.methods) {
                        if (method.implementation != null && SearchAutoplayCheckFingerprint.takes(method, classDef)) {
                            taken += classDef to method
                        }
                    }
                }
            }
            assertEquals("${apk.name}: ${taken.map { it.first.type }}", 1, taken.size)
            val (classDef, method) = taken.single()
            assertEquals("V", method.returnType)
            assertEquals(listOf("Z"), method.parameterTypes.take(1).map { it.toString() })
            assertTrue("${apk.name}: instance method, p0 is the helper", !AccessFlags.STATIC.isSet(method.accessFlags))
            val returns = method.implementation!!.instructions.count { it.opcode == Opcode.RETURN_VOID }
            assertTrue("${apk.name}: ${classDef.type} has no early return of its own", returns > 1)
            assertTrue(
                "${apk.name}: ${classDef.type} frame has no local for the guard",
                method.implementation!!.registerCount > method.parameterTypes.size + 1,
            )
        }
    }

    /**
     * The Videos tab's grid plays through its provider, not the check above (#669). The provider
     * keeps its name, and one of its methods hands the tiles on screen to a method of the same
     * name higher up, which passes them to the player's controller. That method has a way out of
     * its own before the hand-over, so the guard's early return is a path TikTok takes, and the
     * guard goes in front of TikTok's code without changing it.
     */
    @Test
    fun `each declared build has one guardable hand-over in the Videos grid provider`() {
        Fixtures.forEachDeclared { apk ->
            val byType = classesOf(apk).associateBy { it.type }
            val provider = byType[SEARCH_VIDEO_GRID_PROVIDER]
            assertNotNull("the Videos grid provider is gone", provider)
            val taken = provider!!.methods.filter { SearchVideoGridAutoplayFingerprint.takes(it, provider) }
            assertEquals("${taken.map { it.name }}", 1, taken.size)
            val handOver = taken.single()
            assertTrue("a lifecycle callback was taken", handOver.parameterTypes.single().toString() != LIFECYCLE_OWNER)
            assertTrue("no local for the guard", handOver.implementation!!.registerCount > handOver.parameterTypes.size + 1)

            val before = handOver.implementation!!.instructions.toList()
            val passesOn = before.indexOfFirst { it.opcode == Opcode.INVOKE_SUPER }
            val ownReturn = before.indexOfFirst { it.opcode == Opcode.RETURN_VOID }
            assertTrue("no return of its own ahead of the hand-over", ownReturn in 0 until passesOn)

            // The method it passes the tiles to sits on an ancestor and gives them to another object.
            val above = (before[passesOn] as ReferenceInstruction).reference as MethodReference
            val ancestors = generateSequence(provider.superclass) { byType[it]?.superclass }.toList()
            assertTrue("${above.definingClass} is no ancestor of the provider: $ancestors", above.definingClass in ancestors)
            val forwarder = byType.getValue(above.definingClass).methods.single {
                it.name == above.name && it.parameterTypes.map(CharSequence::toString) == above.parameterTypes.map(CharSequence::toString)
            }
            val given = forwarder.implementation!!.instructions.mapNotNull { instruction ->
                ((instruction as? ReferenceInstruction)?.reference as? MethodReference)
                    ?.takeIf { instruction.opcode == Opcode.INVOKE_VIRTUAL || instruction.opcode == Opcode.INVOKE_INTERFACE }
            }
            assertEquals("the ancestor no longer gives the tiles to one object", 1, given.size)
            assertEquals("V", given.single().returnType)
            assertEquals(1, given.single().parameterTypes.size)

            val hooked = MutableMethod(handOver)
            hooked.guardAtEntry("Stop search autoplay", "invoke-static {}, $SEARCH_AUTOPLAY->shouldSkip()Z", "return-void")
            val after = hooked.implementation!!.instructions.toList()
            val guard = listOf(Opcode.INVOKE_STATIC, Opcode.MOVE_RESULT, Opcode.IF_EQZ, Opcode.RETURN_VOID, Opcode.NOP)
            assertEquals("the guard", guard, after.take(guard.size).map { it.opcode })
            val asked = (after[0] as ReferenceInstruction).reference as MethodReference
            assertEquals(SEARCH_AUTOPLAY, asked.definingClass)
            assertEquals("shouldSkip", asked.name)
            assertTrue(asked.parameterTypes.isEmpty())
            assertEquals("Z", asked.returnType)
            assertEquals("the answer lands in a local", 0, (after[1] as OneRegisterInstruction).registerA)
            assertEquals("a no goes on to TikTok's own code", guard.size - 1, (after[2] as BuilderOffsetInstruction).target.location.index)
            assertEquals("TikTok's own code", before.map { it.opcode }, after.drop(guard.size).map { it.opcode })
        }
    }

    @Test
    fun `the patch guards the check and the Videos grid with the same switch`() {
        val root = File("src/main/kotlin").takeIf { it.isDirectory } ?: File("patches/src/main/kotlin")
        val source = File(root, "app/morphe/patches/tiktok/interaction/searchautoplay/StopSearchAutoplayPatch.kt").readText()
        val asks = "\"invoke-static {}, \$EXTENSION->shouldSkip()Z\","
        assertEquals("the check and the Videos grid ask the same switch", 2, source.split(asks).size - 1)
        assertTrue("the check is not guarded", source.contains("check.guardAtEntry("))
        assertTrue("the Videos grid is not guarded (#669)", source.contains("SearchVideoGridAutoplayFingerprint.method.guardAtEntry("))
        assertTrue(source.contains("private const val EXTENSION = \"$SEARCH_AUTOPLAY\""))
    }

    private companion object {
        const val SEARCH_AUTOPLAY = "Lapp/morphe/extension/tiktok/search/SearchAutoplay;"
        const val LIFECYCLE_OWNER = "Landroidx/lifecycle/LifecycleOwner;"
    }
}

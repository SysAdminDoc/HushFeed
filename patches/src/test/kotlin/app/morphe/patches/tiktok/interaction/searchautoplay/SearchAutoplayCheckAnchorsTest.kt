package app.morphe.patches.tiktok.interaction.searchautoplay

import app.morphe.Fixtures
import app.morphe.classesOf
import app.morphe.patcher.util.proxy.mutableTypes.MutableMethod
import app.morphe.takes
import com.android.tools.smali.dexlib2.AccessFlags
import com.android.tools.smali.dexlib2.Opcode
import com.android.tools.smali.dexlib2.Opcodes
import com.android.tools.smali.dexlib2.builder.BuilderOffsetInstruction
import com.android.tools.smali.dexlib2.iface.ClassDef
import com.android.tools.smali.dexlib2.iface.Method
import com.android.tools.smali.dexlib2.iface.instruction.OneRegisterInstruction
import com.android.tools.smali.dexlib2.iface.instruction.ReferenceInstruction
import com.android.tools.smali.dexlib2.iface.instruction.TwoRegisterInstruction
import com.android.tools.smali.dexlib2.iface.reference.FieldReference
import com.android.tools.smali.dexlib2.iface.reference.MethodReference
import com.android.tools.smali.dexlib2.iface.reference.TypeReference
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Stop search autoplay returns at the entry of the search list's autoplay check, and holds the
 * play requests that reach the search player's controller. Each declared build has exactly one
 * of each, the check already has a return of its own (so an early return is a path TikTok
 * takes), and both frames have the local the injections write.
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
     * The Videos tab's grid never runs the check above (#669). Its tiles go to the search
     * player's controller as play requests: the grid's provider builds them as it scrolls, and
     * the page sends the first tile there straight when the results load, past the provider.
     * Holding the requests at the controller covers both, so the hold has to sit on the one
     * method that receives them, and it has to put TikTok's own code back untouched behind it.
     */
    @Test
    fun `each declared build has one search player controller, and the Videos grid's tiles reach it`() {
        Fixtures.forEachDeclared { apk ->
            val classes = classesOf(apk)
            val byType = classes.associateBy { it.type }
            val taken = classes.flatMap { classDef ->
                classDef.methods.filter { it.implementation != null && SearchPlayerControllerFingerprint.takes(it, classDef) }
                    .map { classDef to it }
            }
            assertEquals("${taken.map { "${it.first.type}->${it.second.name}" }}", 1, taken.size)
            val (controllerClass, controller) = taken.single()
            assertTrue("a static controller has no p0", !AccessFlags.STATIC.isSet(controller.accessFlags))
            val hold = SearchPlayHold.of(controller)

            // The play request carries a list of results, and the controller keeps the player it pauses.
            val request = byType.getValue(hold.playRequest)
            assertTrue("${hold.playRequest} carries no list", request.fields.any { it.type == "Ljava/util/List;" })
            assertTrue(hold.player, hold.player.startsWith("${controllerClass.type}->"))
            assertEquals(hold.player.substringAfter(':'), hold.pause.substringBefore("->"))

            // Who builds play requests and hands them to the controller.
            fun builds(method: Method) = method.implementation?.instructions?.any {
                it.opcode == Opcode.NEW_INSTANCE && ((it as ReferenceInstruction).reference as TypeReference).type == hold.playRequest
            } == true
            fun callsController(method: Method) = method.implementation?.instructions?.any {
                val called = (it as? ReferenceInstruction)?.reference as? MethodReference
                it.opcode == Opcode.INVOKE_VIRTUAL && called != null && called.definingClass == controllerClass.type &&
                    called.name == controller.name && called.parameterTypes.map(CharSequence::toString) == controller.parameterTypes.map(CharSequence::toString)
            } == true

            // The grid's provider builds them on an ancestor as the grid scrolls.
            val provider = byType[VIDEO_GRID_PROVIDER]
            assertNotNull("the Videos grid provider is gone", provider)
            val ancestors = generateSequence(provider!!.superclass) { byType[it]?.superclass }.mapNotNull { byType[it] }.toList()
            assertTrue("no ancestor of the grid provider builds a play request", ancestors.any { it.methods.any(::builds) })

            // And something outside that chain builds one and gives it to the controller straight.
            val chain = ancestors.map { it.type }.toSet() + VIDEO_GRID_PROVIDER
            val direct = classes.filter { it.type !in chain }.flatMap { c -> c.methods.filter { builds(it) && callsController(it) }.map { c.type } }
            assertTrue("nothing hands the controller a play request past the provider", direct.isNotEmpty())

            val before = controller.implementation!!.instructions.toList()
            val held = MutableMethod(controller)
            held.holdSearchPlayRequests(hold)
            val after = held.implementation!!.instructions.toList()
            val injected = listOf(
                Opcode.INVOKE_STATIC, Opcode.MOVE_RESULT, Opcode.IF_EQZ,
                Opcode.INSTANCE_OF, Opcode.IF_EQZ,
                Opcode.IGET_OBJECT, Opcode.IF_EQZ, Opcode.INVOKE_INTERFACE,
                Opcode.RETURN_VOID, Opcode.NOP,
            )
            assertEquals("the hold", injected, after.take(injected.size).map { it.opcode })
            assertEquals("TikTok's own code", before.map { it.opcode }, after.drop(injected.size).map { it.opcode })

            val asked = (after[0] as ReferenceInstruction).reference as MethodReference
            assertEquals("$SEARCH_AUTOPLAY->shouldSkip()Z", "${asked.definingClass}->${asked.name}()${asked.returnType}")
            assertTrue(asked.parameterTypes.isEmpty())
            assertEquals("the answer lands in a local", 0, (after[1] as OneRegisterInstruction).registerA)

            val registers = held.implementation!!.registerCount
            val test = after[3] as TwoRegisterInstruction
            assertEquals("the type test reads the request, p1", registers - 1, test.registerB)
            assertEquals(hold.playRequest, ((after[3] as ReferenceInstruction).reference as TypeReference).type)
            val read = after[5] as TwoRegisterInstruction
            assertEquals("the player is read off the controller, p0", registers - 2, read.registerB)
            val field = (after[5] as ReferenceInstruction).reference as FieldReference
            assertEquals(hold.player, "${field.definingClass}->${field.name}:${field.type}")
            val paused = (after[7] as ReferenceInstruction).reference as MethodReference
            assertEquals(hold.pause, "${paused.definingClass}->${paused.name}()${paused.returnType}")

            val through = injected.size - 1
            assertEquals("a no goes on to TikTok's code", through, (after[2] as BuilderOffsetInstruction).target.location.index)
            assertEquals("another request goes on to TikTok's code", through, (after[4] as BuilderOffsetInstruction).target.location.index)
            assertEquals("no player means nothing to pause", 8, (after[6] as BuilderOffsetInstruction).target.location.index)
        }
    }

    private companion object {
        const val SEARCH_AUTOPLAY = "Lapp/morphe/extension/tiktok/search/SearchAutoplay;"
        const val VIDEO_GRID_PROVIDER =
            "Lcom/ss/android/ugc/aweme/search/pages/result/autoplay/core/model/dataproviders/VerticalScrollDoubleColumnProvider;"
    }
}

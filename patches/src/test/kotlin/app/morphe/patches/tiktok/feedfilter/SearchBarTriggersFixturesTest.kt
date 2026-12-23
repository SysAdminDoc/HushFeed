package app.morphe.patches.tiktok.feedfilter

import app.morphe.Fixtures
import com.android.tools.smali.dexlib2.AccessFlags
import com.android.tools.smali.dexlib2.Opcode
import com.android.tools.smali.dexlib2.Opcodes
import com.android.tools.smali.dexlib2.iface.instruction.ReferenceInstruction
import com.android.tools.smali.dexlib2.iface.reference.MethodReference
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/** #777: the search bar below videos is stopped at every trigger that can show it. */
class SearchBarTriggersFixturesTest {
    private val videoItemParams = listOf("Lcom/ss/android/ugc/aweme/feed/model/VideoItemParams;")

    @Test
    fun `every search bar trigger is hooked or covered by the shop's own switch`() {
        for (apk in Fixtures.apks()) {
            val container = Fixtures.dexContainer(apk, Opcodes.getDefault())
            val classes = container.dexEntryNames.flatMap { entry ->
                container.getEntry(entry)!!.dexFile.classes.filter { classDef ->
                    classDef.type.contains("Search") && classDef.type.contains("Trigger")
                }
            }
            val shipped = classes.map { it.type }
                .filter { it.contains("/interact/bottom/bar/") && it.contains("SearchBottomBarAssemTrigger") }
                .map { "/" + it.substringAfterLast('/') }.toSet()
            assertEquals(
                "${apk.name}: the triggers that can show a search bar",
                searchBarTriggers.toSet() + "/FeedEcSearchBottomBarAssemTrigger;",
                shipped,
            )

            searchBarTriggers.forEach { name ->
                val trigger = classes.single { it.type.endsWith(name) }
                val checks = trigger.methods.filter { method ->
                    method.returnType == "Z" && !AccessFlags.STATIC.isSet(method.accessFlags) &&
                        method.parameterTypes.map(CharSequence::toString) == videoItemParams &&
                        method.implementation != null
                }
                assertEquals("${apk.name}: $name show checks", 1, checks.size)
                val code = checks.single().implementation!!
                assertTrue(
                    "${apk.name}: $name answers with a plain return outside any try block",
                    code.tryBlocks.isEmpty() && code.instructions.any { it.opcode == Opcode.RETURN },
                )

                // A subclass that answers for itself still asks its parent first, so the hook on
                // the parent reaches it.
                classes.filter { it.superclass == trigger.type }.forEach { child ->
                    child.methods.filter { it.name == checks.single().name && it.returnType == "Z" }.forEach { own ->
                        assertTrue(
                            "${apk.name}: ${child.type} asks ${trigger.type}",
                            own.implementation!!.instructions.any { instruction ->
                                instruction.opcode == Opcode.INVOKE_SUPER &&
                                    ((instruction as ReferenceInstruction).reference as MethodReference).let {
                                        it.definingClass == trigger.type && it.name == own.name
                                    }
                            },
                        )
                    }
                }
            }
        }
    }
}

/*
 * Copyright 2026 Hushfeed contributors
 * https://github.com/SysAdminDoc/hushfeed
 */
package app.morphe.patches.tiktok.misc.settings

import app.morphe.BridgeTypeFlow
import app.morphe.Fixtures
import app.morphe.patcher.util.proxy.mutableTypes.MutableMethod
import app.morphe.util.getReference
import com.android.tools.smali.dexlib2.AccessFlags
import com.android.tools.smali.dexlib2.iface.instruction.FiveRegisterInstruction
import com.android.tools.smali.dexlib2.iface.reference.MethodReference
import com.android.tools.smali.dexlib2.iface.reference.StringReference
import com.android.tools.smali.dexlib2.immutable.ImmutableMethod
import com.android.tools.smali.dexlib2.immutable.ImmutableMethodImplementation
import com.android.tools.smali.dexlib2.immutable.ImmutableMethodParameter
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** Where TikTok's lists stop its picture loader, and the two calls Hushfeed answers a stuck stop with (#784). */
class HeldPicturesAnchorsTest {
    private fun stub(name: String, returns: String) = MutableMethod(ImmutableMethod(
        HELD_PICTURES_EXTENSION, name, listOf(ImmutableMethodParameter("Ljava/lang/Object;", null, null)), returns,
        AccessFlags.PRIVATE.value or AccessFlags.STATIC.value, null, null,
        ImmutableMethodImplementation(1, emptyList(), emptyList(), emptyList()),
    ))

    @Test
    fun `the lists that stop the picture loader are watched, and it can be started again`() {
        Fixtures.forEachDeclared { apk ->
            val container = Fixtures.dexContainer(apk)
            val classes = container.dexEntryNames.flatMap { container.getEntry(it)!!.dexFile.classes }
            val pipeline = classes.single { owner ->
                owner.methods.any { method ->
                    method.name == "<clinit>" && method.implementation?.instructions?.any {
                        it.getReference<StringReference>()?.string == "Prefetching is not enabled"
                    } == true
                }
            }
            val loader = pipeline.pictureLoader()
            assertNotNull("${apk.name}: the loader's pause and resume read some other way", loader)
            val pause = "${pipeline.type}->${loader!!.pause.name}()V"
            val resume = "${pipeline.type}->${loader.resume.name}()V"

            val lists = classes.flatMap { it.methods }.filter(::listensToAList).filter { method ->
                method.implementation?.instructions?.any { it.getReference<MethodReference>()?.toString() == pause } == true
            }
            // Profile, hashtag and favorites grids and the activity lists share one listener.
            assertTrue("${apk.name}: only ${lists.size} lists stop the loader", lists.size >= 2)
            lists.forEach { method ->
                val watched = MutableMethod(method)
                val before = watched.implementation!!.instructions.toList()
                before.indices.reversed().filter { before[it].getReference<MethodReference>()?.toString() == pause }.forEach {
                    watched.writePictureHold(it, (before[it] as FiveRegisterInstruction).registerC)
                }
                assertEquals(emptyList<BridgeTypeFlow.Problem>(), BridgeTypeFlow.check(watched))
            }

            val isHeld = stub("isHeld", "Z")
            val start = stub("start", "V")
            fillPictureLoader(isHeld, start, pipeline.type, loader)
            val calls = listOf(isHeld, start).map { stub ->
                assertEquals(emptyList<BridgeTypeFlow.Problem>(), BridgeTypeFlow.check(stub))
                stub.implementation!!.instructions.mapNotNull { it.getReference<MethodReference>()?.toString() }.single()
            }
            assertEquals(listOf("${pipeline.type}->${loader.isPaused.name}()Z", resume), calls)
        }
    }
}

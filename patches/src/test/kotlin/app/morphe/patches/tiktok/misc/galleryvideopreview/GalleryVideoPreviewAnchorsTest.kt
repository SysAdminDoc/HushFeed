/*
 * Copyright 2026 Hushfeed contributors
 * https://github.com/SysAdminDoc/hushfeed
 */
package app.morphe.patches.tiktok.misc.galleryvideopreview

import app.morphe.Fixtures
import app.morphe.patcher.patch.PatchException
import app.morphe.patcher.util.proxy.mutableTypes.MutableMethod
import app.morphe.util.getReference
import com.android.tools.smali.dexlib2.Opcode
import com.android.tools.smali.dexlib2.iface.instruction.FiveRegisterInstruction
import com.android.tools.smali.dexlib2.iface.instruction.RegisterRangeInstruction
import com.android.tools.smali.dexlib2.iface.instruction.TwoRegisterInstruction
import com.android.tools.smali.dexlib2.iface.reference.FieldReference
import com.android.tools.smali.dexlib2.iface.reference.MethodReference
import com.android.tools.smali.dexlib2.iface.reference.TypeReference
import java.io.File
import org.junit.Assert.assertEquals
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Test

private const val SCENE = "Lcom/ss/android/ugc/aweme/shortvideo/ui/VideoRecordContainerScene;"
private const val LIVE = "Lcom/bytedance/android/livesdk/broadcast/preview/LiveBroadcastPreviewFragment;"
private const val CLICK = "LX/0aPJ;->LIZ(Ljava/lang/Integer;Ljava/lang/Boolean;LX/0aPL;LX/0331;" +
    "Lcom/bytedance/android/livesdkapi/depend/model/live/LiveMode;ZLkotlin/jvm/functions/Function0;" +
    "Lkotlin/jvm/functions/Function0;)V"
private const val BRIDGE = "Lapp/morphe/extension/tiktok/camera/GalleryVideoPreview;"
private const val ATTACH = "(Ljava/lang/Object;Landroid/view/View;)V"

class GalleryVideoPreviewAnchorsTest {
    private val recorder = "$SCENE->onActivityCreated(Landroid/os/Bundle;)V"
    private val live = "$LIVE->onViewCreated(Landroid/view/View;Landroid/os/Bundle;)V"
    private val dismiss = setOf(
        "LX/0upj;->wB0(LX/0tPV;)V", "LX/0upj;->Z9(LX/0taf;)V", CLICK,
        "$LIVE->mG()V", "$LIVE->onDestroyView()V", "$SCENE->onDestroyView()V",
    )

    @Test
    fun `preview uses the stored camera view and the LIVE root without writing any native registers`() {
        Fixtures.forEachDeclared { apk ->
            val owners = hosts(apk)
            val methods = owners.values.flatten().associateBy { it.toString() }
            val before = methods.mapValues { (_, method) -> method.code() }
            val targets = dismiss + recorder + live
            assertTrue("Missing from ${apk.name}: ${targets - methods.keys}", methods.keys.containsAll(targets))

            // A retarget that loses any guard must leave even the first host untouched.
            for (missing in targets) {
                assertThrows("Missing $missing", PatchException::class.java) {
                    hookGalleryVideoPreview { owner -> owners.getValue(owner).filterNot { it === methods[missing] } }
                }
                for (target in targets) assertEquals(target, before[target], methods.getValue(target).code())
            }

            hookGalleryVideoPreview { owners.getValue(it) }
            val camera = methods.getValue(recorder).code()
            val write = camera.indices.single { i ->
                camera[i].opcode == Opcode.IPUT_OBJECT &&
                    camera[i].getReference<FieldReference>().toString() == "$SCENE->LLLLIILL:Landroid/view/View;"
            }
            assertEquals("getPreviewView", camera[write - 2].getReference<MethodReference>()!!.name)
            val store = camera[write] as TwoRegisterInstruction
            val attach = camera[write + 1] as FiveRegisterInstruction
            assertEquals(Opcode.INVOKE_STATIC, attach.opcode)
            assertEquals("$BRIDGE->recorder$ATTACH", attach.getReference<MethodReference>().toString())
            assertEquals(2, attach.registerCount)
            assertEquals(store.registerB, attach.registerC)
            assertEquals(store.registerA, attach.registerD)

            val view = methods.getValue(live)
            val init = view.code()
            val base = init.indices.single { i ->
                init[i].opcode == Opcode.INVOKE_SUPER && init[i].getReference<MethodReference>()?.name == "onViewCreated"
            }
            val range = init[base + 1] as RegisterRangeInstruction
            assertEquals(Opcode.INVOKE_STATIC_RANGE, range.opcode)
            assertEquals("$BRIDGE->live$ATTACH", range.getReference<MethodReference>().toString())
            assertEquals(view.implementation!!.registerCount - 3, range.startRegister)
            assertEquals(2, range.registerCount)

            assertTrue(before.getValue(CLICK).any {
                it.opcode == Opcode.CONST_CLASS && it.getReference<TypeReference>()?.type ==
                    "Lcom/bytedance/android/livesdk/dataChannel/GoLiveButtonClickEvent;"
            })
            for ((target, method) in methods) {
                val after = method.code()
                if (target in dismiss) {
                    if (target.startsWith(SCENE) || target.startsWith(LIVE)) {
                        val leave = after.first() as RegisterRangeInstruction
                        assertEquals(target, Opcode.INVOKE_STATIC_RANGE, leave.opcode)
                        assertEquals(target, 1, leave.registerCount)
                        assertEquals(target, method.implementation!!.registerCount - 1, leave.startRegister)
                        assertEquals(target, "$BRIDGE->leave(Ljava/lang/Object;)V", leave.getReference<MethodReference>().toString())
                    } else {
                        val call = after.first() as FiveRegisterInstruction
                        assertEquals(target, Opcode.INVOKE_STATIC, call.opcode)
                        assertEquals(target, 0, call.registerCount)
                        assertEquals(target, "$BRIDGE->dismiss()V", call.getReference<MethodReference>().toString())
                    }
                }
                val at = when (target) {
                    recorder -> write + 1
                    live -> base + 1
                    in dismiss -> 0
                    else -> -1
                }
                assertEquals(target, before.getValue(target), after.filterIndexed { i, _ -> i != at })
            }
        }
    }

    private fun MutableMethod.code() = implementation?.instructions?.filter { it.opcode != Opcode.NOP }.orEmpty()

    private fun hosts(apk: File): Map<String, List<MutableMethod>> {
        val wanted = setOf(SCENE, LIVE, "LX/0upj;", "LX/0aPJ;")
        val found = mutableMapOf<String, List<MutableMethod>>()
        val dex = Fixtures.dexContainer(apk)
        for (entry in dex.dexEntryNames) {
            for (host in dex.getEntry(entry)!!.dexFile.classes) {
                if (host.type in wanted) found[host.type] = host.methods.map(::MutableMethod)
            }
            if (found.keys == wanted) break
        }
        assertEquals(apk.name, wanted, found.keys)
        return found
    }
}

/*
 * Copyright 2026 Hushfeed contributors
 * https://github.com/SysAdminDoc/hushfeed
 */
package app.morphe.patches.tiktok.interaction.quality

import app.morphe.Fixtures
import app.morphe.patcher.util.proxy.mutableTypes.MutableMethod
import app.morphe.takes
import app.morphe.util.getReference
import com.android.tools.smali.dexlib2.Opcode
import com.android.tools.smali.dexlib2.Opcodes
import com.android.tools.smali.dexlib2.iface.instruction.FiveRegisterInstruction
import com.android.tools.smali.dexlib2.iface.instruction.RegisterRangeInstruction
import com.android.tools.smali.dexlib2.iface.reference.MethodReference
import com.android.tools.smali.dexlib2.iface.reference.StringReference
import com.android.tools.smali.dexlib2.iface.reference.TypeReference
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class VideoGrayscaleFixturesTest {
    @Test fun `the feed, reused player and search choose the hooked texture holders on the declared host`() {
        Fixtures.forEachDeclared { apk ->
            val config = "Lcom/ss/android/ugc/aweme/video/simkit/PlayerGlobalConfigImpl;"
            val names = videoTextures.map { it.holder }.toSet() + setOf(config, "LX/06Iv;", "LX/0iVz;",
                "LX/07nz;", "LX/1Tyr;", "LX/0iWr;", "LX/0iaX;", "LX/0iaY;", "LX/09z5;", "LX/0Bpn;", "LX/1Tyt;")
            val dex = Fixtures.dexContainer(apk, Opcodes.getDefault())
            val classes = dex.dexEntryNames.asSequence()
                .flatMap { dex.getEntry(it)!!.dexFile.classes.asSequence() }
                .filter { it.type in names }.associateBy { it.type }
            fun body(owner: String, method: String) = classes.getValue(owner).methods
                .filter { it.name == method }.flatMap { it.implementation?.instructions?.toList().orEmpty() }
            fun calls(owner: String, method: String) = body(owner, method).mapNotNull {
                it.getReference<MethodReference>()?.let { call -> call.definingClass + "->" + call.name }
            }
            for ((owner, key) in mapOf("LX/06Iv;" to "player_enable_surface_surfaceview",
                "LX/0iVz;" to "search_player_surface_view")) {
                assertTrue(body(owner, "LIZ").any { it.getReference<StringReference>()?.string == key })
                assertTrue("Lzu4/m;->LJIIJJI" in calls(owner, "LIZ"))
            }
            assertTrue("LX/06Iv;->LIZ" in calls(config, "isUseSurfaceView"))
            assertTrue("$config->isUseSurfaceView" in calls(config, "isUseSurfaceControl"))
            assertTrue("LX/07nz;->LIZLLL" in calls("LX/07nz;", "LIZIZ"))
            assertTrue(calls("LX/07nz;", "LIZLLL").containsAll(listOf("LX/0Bmf;-><init>", "LX/1RzN;-><init>")))
            assertTrue("Lcom/ss/android/ugc/aweme/simkit/impl/player/TextureViewHolder;-><init>" in
                calls("LX/1Tyr;", "LIZJ"))
            assertTrue("LX/0iVz;->LIZ" in calls("LX/0iWr;", "<init>"))
            assertTrue(body("LX/0iWr;", "<init>").any {
                it.opcode == Opcode.NEW_INSTANCE && it.getReference<TypeReference>()?.type == "LX/09z5;"
            })
            assertTrue("LX/07nz;->LJ" in calls("LX/0iaX;", "<init>"))
            assertTrue("LX/07nz;->LJ" in calls("LX/0iaY;", "<init>"))
            assertTrue("LX/0Bmf;-><init>" in calls("LX/07nz;", "LJ"))
            for (type in listOf("LX/09z5;", "LX/0Bpn;", "LX/1Tyt;")) {
                assertEquals("Landroid/view/TextureView;", classes.getValue(type).superclass)
            }
            assertEquals(4, videoTextures.size)
            for (texture in videoTextures) {
                val holder = classes.getValue(texture.holder)
                val method = MutableMethod(holder.methods.single { texture.takes(it, holder) })
                method.bindVideoTexture()
                val code = method.implementation!!.instructions.toList()
                val attach = code.indexOfFirst { it.getReference<MethodReference>()?.name == "setSurfaceTextureListener" }
                assertTrue(attach >= 0)
                val callback = code[attach + 1]
                assertEquals("Lapp/morphe/extension/tiktok/playback/VideoGrayscale;->bind(Landroid/view/TextureView;)V",
                    callback.getReference<MethodReference>()?.toString())
                assertEquals((code[attach] as FiveRegisterInstruction).registerC,
                    (callback as RegisterRangeInstruction).startRegister)
            }
        }
    }
}

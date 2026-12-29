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
            val controller = "Lcom/ss/android/ugc/aweme/feed/controller/PlayerController;"
            val names = videoTextures.map { it.holder }.toSet() + setOf(config, "LX/077z;",
                "LX/08gV;", "LX/0Nrq;", "LX/0OxA;", "LX/0PAT;", "LX/1O58;", "LX/0BHx;", "LX/0CfX;", "LX/1MCf;",
                "LX/0SF3;", "LX/08z3;", controller)
            val dex = Fixtures.dexContainer(apk, Opcodes.getDefault())
            val classes = dex.dexEntryNames.asSequence()
                .flatMap { dex.getEntry(it)!!.dexFile.classes.asSequence() }
                .filter { it.type in names }.associateBy { it.type }
            fun body(owner: String, method: String) = classes.getValue(owner).methods
                .filter { it.name == method }.flatMap { it.implementation?.instructions?.toList().orEmpty() }
            fun calls(owner: String, method: String) = body(owner, method).mapNotNull {
                it.getReference<MethodReference>()?.let { call -> call.definingClass + "->" + call.name }
            }
            assertTrue(body("LX/077z;", "LIZ").any { it.getReference<StringReference>()?.string == "player_enable_surface_surfaceview" })
            assertTrue("Lnv4/m;->LJIIJJI" in calls("LX/077z;", "LIZ"))
            assertTrue("LX/077z;->LIZ" in calls(config, "isUseSurfaceView"))
            assertTrue("$config->isUseSurfaceView" in calls(config, "isUseSurfaceControl"))
            assertTrue("LX/08gV;->LIZLLL" in calls("LX/08gV;", "LIZIZ"))
            assertTrue(calls("LX/08gV;", "LIZLLL").containsAll(listOf("LX/0ClP;-><init>", "LX/1SGe;-><init>")))
            assertTrue("Lcom/ss/android/ugc/aweme/simkit/impl/player/TextureViewHolder;-><init>" in
                calls("LX/0Nrq;", "LIZJ"))
            // 48.3.3's search view asked search_player_surface_view first. 48.4.2's makes its
            // TextureView without asking anything.
            assertTrue(calls("LX/0OxA;", "<init>").none { it.startsWith("Lnv4/m;->") })
            assertTrue(body("LX/0OxA;", "<init>").any {
                it.opcode == Opcode.NEW_INSTANCE && it.getReference<TypeReference>()?.type == "LX/0BHx;"
            })
            // Opening a playing result can slide its video in on a SurfaceView laid over the screen,
            // behind search_detail_seamless_transition_v1 (an App AB int the hooked getter reads),
            // and only an opened video on a SurfaceView takes that layer over.
            assertTrue(body("LX/0SF3;", "LIZ").any { it.getReference<StringReference>()?.string == "search_detail_seamless_transition_v1" })
            assertTrue("Lnv4/m;->LJIIJJI" in calls("LX/0SF3;", "LIZ"))
            assertTrue(calls("LX/0PAT;", "LJIIJJI").containsAll(listOf("LX/0SF3;->LIZ", "LX/08z3;-><init>")))
            assertEquals("Landroid/view/SurfaceView;", classes.getValue("LX/08z3;").superclass)
            assertTrue(body(controller, "c").any {
                it.opcode == Opcode.INSTANCE_OF && it.getReference<TypeReference>()?.type == "Landroid/view/SurfaceView;"
            })
            assertTrue("LX/08gV;->LJ" in calls("LX/0PAT;", "<init>"))
            assertTrue("LX/08gV;->LJ" in calls("LX/1O58;", "<init>"))
            assertTrue("LX/0ClP;-><init>" in calls("LX/08gV;", "LJ"))
            for (type in listOf("LX/0BHx;", "LX/0CfX;", "LX/1MCf;")) {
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

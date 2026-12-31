/*
 * Copyright 2026 Hushfeed contributors
 * https://github.com/SysAdminDoc/hushfeed
 */
package app.morphe.patches.tiktok.interaction.videofit

import app.morphe.BridgeTypeFlow
import app.morphe.Fixtures
import app.morphe.patcher.util.proxy.mutableTypes.MutableClass
import app.morphe.util.getReference
import com.android.tools.smali.dexlib2.AccessFlags
import com.android.tools.smali.dexlib2.Opcode
import com.android.tools.smali.dexlib2.iface.Method
import com.android.tools.smali.dexlib2.iface.reference.FieldReference
import com.android.tools.smali.dexlib2.iface.reference.MethodReference
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/** TikTok's own way of leaving a pinched video zoomed, and what Hushfeed answers in it (#732). */
class FeedZoomAnchorsTest {
    private fun Method.calls() = implementation!!.instructions.mapNotNull { it.getReference<MethodReference>()?.toString() }

    @Test
    fun `the feed's pinch can leave a video zoomed, and puts it back as the video leaves`() {
        Fixtures.forEachDeclared { apk ->
            val container = Fixtures.dexContainer(apk)
            val byType = container.dexEntryNames.flatMap { container.getEntry(it)!!.dexFile.classes }.associateBy { it.type }
            val pinch = MutableClass(byType.getValue(FEED_PINCH))
            val created = pinch.methods.single { it.name == "onViewCreated" }
            val type = created.zoomMade().helper
            val helper = byType.getValue(type)
            val parts = helper.zoomHelper()

            // A release that keeps the zoom returns before the first animation home.
            val release = helper.methods.single { method ->
                method.returnType == "V" && method.parameterTypes.isEmpty() &&
                    method.calls().any { it.startsWith("Landroid/view/ViewPropertyAnimator;->scaleX(F)") }
            }
            val code = release.implementation!!.instructions.toList()
            val asked = code.indexOfFirst { it.getReference<FieldReference>()?.name == parts.keep.name }
            val home = code.indexOfFirst { it.getReference<MethodReference>()?.name == "animate" }
            assertTrue("the release no longer asks whether to stay", asked in 0 until home)
            assertTrue("a zoom that stays goes home anyway", code.subList(asked, home).any { it.opcode == Opcode.RETURN_VOID })
            // The pinch lives in another package, so its code can only reach what's public.
            for (method in listOf(parts.cancel, parts.reset)) assertTrue(method.name, AccessFlags.PUBLIC.isSet(method.accessFlags))
            for (field in helper.fields.filter { it.name == parts.keep.name || it.name == parts.placed.name }) {
                assertTrue(field.name, AccessFlags.PUBLIC.isSet(field.accessFlags))
            }

            feedZoom(pinch) { byType.getValue(it) }()

            val make = created.calls()
            val built = make.indexOfFirst { it == "$type-><init>(Landroid/content/Context;ZZ)V" }
            assertEquals("Lapp/morphe/extension/tiktok/interaction/FeedZoom;->stays()Z", make[built - 1])
            assertEquals(1, make.count { it.endsWith("FeedZoom;->smallest(F)F") })
            assertEquals(emptyList<BridgeTypeFlow.Problem>(), BridgeTypeFlow.check(created))
            val left = pinch.methods.filter { method -> method.calls().any { it == "$type->${parts.reset.name}()V" } }
            assertEquals(2, left.size)
            assertTrue(left.any { it.name == "unBind" })
            for (method in left) {
                val calls = method.calls()
                assertEquals("${method.name} ends a pinch first", "$type->${parts.cancel.name}()V", calls[0])
                assertEquals("$type->${parts.reset.name}()V", calls[1])
                assertEquals(emptyList<BridgeTypeFlow.Problem>(), BridgeTypeFlow.check(method))
            }
        }
    }
}

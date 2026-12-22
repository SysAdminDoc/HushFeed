/*
 * Copyright 2026 Hushfeed contributors
 * https://github.com/SysAdminDoc/hushfeed
 */
package app.morphe.patches.tiktok.interaction.ghostmode

import app.morphe.BridgeTypeFlow
import app.morphe.Fixtures
import app.morphe.classesOf
import app.morphe.patcher.util.proxy.mutableTypes.MutableMethod
import app.morphe.patches.tiktok.interaction.live.ENTER_ROOM_CONFIG
import app.morphe.takes
import app.morphe.util.getReference
import com.android.tools.smali.dexlib2.Opcode
import com.android.tools.smali.dexlib2.iface.instruction.RegisterRangeInstruction
import com.android.tools.smali.dexlib2.iface.reference.FieldReference
import com.android.tools.smali.dexlib2.iface.reference.MethodReference
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * A LIVE opened from its creator's picture with Watch LIVEs unseen on (#744), held to each
 * declared build. TikTok's one open for a person copies the room's and the person's IDs into the
 * enter config and leaves the name and picture behind, so the extension reads the person first.
 */
class ProfileLiveHostTest {
    private val hook = "$LIVE_UNSEEN_BAR_EXTENSION->noteProfileHost(Ljava/lang/Object;Ljava/lang/Object;)V"
    private val roomsData = "${ENTER_ROOM_CONFIG.dropLast(1)}\$RoomsData;"

    @Test
    fun `each declared build opens a person's LIVE through one method, which the hook starts`() {
        Fixtures.forEachDeclared { apk ->
            val version = Fixtures.versionOf(apk)
            val classes = classesOf(apk)
            val taken = classes.flatMap { classDef ->
                classDef.methods.filter { ProfileLiveOpenFingerprint.takes(it, classDef) }.map { classDef to it }
            }
            assertEquals("$version: opens ${taken.map { "${it.first.type}->${it.second.name}" }}", 1, taken.size)
            val (owner, stock) = taken.single()
            val stockCode = stock.implementation!!.instructions.toList()

            // It writes the IDs the host lookup checks against, and never the person's name.
            val written = stockCode.filter { it.opcode.name.startsWith("iput") }
                .mapNotNull { it.getReference<FieldReference>() }.filter { it.definingClass == roomsData }.map { it.name }
            assertTrue("$version: writes $written", written.containsAll(listOf("roomId", "userId")))
            val read = stockCode.mapNotNull { it.getReference<MethodReference>() }
                .filter { it.definingClass == STORY_USER }.map { it.name }
            assertTrue("$version: reads the name after all: $read", read.none { it == "getNickname" || it == "getAvatarThumb" })

            // The profile's own picture goes through it: the others_homepage open calls it.
            val called = "${owner.type}->${stock.name}"
            assertTrue("$version: the profile picture's open doesn't reach it", owner.methods.any { method ->
                val code = method.implementation?.instructions?.toList().orEmpty()
                code.any { it.getReference<com.android.tools.smali.dexlib2.iface.reference.StringReference>()?.string == "others_photo" } &&
                    code.any { instruction ->
                        instruction.getReference<MethodReference>()?.let { "${it.definingClass}->${it.name}" } == called
                    }
            })

            val method = MutableMethod(stock)
            method.noteProfileLiveHost()
            val code = method.implementation!!.instructions.toList()
            val call = code.first()
            assertEquals(Opcode.INVOKE_STATIC_RANGE, call.opcode)
            assertEquals("$version: the hook comes first", hook, call.getReference<MethodReference>()?.let {
                "${it.definingClass}->${it.name}(${it.parameterTypes.joinToString("")})${it.returnType}"
            })
            // p0 is TikTok's own object and p1 the Context, so the person and the config follow.
            call as RegisterRangeInstruction
            assertEquals(stock.implementation!!.registerCount - 2, call.startRegister)
            assertEquals(2, call.registerCount)
            assertEquals("$version: nothing else changed", stockCode.map { it.opcode }, code.drop(1).map { it.opcode })
            assertEquals("$version: the hook takes what the registers hold",
                BridgeTypeFlow.check(stock).map { it.message }, BridgeTypeFlow.check(method).map { it.message })
        }
    }
}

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
import app.morphe.patches.tiktok.interaction.live.LIVE_ROOM_STRUCT
import app.morphe.takes
import app.morphe.util.getReference
import com.android.tools.smali.dexlib2.Opcode
import com.android.tools.smali.dexlib2.iface.instruction.RegisterRangeInstruction
import com.android.tools.smali.dexlib2.iface.reference.FieldReference
import com.android.tools.smali.dexlib2.iface.reference.MethodReference
import com.android.tools.smali.dexlib2.iface.reference.StringReference
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * A LIVE opened from search's LIVE tab with Watch LIVEs unseen on (#834), held to each declared
 * build. TikTok turns the search result's room into the room page's enter config with IDs and a
 * stream only, so the extension reads the room, its host and its viewer count first.
 */
class LiveRoomStructHostTest {
    private val hook = "$LIVE_UNSEEN_BAR_EXTENSION->noteLiveRoomStruct(Ljava/lang/Object;)V"
    private val roomsData = "${ENTER_ROOM_CONFIG.dropLast(1)}\$RoomsData;"
    private val fieldWrites = setOf(Opcode.IPUT, Opcode.IPUT_WIDE, Opcode.IPUT_OBJECT, Opcode.IPUT_BOOLEAN)

    @Test
    fun `each declared build turns a search result's LIVE into its enter config through one method, which the hook starts`() {
        Fixtures.forEachDeclared { apk ->
            val version = Fixtures.versionOf(apk)
            val classes = classesOf(apk)
            val taken = classes.flatMap { classDef ->
                classDef.methods.filter { LiveRoomStructEnterFingerprint.takes(it, classDef) }.map { classDef to it }
            }
            assertEquals("$version: conversions ${taken.map { "${it.first.type}->${it.second.name}" }}", 1, taken.size)
            val (owner, stock) = taken.single()
            val stockCode = stock.implementation!!.instructions.toList()

            // It writes the IDs the host lookup matches by, and never the host's name or the count.
            val written = stockCode.filter { it.opcode in fieldWrites }
                .mapNotNull { it.getReference<FieldReference>() }.filter { it.definingClass == roomsData }.map { it.name }
            assertTrue("$version: writes $written", written.containsAll(listOf("roomId", "userId")))
            val read = stockCode.mapNotNull { it.getReference<FieldReference>() }
                .filter { it.definingClass == LIVE_ROOM_STRUCT }.map { it.name }
            assertTrue("$version: reads the count after all: $read", "user_count" !in read)
            val named = stockCode.mapNotNull { it.getReference<MethodReference>() }
                .filter { it.definingClass == STORY_USER }.map { it.name }
            assertTrue("$version: reads the name after all: $named",
                named.none { it == "getNickname" || it == "getUniqueId" || it == "getAvatarThumb" })
            // The fields the extension reads off the room are the real ones.
            val fields = classes.single { it.type == LIVE_ROOM_STRUCT }.fields.associate { it.name to it.type }
            assertEquals("$version: id", "J", fields["id"])
            assertEquals("$version: idStr", "Ljava/lang/String;", fields["idStr"])
            assertEquals("$version: owner", STORY_USER, fields["owner"])
            assertEquals("$version: ownerUserId", "J", fields["ownerUserId"])
            assertEquals("$version: user_count", "I", fields["user_count"])

            // Search's LIVE tab opens through it: the open that takes the tapped room and its
            // results converts each of them.
            val called = "${owner.type}->${stock.name}"
            val searchOpens = classes.flatMap { classDef -> classDef.methods.map { classDef to it } }.filter { (_, method) ->
                val code = method.implementation?.instructions?.toList().orEmpty()
                method.parameterTypes.map { it.toString() }.containsAll(listOf(ENTER_ROOM_CONFIG, LIVE_ROOM_STRUCT, "Ljava/util/List;")) &&
                    code.any { it.getReference<StringReference>()?.string == "search" } &&
                    code.count { instruction ->
                        instruction.getReference<MethodReference>()?.let { "${it.definingClass}->${it.name}" } == called
                    } >= 2
            }
            assertEquals("$version: search's LIVE open ${searchOpens.map { "${it.first.type}->${it.second.name}" }}",
                1, searchOpens.size)

            val method = MutableMethod(stock)
            method.noteLiveRoomStruct()
            val code = method.implementation!!.instructions.toList()
            val call = code.first()
            assertEquals(Opcode.INVOKE_STATIC_RANGE, call.opcode)
            assertEquals("$version: the hook comes first", hook, call.getReference<MethodReference>()?.let {
                "${it.definingClass}->${it.name}(${it.parameterTypes.joinToString("")})${it.returnType}"
            })
            // Static, so the room is the first parameter register.
            call as RegisterRangeInstruction
            assertEquals(stock.implementation!!.registerCount - 2, call.startRegister)
            assertEquals(1, call.registerCount)
            assertEquals("$version: nothing else changed", stockCode.map { it.opcode }, code.drop(1).map { it.opcode })
            assertEquals("$version: the hook takes what the registers hold",
                BridgeTypeFlow.check(stock).map { it.message }, BridgeTypeFlow.check(method).map { it.message })
        }
    }
}

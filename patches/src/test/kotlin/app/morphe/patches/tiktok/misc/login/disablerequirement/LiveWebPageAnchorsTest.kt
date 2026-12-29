/*
 * Copyright 2026 Hushfeed contributors
 * https://github.com/SysAdminDoc/hushfeed
 */
package app.morphe.patches.tiktok.misc.login.disablerequirement

import app.morphe.BridgeTypeFlow
import app.morphe.Fixtures
import app.morphe.patcher.util.proxy.mutableTypes.MutableMethod
import app.morphe.util.getReference
import com.android.tools.smali.dexlib2.AccessFlags
import com.android.tools.smali.dexlib2.Opcode
import com.android.tools.smali.dexlib2.Opcodes
import com.android.tools.smali.dexlib2.builder.BuilderOffsetInstruction
import com.android.tools.smali.dexlib2.iface.ClassDef
import com.android.tools.smali.dexlib2.iface.Method
import com.android.tools.smali.dexlib2.iface.instruction.Instruction
import com.android.tools.smali.dexlib2.iface.instruction.NarrowLiteralInstruction
import com.android.tools.smali.dexlib2.iface.instruction.OneRegisterInstruction
import com.android.tools.smali.dexlib2.iface.instruction.RegisterRangeInstruction
import com.android.tools.smali.dexlib2.iface.reference.MethodReference
import java.io.File
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test

private const val ENTER_ROOM_CONFIG = "Lcom/bytedance/android/livesdkapi/session/EnterRoomConfig;"
private const val LIVE_USER = "Lcom/bytedance/android/live/base/model/user/User;"
private const val AWEME = "Lcom/ss/android/ugc/aweme/feed/model/Aweme;"
private const val STRING = "Ljava/lang/String;"

/**
 * Watch LIVEs signed out (#823), held to every declared build: the ways into a LIVE that ask
 * whether you're signed in are the four kinds the hook expects, each hook lands right after
 * TikTok's own answer and leaves a signed-in answer on TikTok's next instruction, and every
 * member the extension reads by name to find the host is there.
 */
class LiveWebPageAnchorsTest {
    @Test
    fun `the ways into a LIVE are found and each one's hook lands on TikTok's answer`() {
        Fixtures.forEachDeclared { apk ->
            val version = Fixtures.versionOf(apk)
            val asks = classesOf(apk).values.flatMap(::liveEntryAsks)
            val methods = asks.groupBy { it.classDef.type to it.method }
            fun named(entry: LiveEntry) = methods.keys.filter { key -> methods.getValue(key).first().entry == entry }

            assertEquals("$version schema", setOf("watchLiveFromSchema", "watchLiveFromSchemaNoLogin"),
                named(LiveEntry.SCHEMA).map { it.second.name }.toSet())
            assertTrue("$version schema", named(LiveEntry.SCHEMA).all { it.first == LIVE_HOST_WATCH })
            val outer = named(LiveEntry.OUTER)
            assertEquals("$version outer service: ${outer.map { "${it.first}->${it.second.name}" }}", 4, outer.size)
            assertEquals("$version outer service is one class", 1, outer.map { it.first }.toSet().size)
            assertEquals("$version LIVE feed", listOf("jumpLiveSquareWithLogin"), named(LiveEntry.LIVE_FEED).map { it.second.name })
            assertEquals("$version search", 1, named(LiveEntry.SEARCH).size)
            assertTrue(
                "$version search cards and in-room widgets ask for their own reasons, not as a way in",
                methods.keys.none { (type, _) ->
                    listOf("SearchLiveCardViewHolder", "MixLiveCardViewHolder", "CommentWidget", "FollowGuide").any { it in type }
                },
            )

            methods.forEach { (key, group) ->
                val where = "$version ${key.first}->${key.second.name}"
                val stock = key.second.implementation!!.instructions.toList()
                val typing = BridgeTypeFlow.check(key.second).map { it.message }
                val patched = MutableMethod(key.second)
                patched.openLiveWebPage(group)
                assertEquals("$where passes ART's register typing as TikTok's own code does", typing,
                    BridgeTypeFlow.check(patched).map { it.message })
                val after = patched.implementation!!.instructions.toList()
                val entry = group.first().entry

                // The entry call reads the Context and what follows it from their parameter registers.
                val call = after[0] as RegisterRangeInstruction
                val target = after[0].getReference<MethodReference>()!!
                assertEquals(where, LIVE_WEB_PAGE, target.definingClass)
                val params = key.second.parameterTypes.map { it.toString() }
                val context = params.indexOf("Landroid/content/Context;")
                val expectedName = when {
                    entry == LiveEntry.LIVE_FEED -> "enterLiveFeed"
                    params.getOrNull(context + 2)?.let { it.startsWith("L") || it.startsWith("[") } == true -> "enterRoomWith"
                    else -> "enterRoom"
                }
                assertEquals(where, expectedName, target.name)
                if (entry != LiveEntry.LIVE_FEED) assertEquals(where, ENTER_ROOM_CONFIG, params[context + 1])
                assertEquals(where, firstParameterRegister(key.second) + parameterOffset(key.second, context), call.startRegister)
                assertEquals(where, target.parameterTypes.size, call.registerCount)

                // One gate per answer: a signed-in answer goes on to TikTok's next instruction.
                val gates = after.indices.filter { after[it].getReference<MethodReference>()?.name == "signedOutTap" }
                assertEquals(where, group.size, gates.size)
                gates.zip(group.sortedBy { it.moveAt }).forEach { (at, ask) ->
                    val answer = (stock[ask.moveAt] as OneRegisterInstruction).registerA
                    assertEquals(where, Opcode.IF_NEZ, after[at - 1].opcode)
                    assertEquals("$where tests TikTok's answer", answer, (after[at - 1] as OneRegisterInstruction).registerA)
                    assertEquals(where, Opcode.MOVE_RESULT, after[at + 1].opcode)
                    assertEquals(where, answer, (after[at + 1] as OneRegisterInstruction).registerA)
                    assertEquals(where, Opcode.IF_EQZ, after[at + 2].opcode)
                    val back = after.subList(at + 3, at + 3 + gateBack(after, at))
                    when (key.second.returnType) {
                        "V" -> assertEquals(where, listOf(Opcode.RETURN_VOID), back.map { it.opcode })
                        else -> {
                            val handled = entry.handledAnswer()
                            if (handled == 1) {
                                assertEquals("$where returns the true TikTok's answer register holds", listOf(Opcode.RETURN), back.map { it.opcode })
                            } else {
                                assertEquals(where, listOf(Opcode.CONST_16, Opcode.RETURN), back.map { it.opcode })
                                assertEquals(where, 0, (back[0] as NarrowLiteralInstruction).narrowLiteral)
                            }
                            assertEquals(where, answer, (back.last() as OneRegisterInstruction).registerA)
                        }
                    }
                    val kept = at + 3 + back.size
                    assertEquals("$where keeps to TikTok's own next instruction", kept, (after[at - 1] as BuilderOffsetInstruction).target.location.index)
                    assertEquals(where, kept, (after[at + 2] as BuilderOffsetInstruction).target.location.index)
                    assertEquals(where, kind(stock[ask.moveAt + 1]), kind(after[kept]))
                }
                assertEquals(
                    "$where TikTok's own code follows unchanged",
                    stock.map(::kind).filter { it != Opcode.NOP },
                    after.filterIndexed { index, _ -> index != 0 && gates.none { index in it - 1..it + 2 + gateBack(after, it) } }
                        .map(::kind).filter { it != Opcode.NOP },
                )
            }
        }
    }

    @Test
    fun `every member the extension reads to name the host is on the build`() {
        Fixtures.forEachDeclared { apk ->
            val version = Fixtures.versionOf(apk)
            val classes = classesOf(apk)
            fun field(type: String?, name: String): String? {
                var current = type?.let(classes::get)
                while (current != null) {
                    current.fields.firstOrNull { it.name == name }?.let { return it.type }
                    current = current.superclass?.let(classes::get)
                }
                return null
            }
            fun getter(type: String?, name: String): String? {
                var current = type?.let(classes::get)
                while (current != null) {
                    current.methods.firstOrNull { it.name == name && it.parameterTypes.isEmpty() }?.let { return it.returnType }
                    current = current.superclass?.let(classes::get)
                }
                return null
            }

            val rooms = field(ENTER_ROOM_CONFIG, "mRoomsData")
            assertNotNull("$version EnterRoomConfig.mRoomsData", rooms)
            val room = field(rooms, "enterRoomCache")
            assertNotNull("$version RoomsData.enterRoomCache", room)
            assertEquals("$version the cached room's owner", LIVE_USER, field(room, "owner"))
            assertEquals("$version LIVE User.getUsername", STRING, getter(LIVE_USER, "getUsername"))
            assertEquals("$version LIVE User.getDisplayId", STRING, getter(LIVE_USER, "getDisplayId"))
            assertEquals("$version LIVE User.username", STRING, field(LIVE_USER, "username"))
            assertEquals("$version ConfigRoomExtraInfo.username", STRING, field(field(rooms, "configRoomExtraInfo"), "username"))
            assertEquals("$version RoomsData.preLoadRoomInfo", STRING, field(rooms, "preLoadRoomInfo"))

            // What the ways in hand beside the enter config: a string, the feed's post, or a LIVE list's room.
            val items = classes.values.flatMap(::liveEntryAsks).map { it.method }.distinct().mapNotNull { method ->
                val params = method.parameterTypes.map { it.toString() }
                params.getOrNull(params.indexOf("Landroid/content/Context;") + 2)?.takeIf { it.startsWith("L") }
            }.toSet()
            assertTrue("$version a post and a LIVE list's room are among them: $items",
                AWEME in items && items.any { it.endsWith("/LiveRoomStruct;") })
            for (item in items - STRING) {
                val host = if (item == AWEME) getter(getter(AWEME, "getAuthor"), "getUniqueId") else getter(field(item, "owner"), "getUniqueId")
                assertEquals("$version $item names its host", STRING, host)
            }
        }
    }

    private fun gateBack(after: List<Instruction>, at: Int): Int =
        after.drop(at + 3).indexOfFirst { it.opcode == Opcode.RETURN || it.opcode == Opcode.RETURN_VOID } + 1

    private fun kind(instruction: Instruction): Opcode = when (instruction.opcode) {
        Opcode.GOTO_16, Opcode.GOTO_32 -> Opcode.GOTO
        else -> instruction.opcode
    }

    /** The register p0 is: the method's registers less those its parameters (and `this`) take. */
    private fun firstParameterRegister(method: Method): Int {
        val ins = (if (AccessFlags.STATIC.isSet(method.accessFlags)) 0 else 1) +
            method.parameterTypes.map { if (it.toString() == "J" || it.toString() == "D") 2 else 1 }.sum()
        return method.implementation!!.registerCount - ins
    }

    private fun parameterOffset(method: Method, index: Int): Int =
        (if (AccessFlags.STATIC.isSet(method.accessFlags)) 0 else 1) +
            method.parameterTypes.take(index).map { if (it.toString() == "J" || it.toString() == "D") 2 else 1 }.sum()

    private fun classesOf(apk: File): Map<String, ClassDef> {
        val byType = LinkedHashMap<String, ClassDef>()
        val container = Fixtures.dexContainer(apk, Opcodes.getDefault())
        for (entry in container.dexEntryNames) {
            for (classDef in container.getEntry(entry)!!.dexFile.classes) byType.putIfAbsent(classDef.type, classDef)
        }
        return byType
    }
}

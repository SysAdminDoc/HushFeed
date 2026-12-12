/*
 * Copyright 2026 Hushfeed contributors
 * https://github.com/SysAdminDoc/hushfeed
 */
package app.morphe.patches.tiktok.interaction.live

import app.morphe.BridgeTypeFlow
import app.morphe.Fixtures
import app.morphe.patcher.patch.PatchException
import app.morphe.patcher.util.proxy.mutableTypes.MutableMethod
import app.morphe.takes
import com.android.tools.smali.dexlib2.AccessFlags
import com.android.tools.smali.dexlib2.Opcode
import com.android.tools.smali.dexlib2.Opcodes
import com.android.tools.smali.dexlib2.iface.Method
import com.android.tools.smali.dexlib2.iface.instruction.OneRegisterInstruction
import com.android.tools.smali.dexlib2.iface.instruction.ReferenceInstruction
import com.android.tools.smali.dexlib2.immutable.ImmutableMethod
import com.android.tools.smali.dexlib2.immutable.ImmutableMethodImplementation
import com.android.tools.smali.dexlib2.immutable.instruction.ImmutableInstruction11n
import com.android.tools.smali.dexlib2.immutable.instruction.ImmutableInstruction11x
import java.io.File
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Assert.fail
import org.junit.Test

/**
 * The room ID and connection line (#487) reaches the current LIVE player's stats by the route
 * TikTok's own LIVE debug panel takes. Held to each declared build: the panel's text method is
 * found once, its route reads in order, every class, method and field on it exists with the call
 * kind the bridge uses, and the stats it ends on are the JSON the panel reads rtt:, delay: and
 * download_Speed: from.
 */
class LiveRoomInfoAnchorsTest {
    @Test
    fun `the debug panel's route to the player's stats resolves on every declared build`() {
        Fixtures.forEachDeclared { apk ->
            val version = Fixtures.versionOf(apk)
            val container = Fixtures.dexContainer(apk, Opcodes.getDefault())
            val classes = container.dexEntryNames.asSequence()
                .flatMap { container.getEntry(it)!!.dexFile.classes.asSequence() }
                .associateBy { it.type }
            val panel = classes[LIVE_DEBUG_INFO_WIDGET]
            assertNotNull("$version: no LIVE debug panel", panel)
            val texts = panel!!.methods.filter { LiveDebugInfoTextFingerprint.takes(it, panel) }
            assertEquals("$version: debug panel text methods", 1, texts.size)
            val reads = livePlayerStatsReads(texts.single())

            val service = classes.getValue(reads.service)
            assertTrue("$version: ${reads.service} isn't an interface", AccessFlags.INTERFACE.isSet(service.accessFlags))
            val poolName = reads.poolGetter.substringAfter("->").substringBefore("(")
            val poolType = reads.poolGetter.substringAfter(")")
            assertTrue("$version: ${reads.poolGetter}", service.methods.any {
                it.name == poolName && it.parameterTypes.isEmpty() && it.returnType == poolType
            })
            assertEquals("$version: the pool getter's call kind", "invoke-interface", reads.poolInvoke)

            val playerName = reads.player.substringAfter("->").substringBefore(":")
            val playerType = reads.player.substringAfter(":")
            assertTrue("$version: ${reads.player}", classes.getValue(poolType).fields.any {
                it.name == playerName && it.type == playerType && !AccessFlags.STATIC.isSet(it.accessFlags)
            })
            val player = classes.getValue(playerType)
            val statsName = reads.stats.substringAfter("->").substringBefore("(")
            assertTrue("$version: ${reads.stats}", player.methods.any {
                it.name == statsName && it.parameterTypes.isEmpty() && it.returnType == "Lorg/json/JSONObject;"
            })
            assertEquals("$version: the stats call's kind",
                if (AccessFlags.INTERFACE.isSet(player.accessFlags)) "invoke-interface" else "invoke-virtual", reads.statsInvoke)
            assertTrue("$version: ${reads.lookup} takes the service class",
                reads.lookup.contains("(Ljava/lang/Class;)L"))
        }
    }

    /**
     * #413: the small window's menu switches the stream on the player the route ends on, by the
     * two calls TikTok's quality picker ends on, which keep their names on every declared build.
     */
    @Test
    fun `the player the route ends on switches and names its quality on every declared build`() {
        Fixtures.forEachDeclared { apk ->
            val version = Fixtures.versionOf(apk)
            val container = Fixtures.dexContainer(apk, Opcodes.getDefault())
            val classes = container.dexEntryNames.asSequence()
                .flatMap { container.getEntry(it)!!.dexFile.classes.asSequence() }
                .associateBy { it.type }
            val panel = classes.getValue(LIVE_DEBUG_INFO_WIDGET)
            val reads = livePlayerStatsReads(panel.methods.single { LiveDebugInfoTextFingerprint.takes(it, panel) })
            val playerType = reads.player.substringAfter(":")
            fun declares(type: String, name: String, parameters: List<String>, returns: String): Boolean {
                val definition = classes[type] ?: return false
                if (definition.methods.any {
                        it.name == name && it.returnType == returns &&
                            it.parameterTypes.map(CharSequence::toString) == parameters
                    }) return true
                return definition.interfaces.any { declares(it, name, parameters, returns) } ||
                    definition.superclass?.let { declares(it, name, parameters, returns) } == true
            }
            assertTrue("$version: $playerType has no switchResolution(String)",
                declares(playerType, "switchResolution", listOf("Ljava/lang/String;"), "V"))
            assertTrue("$version: $playerType has no getCurrentResolution()",
                declares(playerType, "getCurrentResolution", emptyList(), "Ljava/lang/String;"))
        }
    }

    /**
     * #413: the menu's Mute takes the route TikTok's own pages take to the playing LIVE's sound.
     * Its service registry hands out the LIVE service, and that service's one getter whose answer
     * has the mute call leads to it. Held to each declared build by the names the extension looks
     * up, along with where the call ends: on the player the route above reads, muted by its tag,
     * and that player says whether its sound is off.
     */
    @Test
    fun `the LIVE service's mute call ends on the player the menu reads on every declared build`() {
        val repo = if (File("src/main/kotlin").isDirectory) File("..") else File(".")
        val menu = File(repo, "extensions/tiktok/src/main/java/app/morphe/extension/tiktok/live/LiveWindowMenu.java")
            .readText()
        fun named(constant: String) = Regex("""$constant = "([^"]+)"""").find(menu)?.groupValues?.get(1)
            ?: error("LiveWindowMenu no longer keeps $constant")
        val registry = "L" + named("SERVICE_MANAGER").replace('.', '/') + ";"
        val liveService = "L" + named("LIVE_SERVICE").replace('.', '/') + ";"
        val muteCall = named("MUTE_CALL")
        Fixtures.forEachDeclared { apk ->
            val version = Fixtures.versionOf(apk)
            val container = Fixtures.dexContainer(apk, Opcodes.getDefault())
            val classes = container.dexEntryNames.asSequence()
                .flatMap { container.getEntry(it)!!.dexFile.classes.asSequence() }
                .associateBy { it.type }
            val manager = classes[registry]
            assertNotNull("$version: no $registry", manager)
            assertTrue("$version: $registry has no public static get()", manager!!.methods.any {
                it.name == "get" && it.parameterTypes.isEmpty() && it.returnType == registry &&
                    AccessFlags.STATIC.isSet(it.accessFlags) && AccessFlags.PUBLIC.isSet(it.accessFlags)
            })
            assertTrue("$version: $registry has no public getService(Class)", manager.methods.any {
                it.name == "getService" && it.parameterTypes.map(CharSequence::toString) == listOf("Ljava/lang/Class;") &&
                    it.returnType == "Ljava/lang/Object;" && !AccessFlags.STATIC.isSet(it.accessFlags) &&
                    AccessFlags.PUBLIC.isSet(it.accessFlags)
            })
            val service = classes[liveService]
            assertNotNull("$version: no $liveService", service)
            assertTrue("$version: $liveService isn't an interface", AccessFlags.INTERFACE.isSet(service!!.accessFlags))
            fun mutes(type: String) = (classes[type]?.methods ?: emptyList()).filter {
                it.name == muteCall && it.parameterTypes.map(CharSequence::toString) == listOf("Z") && it.returnType == "V"
            }
            val holders = service.methods.filter { it.parameterTypes.isEmpty() && mutes(it.returnType).isNotEmpty() }
            assertEquals("$version: LIVE service getters whose answer has $muteCall(boolean)", 1, holders.size)
            val holder = holders.single().returnType

            val panel = classes.getValue(LIVE_DEBUG_INFO_WIDGET)
            val reads = livePlayerStatsReads(panel.methods.single { LiveDebugInfoTextFingerprint.takes(it, panel) })
            val playerType = reads.player.substringAfter(":")
            // The dummy LIVE service TikTok hands out while its LIVE module isn't loaded answers a
            // holder whose call is a bare return; the menu's read-back reports that as no change.
            val bodies = classes.values.filter { holder in it.interfaces }.flatMap { mutes(it.type) }
                .filter { body -> body.implementation?.instructions?.any { it.opcode != Opcode.RETURN_VOID } == true }
            assertTrue("$version: nothing implements $holder's $muteCall", bodies.isNotEmpty())
            for (body in bodies) {
                val calls = body.implementation!!.instructions
                    .mapNotNull { (it as? ReferenceInstruction)?.reference?.toString() }
                assertTrue("$version: ${body.definingClass}'s $muteCall doesn't read ${reads.player}", reads.player in calls)
                assertTrue("$version: ${body.definingClass}'s $muteCall doesn't ask the player's tag",
                    "$playerType->getPlayerTag()Ljava/lang/String;" in calls)
                assertTrue("$version: ${body.definingClass}'s $muteCall doesn't mute the player by its tag",
                    calls.any { it.startsWith("$playerType->") && it.endsWith("(Ljava/lang/String;Ljava/lang/String;Z)V") })
            }
            fun declares(type: String, name: String, returns: String): Boolean {
                val definition = classes[type] ?: return false
                if (definition.methods.any { it.name == name && it.parameterTypes.isEmpty() && it.returnType == returns }) {
                    return true
                }
                return definition.interfaces.any { declares(it, name, returns) } ||
                    definition.superclass?.let { declares(it, name, returns) } == true
            }
            assertTrue("$version: $playerType doesn't say whether it's muted", declares(playerType, "isMute", "Z"))
        }
    }

    /**
     * #413: the player bridge is the stats bridge cut short. On every declared build both bodies
     * pass the verifier's typing, the player bridge answers the pool's player itself, and only the
     * stats bridge goes on to the stats call.
     */
    @Test
    fun `the player bridge stops at the player and both bridges type check on every declared build`() {
        Fixtures.forEachDeclared { apk ->
            val version = Fixtures.versionOf(apk)
            val container = Fixtures.dexContainer(apk, Opcodes.getDefault())
            val panel = container.dexEntryNames.asSequence()
                .flatMap { container.getEntry(it)!!.dexFile.classes.asSequence() }
                .single { it.type == LIVE_DEBUG_INFO_WIDGET }
            val reads = livePlayerStatsReads(panel.methods.single { LiveDebugInfoTextFingerprint.takes(it, panel) })
            for ((name, toStats) in listOf("nativeStats" to true, "nativePlayer" to false)) {
                val bridge = liveRoomInfoBridge(MutableMethod(stub(name)), reads, toStats)
                assertEquals("$version $name", emptyList<BridgeTypeFlow.Problem>(), BridgeTypeFlow.check(bridge))
                val code = bridge.implementation!!.instructions.toList()
                val player = code.indexOfFirst { it.opcode == Opcode.IGET_OBJECT }
                assertEquals("$version $name reads the pool's player", reads.player,
                    (code[player] as ReferenceInstruction).reference.toString())
                assertEquals("$version $name checks the player", Opcode.IF_EQZ, code[player + 1].opcode)
                val answer = code[if (toStats) player + 4 else player + 2]
                assertEquals("$version $name answers", Opcode.RETURN_OBJECT, answer.opcode)
                assertEquals("$version $name answers v0", 0, (answer as OneRegisterInstruction).registerA)
                assertEquals("$version $name calls the stats", toStats,
                    code.any { (it as? ReferenceInstruction)?.reference?.toString() == reads.stats })
            }
        }
    }

    /** The extension's stub as javac leaves it: static, no parameters, answers null. */
    private fun stub(name: String): Method = ImmutableMethod(
        LIVE_ROOM_INFO_EXTENSION, name, listOf(), "Ljava/lang/Object;",
        AccessFlags.STATIC.value, null, null,
        ImmutableMethodImplementation(
            1,
            listOf(
                ImmutableInstruction11n(Opcode.CONST_4, 0, 0),
                ImmutableInstruction11x(Opcode.RETURN_OBJECT, 0),
            ),
            null,
            null,
        ),
    )

    @Test
    fun `a method without the route says which step is missing`() {
        Fixtures.forEachDeclared { apk ->
            val container = Fixtures.dexContainer(apk, Opcodes.getDefault())
            val panel = container.dexEntryNames.asSequence()
                .flatMap { container.getEntry(it)!!.dexFile.classes.asSequence() }
                .single { it.type == LIVE_DEBUG_INFO_WIDGET }
            val other = panel.methods.first { it.name == "getLayoutId" }
            try {
                livePlayerStatsReads(other)
                fail("getLayoutId has no route to the player's stats")
            } catch (expected: PatchException) {
                assertTrue(expected.message!!, expected.message!!.startsWith("LIVE controls: the debug panel's"))
            }
        }
    }

    @Test
    fun `LIVE controls notes each room page and installs the stats bridge`() {
        val root = File("src/main/kotlin").takeIf { it.isDirectory } ?: File("patches/src/main/kotlin")
        val source = File(root, "app/morphe/patches/tiktok/interaction/live/LiveControlsPatch.kt").readText()
        assertTrue("the room pages aren't handed to the line",
            source.contains("\$LIVE_ROOM_INFO_EXTENSION->noteRoomFragment(Ljava/lang/Object;)V"))
        assertTrue("the stats bridge isn't installed",
            source.contains("installLiveRoomInfoBridge(livePlayerStatsReads(LiveDebugInfoTextFingerprint.originalMethod))"))
    }
}

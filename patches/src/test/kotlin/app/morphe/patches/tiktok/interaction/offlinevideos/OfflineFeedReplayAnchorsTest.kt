/*
 * Copyright 2026 Hushfeed contributors
 * https://github.com/SysAdminDoc/hushfeed
 */
package app.morphe.patches.tiktok.interaction.offlinevideos

import app.morphe.Fixtures
import app.morphe.patcher.util.proxy.mutableTypes.MutableMethod
import app.morphe.takes
import app.morphe.util.getReference
import com.android.tools.smali.dexlib2.AccessFlags
import com.android.tools.smali.dexlib2.Opcode
import com.android.tools.smali.dexlib2.Opcodes
import com.android.tools.smali.dexlib2.builder.BuilderOffsetInstruction
import com.android.tools.smali.dexlib2.iface.ClassDef
import com.android.tools.smali.dexlib2.iface.Method
import com.android.tools.smali.dexlib2.iface.instruction.FiveRegisterInstruction
import com.android.tools.smali.dexlib2.iface.instruction.Instruction
import com.android.tools.smali.dexlib2.iface.instruction.OneRegisterInstruction
import com.android.tools.smali.dexlib2.iface.instruction.RegisterRangeInstruction
import com.android.tools.smali.dexlib2.iface.reference.MethodReference
import com.android.tools.smali.dexlib2.iface.reference.StringReference
import java.io.File
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

private const val PATCH = "Custom offline videos limit"

/**
 * Keep offline videos coming in For You (#627), held to each declared build: the held-back count
 * is found and goes through the extension before it's boxed, and For You's query for unwatched
 * saved videos is found with the DAO's reset beside it. Its answer goes through the extension, a
 * null back runs the reset and the same query with the same registers, and either way TikTok's
 * own code carries on unchanged.
 */
class OfflineFeedReplayAnchorsTest {
    @Test
    fun `each declared build hands For You every saved video and can start them over`() {
        Fixtures.forEachDeclared { apk ->
            val version = Fixtures.versionOf(apk)
            val keeps = mutableListOf<Method>()
            val feeds = mutableListOf<Method>()
            val statements = mutableListOf<Method>()
            val daos = mutableListOf<ClassDef>()
            // Only interfaces that declare a query of For You's shape, so the walk holds little.
            val interfaces = mutableMapOf<String, ClassDef>()
            walk(apk) { classDef ->
                for (method in classDef.methods) {
                    if (OfflineSelfKeepCountFingerprint.takes(method, classDef)) keeps += method
                    if (OfflineFeedCacheFingerprint.takes(method, classDef)) feeds += method
                    if (ResetWatchedOfflineStatementFingerprint.takes(method, classDef)) statements += method
                    if (UnwatchedOfflineCountQueryFingerprint.takes(method, classDef)) daos += classDef
                }
                if (classDef.accessFlags and AccessFlags.INTERFACE.value != 0 &&
                    classDef.methods.any { it.returnType == "Ljava/util/List;" && types(it) == OFFLINE_UNWATCHED_QUERY }
                ) interfaces[classDef.type] = classDef
            }
            assertEquals("$version: held-back counts ${keeps.map(::name)}", 1, keeps.size)
            assertEquals("$version: For You offline caches ${feeds.map(::name)}", 1, feeds.size)
            assertEquals("$version: reset statements ${statements.map(::name)}", 1, statements.size)
            assertEquals("$version: DAOs ${daos.map { it.type }}", 1, daos.size)
            val keep = keeps.single()
            // 48.3.3 shared the lazy lambda across many calls, so the count was one static branch of the
            // shared dispatcher, never every result of it. 48.4.2 gives it a class of its own again
            // (LX/0DW6;->invoke()).
            if (keep.name.startsWith("invoke\$")) {
                assertTrue(AccessFlags.STATIC.isSet(keep.accessFlags))
                assertEquals(listOf(keep.definingClass), types(keep))
            }
            assertTrue(
                "$version: the count isn't the server's offline_cache_self_keep_count",
                keep.implementation!!.instructions.any {
                    it.getReference<StringReference>()?.string == "offline_cache_self_keep_count"
                },
            )

            val sites = offlineFeedReplaySites(
                keep, feeds.single(), statements.single().definingClass, daos.single(), { interfaces[it] }, PATCH,
            )
            assertKeepCountHandedOver(version, sites)
            assertQueryCanStartOver(version, sites)
        }
    }

    private fun assertKeepCountHandedOver(version: String, sites: OfflineFeedReplaySites) {
        val before = sites.keep.implementation!!.instructions.toList()
        val after = MutableMethod(sites.keep).apply { keepNoOfflineVideosBack(sites) }.implementation!!.instructions.toList()
        assertEquals("$version: two instructions added to the count", before.size + 2, after.size)
        val call = after[sites.keepIndex]
        assertEquals(Opcode.INVOKE_STATIC_RANGE, call.opcode)
        assertEquals("$OFFLINE_FEED_REPLAY->selfKeepCount(I)I", smali(call.getReference<MethodReference>()!!))
        assertEquals(sites.keepRegister, (call as RegisterRangeInstruction).startRegister)
        assertEquals(1, call.registerCount)
        assertEquals(Opcode.MOVE_RESULT, after[sites.keepIndex + 1].opcode)
        assertEquals(sites.keepRegister, (after[sites.keepIndex + 1] as OneRegisterInstruction).registerA)
        val box = after[sites.keepIndex + 2]
        assertEquals("$version: the extension's count is the one boxed", "valueOf", box.getReference<MethodReference>()!!.name)
        assertEquals(sites.keepRegister, (box as FiveRegisterInstruction).registerC)
        assertEquals(opcodes(before), opcodes(after.take(sites.keepIndex) + after.drop(sites.keepIndex + 2)))
    }

    private fun assertQueryCanStartOver(version: String, sites: OfflineFeedReplaySites) {
        val before = sites.feed.implementation!!.instructions.toList()
        val query = before[sites.feedIndex - 2]
        assertEquals("$version: the hook follows the query's move", Opcode.MOVE_RESULT_OBJECT, before[sites.feedIndex - 1].opcode)
        assertEquals(sites.list, (before[sites.feedIndex - 1] as OneRegisterInstruction).registerA)
        assertEquals(OFFLINE_UNWATCHED_QUERY, types(query.getReference<MethodReference>()!!))

        val patched = MutableMethod(sites.feed).apply { startOfflineFeedOver(sites) }
        val after = patched.implementation!!.instructions.toList()
        val at = sites.feedIndex
        assertEquals("$version: six instructions added after the query", before.size + 6, after.size)
        assertEquals(
            listOf(
                Opcode.INVOKE_STATIC_RANGE, Opcode.MOVE_RESULT_OBJECT, Opcode.IF_NEZ,
                Opcode.INVOKE_INTERFACE_RANGE, query.opcode, Opcode.MOVE_RESULT_OBJECT,
            ),
            after.subList(at, at + 6).map { it.opcode },
        )
        assertEquals(
            "$OFFLINE_FEED_REPLAY->unwatchedOrStartOver(Ljava/util/List;)Ljava/util/List;",
            smali(after[at].getReference<MethodReference>()!!),
        )
        assertEquals(listOf(sites.list), registers(after[at]))
        assertEquals(sites.list, (after[at + 1] as OneRegisterInstruction).registerA)
        assertEquals("$version: the branch tests the answer", sites.list, (after[at + 2] as OneRegisterInstruction).registerA)
        assertEquals(
            "$version: a list back skips to TikTok's own next instruction",
            at + 6,
            (after[at + 2] as BuilderOffsetInstruction).target.location.index,
        )
        val reset = after[at + 3].getReference<MethodReference>()!!
        assertEquals(sites.query.definingClass, reset.definingClass)
        assertEquals(sites.reset, reset.name)
        assertEquals(emptyList<String>(), types(reset))
        assertEquals("V", reset.returnType)
        assertEquals("$version: the reset is asked of the DAO", listOf(registers(query).first()), registers(after[at + 3]))
        assertEquals("$version: the query runs again as it was", smali(query.getReference<MethodReference>()!!),
            smali(after[at + 4].getReference<MethodReference>()!!))
        assertEquals("$version: with the same registers", registers(query), registers(after[at + 4]))
        assertEquals(sites.list, (after[at + 5] as OneRegisterInstruction).registerA)
        assertEquals("$version: TikTok's own code is unchanged around the hook", opcodes(before),
            opcodes(after.take(at) + after.drop(at + 6)))
    }

    private fun registers(instruction: Instruction): List<Int> = when (instruction) {
        is RegisterRangeInstruction -> (instruction.startRegister until instruction.startRegister + instruction.registerCount).toList()
        is FiveRegisterInstruction -> listOf(
            instruction.registerC, instruction.registerD, instruction.registerE, instruction.registerF, instruction.registerG,
        ).take(instruction.registerCount)
        else -> emptyList()
    }

    private fun opcodes(instructions: List<Instruction>) = instructions.map { it.opcode }.filter { it != Opcode.NOP }

    private fun types(reference: MethodReference) = reference.parameterTypes.map(CharSequence::toString)

    private fun name(method: Method) =
        "${method.definingClass}->${method.name}(${method.parameterTypes.joinToString("")})${method.returnType}"

    private fun smali(reference: MethodReference) =
        "${reference.definingClass}->${reference.name}(${reference.parameterTypes.joinToString("")})${reference.returnType}"

    /** Every class of one build, walked once and never held (the dex has millions of methods). */
    private fun walk(apk: File, visit: (ClassDef) -> Unit) {
        val container = Fixtures.dexContainer(apk, Opcodes.getDefault())
        for (entry in container.dexEntryNames) {
            for (classDef in container.getEntry(entry)!!.dexFile.classes) visit(classDef)
        }
    }
}

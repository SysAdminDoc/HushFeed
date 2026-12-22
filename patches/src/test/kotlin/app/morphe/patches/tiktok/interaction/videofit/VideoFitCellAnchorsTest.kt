/*
 * Copyright 2026 Hushfeed contributors
 * https://github.com/SysAdminDoc/hushfeed
 */
package app.morphe.patches.tiktok.interaction.videofit

import app.morphe.Fixtures
import app.morphe.patcher.Patcher
import app.morphe.patcher.PatcherConfig
import app.morphe.patcher.patch.patch
import app.morphe.takes
import app.morphe.util.getReference
import com.android.tools.smali.dexlib2.AccessFlags
import com.android.tools.smali.dexlib2.Opcode
import com.android.tools.smali.dexlib2.Opcodes
import com.android.tools.smali.dexlib2.iface.Method
import com.android.tools.smali.dexlib2.iface.instruction.OffsetInstruction
import com.android.tools.smali.dexlib2.iface.reference.MethodReference
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder

/**
 * What Fit the video to the screen hooks so photo posts keep TikTok's size (#624), held to each
 * declared build. The extension is told the post at the top of every method that hands the feed
 * helpers a result, so those methods all have to sit on the cell's adaption component, run on an
 * instance with a local to spare, start where nothing branches back to, and the component needs
 * exactly one getter for its post. A helper called from anywhere else would see whatever post the
 * last cell left behind.
 */
class VideoFitCellAnchorsTest {
    @get:Rule val temporary = TemporaryFolder()

    @Test
    fun `only the cell's adaption component hands the feed helpers a result, and it knows its post`() {
        Fixtures.forEachDeclared { apk ->
            val version = Fixtures.versionOf(apk)
            val appliers = mutableListOf<Method>()
            val checkers = mutableListOf<Method>()
            val container = Fixtures.dexContainer(apk, Opcodes.getDefault())
            val classes = container.dexEntryNames.flatMap { container.getEntry(it)!!.dexFile.classes }
            for (classDef in classes) {
                for (method in classDef.methods) {
                    if (ApplyAdaptionResultFingerprint.takes(method, classDef)) appliers += method
                    if (AdaptionAppliedFingerprint.takes(method, classDef)) checkers += method
                }
            }
            assertEquals("$version: appliers ${appliers.map { it.definingClass }}", 1, appliers.size)
            assertEquals("$version: checkers ${checkers.map { it.definingClass }}", 1, checkers.size)
            val helpers = (appliers + checkers).map { it.signature() }.toSet()

            val callers = classes.flatMap { it.methods }.filter { method ->
                method.implementation?.instructions?.any { it.getReference<MethodReference>()?.signature() in helpers } == true
            }
            assertTrue("$version: nothing hands the helpers a result", callers.isNotEmpty())
            for (caller in callers) {
                val name = "${caller.definingClass}->${caller.name}"
                assertEquals("$version: $name calls a helper", CELL_ADAPTION, caller.definingClass)
                assertFalse("$version: $name is static", AccessFlags.STATIC.isSet(caller.accessFlags))
                val parameters = 1 + caller.parameterTypes.sumOf { if (it.toString() == "J" || it.toString() == "D") 2L else 1L }.toInt()
                assertTrue("$version: $name has no local to spare", caller.implementation!!.registerCount - parameters >= 1)
                var address = 0
                for (instruction in caller.implementation!!.instructions) {
                    if (instruction is OffsetInstruction) {
                        assertTrue("$version: $name branches back to its first instruction", address + instruction.codeOffset != 0)
                    }
                    address += instruction.codeUnits
                }
            }

            val cell = classes.single { it.type == CELL_ADAPTION }
            val posts = cell.methods.filter {
                it.parameterTypes.isEmpty() && it.returnType == "Lcom/ss/android/ugc/aweme/feed/model/Aweme;" &&
                    !AccessFlags.STATIC.isSet(it.accessFlags)
            }
            assertEquals("$version: post getters ${posts.map { it.name }}", 1, posts.size)
            // The post getter is TikTok's own, already called from the method that sizes the cell.
            val getter = posts.single().signature()
            assertTrue(
                "$version: the cell never asks its own getter for the post",
                callers.any { caller -> caller.implementation!!.instructions.any { it.getReference<MethodReference>()?.signature() == getter } },
            )
        }
    }

    /**
     * The hook goes in on each declared build: every method that hands the helpers a result
     * asks the component for its post and passes it to the extension before anything else runs.
     */
    @Test
    fun `each method that sizes the cell tells the extension its post first`() {
        Fixtures.forEachDeclared { apk ->
            val version = Fixtures.versionOf(apk)
            var checked = false
            val probe = patch(name = "video fit cell probe") {
                execute {
                    val hooks = cellPostHooks(ApplyAdaptionResultFingerprint.method, AdaptionAppliedFingerprint.method)
                    val stock = hooks.methods.associate { it.name to it.implementation!!.instructions.first().opcode }
                    hooks.hook()
                    for (method in hooks.methods) {
                        val code = method.implementation!!.instructions.toList()
                        assertEquals(
                            "$version: ${method.name}'s first instructions",
                            listOf(Opcode.INVOKE_VIRTUAL_RANGE, Opcode.MOVE_RESULT_OBJECT, Opcode.INVOKE_STATIC),
                            code.take(3).map { it.opcode },
                        )
                        val post = code[0].getReference<MethodReference>()!!
                        assertEquals("$version: ${method.name} asks", hooks.post.signature(), post.signature())
                        val tell = code[2].getReference<MethodReference>()!!
                        assertEquals(
                            "Lapp/morphe/extension/tiktok/interaction/VideoFit;->cellPost(Ljava/lang/Object;)V",
                            tell.signature(),
                        )
                        // The first frame also tells which post it belongs to, for the still behind it (#756).
                        val first = method === hooks.firstFrame
                        if (first) {
                            assertEquals(
                                "$version: the first frame's call",
                                "Lapp/morphe/extension/tiktok/interaction/VideoFit;->firstFrame(Ljava/lang/Object;)V",
                                code[3].getReference<MethodReference>()!!.signature(),
                            )
                        }
                        assertEquals(
                            "$version: ${method.name} then runs as before",
                            stock.getValue(method.name),
                            code[if (first) 4 else 3].opcode,
                        )
                    }
                    assertTrue(
                        "$version: hooked ${hooks.methods.map { it.name }}",
                        hooks.methods.map { it.name }.containsAll(listOf("onRenderFirstFrame")),
                    )
                    checked = true
                }
            }
            ApplyAdaptionResultFingerprint.clearMatch()
            AdaptionAppliedFingerprint.clearMatch()
            Patcher(PatcherConfig(apk, temporary.newFolder())).use { patcher ->
                patcher += setOf(probe)
                runBlocking { patcher().collect { result -> result.exception?.let { throw it } } }
            }
            assertTrue("$version: the probe never ran", checked)
        }
    }

    private fun MethodReference.signature() = "$definingClass->$name(${parameterTypes.joinToString("")})$returnType"

    private fun Method.signature() = "$definingClass->$name(${parameterTypes.joinToString("")})$returnType"
}

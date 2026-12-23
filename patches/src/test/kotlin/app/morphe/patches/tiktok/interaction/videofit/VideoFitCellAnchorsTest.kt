/*
 * Copyright 2026 Hushfeed contributors
 * https://github.com/SysAdminDoc/hushfeed
 */
package app.morphe.patches.tiktok.interaction.videofit

import app.morphe.Fixtures
import app.morphe.patcher.Patcher
import app.morphe.patcher.PatcherConfig
import app.morphe.patcher.patch.patch
import app.morphe.patcher.util.proxy.mutableTypes.MutableClass
import app.morphe.takes
import app.morphe.util.getReference
import com.android.tools.smali.dexlib2.AccessFlags
import com.android.tools.smali.dexlib2.Opcode
import com.android.tools.smali.dexlib2.Opcodes
import com.android.tools.smali.dexlib2.iface.Method
import com.android.tools.smali.dexlib2.iface.instruction.FiveRegisterInstruction
import com.android.tools.smali.dexlib2.iface.instruction.OffsetInstruction
import com.android.tools.smali.dexlib2.iface.instruction.OneRegisterInstruction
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

            // Center tall videos and Shift wide videos read these by name off a feed video's result.
            val carriers = classes.filter { classDef ->
                classDef.methods.any { it.name == "getVideoAdaptionParams" && it.parameterTypes.isEmpty() } &&
                    classDef.methods.any { it.name == "getAlignType" && it.parameterTypes.isEmpty() }
            }
            assertEquals("$version: result operators ${carriers.map { it.type }}", 1, carriers.size)
            assertTrue(
                "$version: the result no longer says how tall its space is",
                carriers.single().methods.any {
                    it.name == "getAdjustContainerHeight" && it.parameterTypes.isEmpty() && it.returnType == "F"
                },
            )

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

    /**
     * The ways a video goes up over its comments share one offset it goes back to, read off the
     * video once. The extension answers for it, and each way's step has to take the video's place
     * from that answer.
     */
    @Test
    fun `a fitted video goes back to the place the extension names once its comments close`() {
        Fixtures.forEachDeclared { apk ->
            val version = Fixtures.versionOf(apk)
            val container = Fixtures.dexContainer(apk, Opcodes.getDefault())
            val classes = container.dexEntryNames.flatMap { container.getEntry(it)!!.dexFile.classes }
            val steps = classes.flatMap { type -> type.methods.filter { CommentsStepFingerprint.takes(it, type) } }
            assertEquals("$version: steps ${steps.map { it.definingClass }}", 1, steps.size)
            val step = steps.single()
            val baseType = classes.single { it.type == step.definingClass }.superclass
            val base = classes.single { it.type == baseType }
            val resting = restingOffset(base)
            assertTrue("$version: ${base.type} has no one offset and view", resting != null)

            val ways = classes.filter { it.superclass == base.type }.flatMap { it.methods }
                .filter { it.name == step.name && it.parameterTypes == step.parameterTypes }
            assertTrue("$version: ways ${ways.map { it.definingClass }}", ways.size >= 2)
            for (way in ways) {
                val calls = way.implementation!!.instructions.mapNotNull { it.getReference<MethodReference>() }
                assertTrue("$version: ${way.definingClass} goes back to another offset",
                    calls.any { it.name == resting!!.offset.name && it.returnType == "F" && it.parameterTypes.isEmpty() })
                assertTrue("$version: ${way.definingClass} moves no view", calls.any {
                    it.name == "setTranslationY" ||
                        it.returnType == "V" && it.parameterTypes.map(CharSequence::toString) == listOf("Landroid/view/View;", "F")
                })
            }

            val stock = resting!!.offset.implementation!!.instructions.map { it.opcode }
            val hooked = MutableClass(base).answerRestingOffset(resting).implementation!!.instructions.toList()
            assertEquals(
                version,
                stock.dropLast(1) + listOf(
                    Opcode.INVOKE_VIRTUAL, Opcode.MOVE_RESULT_OBJECT, Opcode.INVOKE_STATIC, Opcode.MOVE_RESULT, Opcode.RETURN,
                ),
                hooked.map { it.opcode },
            )
            val ask = hooked[hooked.size - 3]
            assertEquals(
                "Lapp/morphe/extension/tiktok/interaction/VideoFit;->restingOffset(Landroid/view/View;F)F",
                ask.getReference<MethodReference>()!!.signature(),
            )
            val answer = (hooked[hooked.size - 2] as OneRegisterInstruction).registerA
            assertEquals("$version: returns the answer", answer, (hooked.last() as OneRegisterInstruction).registerA)
            assertEquals("$version: hands over what TikTok read", answer, (ask as FiveRegisterInstruction).registerD)
        }
    }

    private fun MethodReference.signature() = "$definingClass->$name(${parameterTypes.joinToString("")})$returnType"

    private fun Method.signature() = "$definingClass->$name(${parameterTypes.joinToString("")})$returnType"
}

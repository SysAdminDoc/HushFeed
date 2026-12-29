/*
 * Copyright 2026 Hushfeed contributors
 * https://github.com/SysAdminDoc/hushfeed
 */
package app.morphe.patches.tiktok.feedfilter

import app.morphe.Fixtures
import app.morphe.patcher.util.proxy.mutableTypes.MutableMethod
import app.morphe.takes
import app.morphe.util.getReference
import com.android.tools.smali.dexlib2.Opcode
import com.android.tools.smali.dexlib2.Opcodes
import com.android.tools.smali.dexlib2.builder.BuilderOffsetInstruction
import com.android.tools.smali.dexlib2.iface.ClassDef
import com.android.tools.smali.dexlib2.iface.instruction.FiveRegisterInstruction
import com.android.tools.smali.dexlib2.iface.instruction.NarrowLiteralInstruction
import com.android.tools.smali.dexlib2.iface.instruction.OneRegisterInstruction
import com.android.tools.smali.dexlib2.iface.reference.MethodReference
import com.android.tools.smali.dexlib2.iface.reference.StringReference
import java.io.File
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

private const val GUARD_SIZE = 6
private const val PROMOTE_SERVICE_INTERFACE =
    "Lcom/ss/android/ugc/aweme/commercialize/promote/interfaces/ICommercePromoteService;"

/**
 * Hide Promote offers on your videos (#695), held to every declared build: each of the promote
 * service's three checks is one method, TikTok asks it through the service's interface and acts
 * on the answer, and the guard in front of it answers no before any of TikTok's code runs.
 */
class PromoteOffersAnchorsTest {
    @Test
    fun `each promote check is one method of the service, guarded to answer no`() {
        Fixtures.forEachDeclared { apk ->
            val version = Fixtures.versionOf(apk)
            val classes = classesOf(apk)
            for ((fingerprint, hook) in promoteOfferChecks) {
                val taken = classes.flatMap { classDef ->
                    classDef.methods.filter { fingerprint.takes(it, classDef) }
                }
                assertEquals("$version $hook: ${taken.map { "${it.definingClass}->${it.name}" }}", 1, taken.size)
                val native = taken.single()
                assertEquals(COMMERCE_PROMOTE_SERVICE, native.definingClass)
                val before = native.implementation!!.instructions.toList()

                val patched = MutableMethod(native)
                patched.answerNoToPromote(hook)
                val after = patched.implementation!!.instructions.toList()
                assertEquals(
                    "$version $hook: the guard",
                    listOf(Opcode.INVOKE_STATIC, Opcode.MOVE_RESULT, Opcode.IF_EQZ, Opcode.CONST_4, Opcode.RETURN, Opcode.NOP),
                    after.take(GUARD_SIZE).map { it.opcode },
                )
                val call = after[0].getReference<MethodReference>()!!
                assertEquals(PROMOTE_OFFERS_CLASS, call.definingClass)
                assertEquals(hook, call.name)
                assertEquals(emptyList<String>(), call.parameterTypes.map { it.toString() })
                assertEquals("Z", call.returnType)
                assertEquals("$version $hook: the answer lands in v0", 0, (after[1] as OneRegisterInstruction).registerA)
                assertEquals("$version $hook: the branch tests the answer", 0, (after[2] as OneRegisterInstruction).registerA)
                assertEquals("$version $hook: a hidden offer gets no", 0, (after[3] as NarrowLiteralInstruction).narrowLiteral)
                assertEquals("$version $hook: and the no is returned", 0, (after[4] as OneRegisterInstruction).registerA)
                assertEquals(
                    "$version $hook: a shown offer skips to TikTok's own code",
                    GUARD_SIZE - 1,
                    (after[2] as BuilderOffsetInstruction).target.location.index,
                )
                assertEquals(
                    "$version $hook: TikTok's own code follows unchanged",
                    before.map { it.opcode }.filter { it != Opcode.NOP },
                    after.drop(GUARD_SIZE).map { it.opcode }.filter { it != Opcode.NOP },
                )
            }
        }
    }

    @Test
    fun `TikTok asks each check through the service interface and acts on the answer`() {
        Fixtures.forEachDeclared { apk ->
            val version = Fixtures.versionOf(apk)
            val classes = classesOf(apk)
            for ((fingerprint, hook) in promoteOfferChecks) {
                val native = classes.flatMap { classDef -> classDef.methods.filter { fingerprint.takes(it, classDef) } }.single()
                val proto = native.parameterTypes.joinToString("") { it.toString() }
                var acted = 0
                classes.forEach { classDef ->
                    classDef.methods.forEach { caller ->
                        val instructions = caller.implementation?.instructions?.toList() ?: return@forEach
                        instructions.forEachIndexed { index, instruction ->
                            val ref = instruction.getReference<MethodReference>() ?: return@forEachIndexed
                            if (ref.definingClass != PROMOTE_SERVICE_INTERFACE || ref.name != native.name) return@forEachIndexed
                            if (ref.parameterTypes.joinToString("") { it.toString() } != proto) return@forEachIndexed
                            val result = instructions.getOrNull(index + 1) ?: return@forEachIndexed
                            if (result.opcode != Opcode.MOVE_RESULT) return@forEachIndexed
                            val next = instructions.getOrNull(index + 2) ?: return@forEachIndexed
                            val answer = (result as OneRegisterInstruction).registerA
                            // The button's caller hands the answer straight to the row's setter.
                            if (next.opcode == Opcode.IF_EQZ || next.opcode == Opcode.IF_NEZ || next.opcode == Opcode.RETURN ||
                                (next is FiveRegisterInstruction && answer in next.registersOf())
                            ) acted++
                        }
                    }
                }
                assertTrue("$version $hook: no caller acts on ${native.name}$proto", acted >= 1)
            }
        }
    }

    /**
     * The Promote bubble over a video you posted (#695): one runnable shows it, only for a PROMOTE
     * bubble with text, logging Promote_bubble_show from the listener it hands the tip. The guard
     * in front returns before any of that runs.
     */
    @Test
    fun `the Promote bubble's runnable is one method, guarded to return before it shows`() {
        Fixtures.forEachDeclared { apk ->
            val version = Fixtures.versionOf(apk)
            val classes = classesOf(apk)
            val taken = classes.flatMap { classDef ->
                classDef.methods.filter { PromoteBubbleFingerprint.takes(it, classDef) }
            }
            assertEquals("$version: ${taken.map { "${it.definingClass}->${it.name}" }}", 1, taken.size)
            val native = taken.single()
            val before = native.implementation!!.instructions.toList()
            val references = before.mapNotNull { it.getReference<MethodReference>() }
            assertTrue("$version: it doesn't read the bubble", references.any { it.name == "getBubbleInfo" })
            // The listener it hands the tip is the one that logs the bubble as shown.
            val listener = before.mapNotNull { it.getReference<MethodReference>() }
                .filter { it.name == "<init>" && it.definingClass != native.definingClass }
                .mapNotNull { ref -> classes.firstOrNull { it.type == ref.definingClass } }
                .filter { listenerClass ->
                    listenerClass.methods.any { method ->
                        method.implementation?.instructions?.any {
                            (it.getReference<StringReference>())?.string == "Promote_bubble_show"
                        } == true
                    }
                }
            assertEquals("$version: no listener of it logs Promote_bubble_show", 1, listener.size)

            val patched = MutableMethod(native)
            patched.skipPromoteBubble()
            val after = patched.implementation!!.instructions.toList()
            assertEquals(
                "$version: the guard",
                listOf(Opcode.INVOKE_STATIC, Opcode.MOVE_RESULT, Opcode.IF_EQZ, Opcode.RETURN_VOID, Opcode.NOP),
                after.take(5).map { it.opcode },
            )
            val call = after[0].getReference<MethodReference>()!!
            assertEquals(PROMOTE_OFFERS_CLASS, call.definingClass)
            assertEquals("hideBubble", call.name)
            assertEquals("Z", call.returnType)
            assertEquals("$version: a shown bubble skips to TikTok's own code", 4,
                (after[2] as BuilderOffsetInstruction).target.location.index)
            assertEquals(
                "$version: TikTok's own code follows unchanged",
                before.map { it.opcode }.filter { it != Opcode.NOP },
                after.drop(5).map { it.opcode }.filter { it != Opcode.NOP },
            )
        }
    }

    /** The banner the first check decides on is the one the banner filter takes out by key. */
    @Test
    fun `the banner check's caller looks for the banner key the filter removes`() {
        Fixtures.forEachDeclared { apk ->
            val version = Fixtures.versionOf(apk)
            val classes = classesOf(apk)
            val check = classes.flatMap { classDef ->
                classDef.methods.filter { PromoteBannerCheckFingerprint.takes(it, classDef) }
            }.single()
            val callers = classes.flatMap { it.methods }.filter { caller ->
                val instructions = caller.implementation?.instructions?.toList() ?: return@filter false
                instructions.any {
                    val ref = it.getReference<MethodReference>()
                    ref?.definingClass == PROMOTE_SERVICE_INTERFACE && ref.name == check.name
                } && instructions.any {
                    (it.opcode == Opcode.CONST_STRING || it.opcode == Opcode.CONST_STRING_JUMBO) &&
                        (it.getReference<StringReference>())?.string == "bottom_banner_promote_video_entrance"
                }
            }
            assertTrue("$version: no caller of ${check.name} reads the Promote banner's key", callers.isNotEmpty())
        }
    }

    private fun FiveRegisterInstruction.registersOf(): List<Int> =
        listOf(registerC, registerD, registerE, registerF, registerG).take(registerCount)

    private fun classesOf(apk: File): List<ClassDef> {
        val byType = LinkedHashMap<String, ClassDef>()
        val container = Fixtures.dexContainer(apk, Opcodes.getDefault())
        for (entry in container.dexEntryNames) {
            for (classDef in container.getEntry(entry)!!.dexFile.classes) byType.putIfAbsent(classDef.type, classDef)
        }
        return byType.values.toList()
    }
}

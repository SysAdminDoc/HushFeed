/*
 * Copyright 2026 Hushfeed contributors
 * https://github.com/SysAdminDoc/hushfeed
 */
package app.morphe.patches.tiktok.misc.inbox

import app.morphe.Fixtures
import app.morphe.patcher.patch.PatchException
import app.morphe.patcher.util.proxy.mutableTypes.MutableMethod
import app.morphe.takes
import app.morphe.util.getReference
import com.android.tools.smali.dexlib2.AccessFlags
import com.android.tools.smali.dexlib2.Opcode
import com.android.tools.smali.dexlib2.Opcodes
import com.android.tools.smali.dexlib2.builder.BuilderOffsetInstruction
import com.android.tools.smali.dexlib2.iface.ClassDef
import com.android.tools.smali.dexlib2.iface.instruction.OneRegisterInstruction
import com.android.tools.smali.dexlib2.iface.reference.FieldReference
import com.android.tools.smali.dexlib2.iface.reference.MethodReference
import com.android.tools.smali.dexlib2.iface.reference.StringReference
import com.android.tools.smali.dexlib2.immutable.ImmutableMethod
import com.android.tools.smali.dexlib2.immutable.ImmutableMethodImplementation
import com.android.tools.smali.dexlib2.immutable.instruction.ImmutableInstruction10x
import com.android.tools.smali.dexlib2.immutable.instruction.ImmutableInstruction35c
import com.android.tools.smali.dexlib2.immutable.reference.ImmutableMethodReference
import java.io.File
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Test

private const val EMAIL_BANNER_SUFFIX = "/UgTopInboxBannerAssem;"
private const val EMAIL_CONTROLS = "Lapp/morphe/extension/tiktok/inbox/InboxControls;"

/**
 * What the email prompt switch (#641) hooks, held to each declared build: the resume of the
 * Inbox's "Subscribe to get emails" banner, which posts the banner, and the create that clears
 * the slot before it. The guard goes right after the resume's call to its base class, so the
 * Assem's own lifecycle still runs and only the part that posts the banner is skipped.
 */
class InboxEmailBannerAnchorsTest {
    @Test
    fun `each declared build has one email banner resume and the fingerprint takes exactly it`() {
        Fixtures.forEachDeclared { apk ->
            val version = Fixtures.versionOf(apk)
            val banners = classesEndingWith(apk, EMAIL_BANNER_SUFFIX)
            assertEquals("$version: email banner classes ${banners.map { it.type }}", 1, banners.size)
            val classDef = banners.single()
            assertTrue(
                "$version: the email banner is no longer an InboxBannerAssem",
                classDef.superclass.orEmpty().endsWith("/InboxBannerAssem;"),
            )
            val taken = classDef.methods.filter { InboxEmailBannerResumeFingerprint.takes(it, classDef) }
            assertEquals("$version: resumes matched ${taken.map { it.name }}", 1, taken.size)
            val resume = taken.single()
            assertFalse("$version: the resume is static", AccessFlags.STATIC.isSet(resume.accessFlags))
            assertTrue(
                "$version: ${resume.implementation!!.registerCount} registers leave no local for the guard",
                resume.implementation!!.registerCount >= 2,
            )
            val supers = resume.implementation!!.instructions.filter {
                it.opcode == Opcode.INVOKE_SUPER && it.getReference<MethodReference>()?.name == "onResume"
            }
            assertEquals("$version: the resume's calls to its base class's onResume", 1, supers.size)
        }
    }

    /**
     * The hook skips everything the resume does after its base class's, so what the slot holds
     * is what onCreate posted: a pair whose first member is DISMISS. The resume is the one that
     * posts TOP_SHOW, the banner's id with it.
     */
    @Test
    fun `the create clears the slot and the resume is what posts the banner`() {
        Fixtures.forEachDeclared { apk ->
            val version = Fixtures.versionOf(apk)
            val classDef = classesEndingWith(apk, EMAIL_BANNER_SUFFIX).single()
            val create = classDef.methods.single { it.name == "onCreate" && it.parameterTypes.isEmpty() }
            val created = create.implementation!!.instructions.mapNotNull { it.getReference<FieldReference>() }
                .map { it.name }.toSet()
            assertTrue("$version: onCreate posts $created", "DISMISS" in created)
            assertFalse("$version: onCreate shows the banner itself", "TOP_SHOW" in created)

            val resume = classDef.methods.single { InboxEmailBannerResumeFingerprint.takes(it, classDef) }
            val instructions = resume.implementation!!.instructions.toList()
            val superIndex = instructions.indexOfFirst {
                it.opcode == Opcode.INVOKE_SUPER && it.getReference<MethodReference>()?.name == "onResume"
            }
            val posted = instructions.drop(superIndex + 1).mapNotNull { it.getReference<FieldReference>() }
                .map { it.name }.toSet()
            assertTrue("$version: the resume posts $posted", "TOP_SHOW" in posted)
            assertTrue(
                "$version: the resume no longer posts its id after the base call",
                instructions.drop(superIndex + 1).any {
                    // 48.2.1 loads it with const-string/jumbo.
                    (it.opcode == Opcode.CONST_STRING || it.opcode == Opcode.CONST_STRING_JUMBO) &&
                        it.getReference<StringReference>()?.string == EMAIL_BANNER_ID
                },
            )
        }
    }

    @Test
    fun `the guard goes right after the base call and jumps back onto the resume's own next instruction`() {
        Fixtures.forEachDeclared { apk ->
            val version = Fixtures.versionOf(apk)
            val classDef = classesEndingWith(apk, EMAIL_BANNER_SUFFIX).single()
            val native = classDef.methods.single { InboxEmailBannerResumeFingerprint.takes(it, classDef) }
            val before = native.implementation!!.instructions.toList()
            val superIndex = before.indexOfFirst {
                it.opcode == Opcode.INVOKE_SUPER && it.getReference<MethodReference>()?.name == "onResume"
            }

            val guarded = MutableMethod(native)
            guarded.hideEmailBanner("Hide inbox items")
            val after = guarded.implementation!!.instructions.toList()

            assertEquals(
                "$version: the guard",
                listOf(Opcode.INVOKE_STATIC, Opcode.MOVE_RESULT, Opcode.IF_EQZ, Opcode.RETURN_VOID),
                after.subList(superIndex + 1, superIndex + 5).map { it.opcode },
            )
            val call = after[superIndex + 1].getReference<MethodReference>()!!
            assertEquals(EMAIL_CONTROLS, call.definingClass)
            assertEquals("shouldHideEmailBanner", call.name)
            assertEquals("Z", call.returnType)
            assertTrue(call.parameterTypes.isEmpty())
            assertEquals(0, (after[superIndex + 2] as OneRegisterInstruction).registerA)
            assertEquals(0, (after[superIndex + 3] as OneRegisterInstruction).registerA)
            val kept = (after[superIndex + 3] as BuilderOffsetInstruction).target.location.index
            assertEquals("$version: the guard's way through", superIndex + 5, kept)
            assertEquals(before[superIndex + 1].opcode, after[kept].opcode)
            // Everything else is TikTok's, in its own order.
            val stock = after.take(superIndex + 1) + after.drop(superIndex + 5)
            assertEquals(
                before.filter { it.opcode != Opcode.NOP }.map { it.opcode.kind() },
                stock.filter { it.opcode != Opcode.NOP }.map { it.opcode.kind() },
            )
        }
    }

    @Test
    fun `a resume with no local register for the answer stops the patch`() {
        val superCall = ImmutableInstruction35c(
            Opcode.INVOKE_SUPER, 1, 0, 0, 0, 0, 0,
            ImmutableMethodReference("Lfixture/Base;", "onResume", emptyList(), "V"),
        )
        val tight = MutableMethod(
            ImmutableMethod(
                "Lfixture/UgTopInboxBannerAssem;", "onResume", emptyList(), "V",
                AccessFlags.PUBLIC.value, null, null,
                ImmutableMethodImplementation(1, listOf(superCall, ImmutableInstruction10x(Opcode.RETURN_VOID)), null, null),
            ),
        )
        val before = tight.implementation!!.instructions.toList()
        assertThrows(PatchException::class.java) { tight.hideEmailBanner("Hide inbox items") }
        assertEquals(before, tight.implementation!!.instructions.toList())
    }

    /** GOTO_16 and GOTO_32 read as GOTO: an insert can push a plain goto past its reach. */
    private fun Opcode.kind(): Opcode = if (this == Opcode.GOTO_16 || this == Opcode.GOTO_32) Opcode.GOTO else this

    /** The classes of one build whose type ends as given, found by walking the dex once. */
    private fun classesEndingWith(apk: File, suffix: String): List<ClassDef> {
        val found = mutableListOf<ClassDef>()
        val container = Fixtures.dexContainer(apk, Opcodes.getDefault())
        for (entry in container.dexEntryNames) {
            for (classDef in container.getEntry(entry)!!.dexFile.classes) {
                if (classDef.type.endsWith(suffix)) found += classDef
            }
        }
        return found
    }
}

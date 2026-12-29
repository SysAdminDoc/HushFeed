package app.morphe.patches.tiktok.promobanners

import app.morphe.Fixtures
import app.morphe.patcher.util.proxy.mutableTypes.MutableMethod
import app.morphe.takes
import app.morphe.util.getReference
import com.android.tools.smali.dexlib2.Opcode
import com.android.tools.smali.dexlib2.iface.instruction.RegisterRangeInstruction
import com.android.tools.smali.dexlib2.iface.instruction.OneRegisterInstruction
import com.android.tools.smali.dexlib2.iface.reference.FieldReference
import com.android.tools.smali.dexlib2.iface.reference.MethodReference
import com.android.tools.smali.dexlib2.iface.reference.StringReference
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class ProfileHighlightsAnchorsTest {
    @Test fun highlightsUseTheLocalHeaderCopyAfterNativeRegistration() {
        Fixtures.forEachDeclared { apk ->
            val dex = Fixtures.dexContainer(apk)
            val header = "Lcom/ss/android/ugc/profile/platform/business/header/"
            val assembly = header + "assemble/ProfileHeaderComponent;"
            val child = header + "business/storyhighlights/assemble/ProfileHeaderStoryHighlightsComponent;"
            val baseType = "Lcom/ss/android/ugc/profile/platform/base/component/BaseContainerComponent;"
            val types = setOf(PROFILE_PLATFORM_CONTAINER, baseType, assembly, child)
            val found = dex.dexEntryNames.flatMap { dex.getEntry(it)!!.dexFile.classes.filter { c -> c.type in types } }
                .associateBy { it.type }
            val host = found.getValue(PROFILE_PLATFORM_CONTAINER)
            val native = host.methods.single { ProfilePlatformAssembleFingerprint.takes(it, host) }
            val method = MutableMethod(native)
            method.filterProfilePlatformComponents()
            method.offerHighlights()
            val code = method.implementation!!.instructions.toList()
            val p0 = native.implementation!!.registerCount - 2
            val hook = code.first() as RegisterRangeInstruction
            assertEquals(Opcode.INVOKE_STATIC_RANGE, hook.opcode)
            assertEquals(p0, hook.startRegister)
            assertEquals(2, hook.registerCount)
            assertEquals("highlights", code.first().getReference<MethodReference>()!!.name)
            assertEquals(p0 + 1, (code[1] as OneRegisterInstruction).registerA)
            assertEquals("components", code[2].getReference<MethodReference>()!!.name)
            assertEquals(native.implementation!!.instructions.map { it.opcode }, code.drop(4).map { it.opcode })
            val base = found.getValue(baseType)
            val self = "LLJL"
            val registry = "LLJJJIL"
            assertTrue(host.methods.any { m ->
                val code = m.implementation?.instructions?.toList().orEmpty()
                code.any { it.getReference<FieldReference>()?.name == "LLLFF" } &&
                    // ProfileShortcuts reads the profile through this getter (48.3.3's ri1).
                    code.any { it.getReference<MethodReference>()?.name == "Vh1" } &&
                    code.any { it.getReference<MethodReference>()?.name == "getUid" }
            })
            assertTrue(base.methods.any { m ->
                val body = m.implementation?.instructions?.toList().orEmpty()
                body.indices.any { i ->
                    i >= 2 && body[i].opcode == Opcode.IPUT_BOOLEAN &&
                        body[i].getReference<FieldReference>()?.name == self &&
                        body[i - 2].getReference<MethodReference>()?.definingClass ==
                        "Lcom/ss/android/ugc/aweme/profile/ui/ability/ProfileBaseAbility;" &&
                        body[i - 2].getReference<MethodReference>()?.name == "F0"
                }
            })
            assertTrue(base.methods.any { m ->
                m.implementation?.instructions?.any { it.opcode == Opcode.IGET_OBJECT &&
                    it.getReference<FieldReference>()?.name == registry } == true && m.name == "fu"
            })
            fun keys(type: String) = found.getValue(type).methods.flatMap { m ->
                m.implementation?.instructions?.mapNotNull { it.getReference<StringReference>()?.string }.orEmpty()
            }
            assertTrue("story_highlight" in keys(assembly))
            assertTrue("story_highlight_collection_base_item" in keys(child))
        }
    }
}

/*
 * Copyright 2026 Hushfeed contributors
 * https://github.com/SysAdminDoc/hushfeed
 */
package app.morphe.patches.tiktok.promobanners

import app.morphe.Fixtures
import app.morphe.patcher.util.proxy.mutableTypes.MutableMethod
import app.morphe.patches.tiktok.profile.PROFILE_BACKGROUND_COMPONENT
import app.morphe.patches.tiktok.profile.backgroundJsonReader
import app.morphe.takes
import app.morphe.util.getReference
import com.android.tools.smali.dexlib2.Opcodes
import com.android.tools.smali.dexlib2.iface.Method
import com.android.tools.smali.dexlib2.iface.instruction.TwoRegisterInstruction
import com.android.tools.smali.dexlib2.iface.reference.MethodReference
import com.android.tools.smali.dexlib2.iface.reference.StringReference
import com.android.tools.smali.dexlib2.iface.reference.TypeReference
import com.android.tools.smali.dexlib2.iface.value.StringEncodedValue
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class ProfileHistoryShortcutsAnchorsTest {
    @Test
    fun `both conversion hooks pass the profile and native reader for a routed advanced feature`() {
        Fixtures.forEachDeclared { apk ->
            val found = mutableListOf<Pair<Method, Int>>()
            val dex = Fixtures.dexContainer(apk, Opcodes.getDefault())
            val classes = dex.dexEntryNames.asSequence().flatMap { dex.getEntry(it)!!.dexFile.classes.asSequence() }
                .onEach { owner ->
                    for (method in owner.methods) {
                        if (OwnProfileConversionFingerprint.takes(method, owner)) found += method to 0
                        if (ProfileConversionFingerprint.takes(method, owner)) found += method to 1
                    }
                }.filter { it.type.startsWith("Lcom/ss/android/ugc/profile/platform/") }.associateBy { it.type }
            val reader = checkNotNull(classes.getValue(PROFILE_BACKGROUND_COMPONENT).backgroundJsonReader())
            assertEquals(listOf(0, 1), found.map { it.second }.sorted())
            for ((method, index) in found) {
                val patched = MutableMethod(method)
                patched.filterProfileUserParameter(index, reader)
                val code = patched.implementation!!.instructions.toList()
                assertEquals(method.implementation!!.registerCount - 1, (code[0] as TwoRegisterInstruction).registerB)
                assertEquals(reader, code[1].getReference<TypeReference>()!!.type)
                val call = code[2].getReference<MethodReference>()!!
                assertEquals("onProfileData", call.name)
                assertEquals(listOf("Lcom/ss/android/ugc/profile/platform/base/data/ProfileUser;", "Ljava/lang/Class;"),
                    call.parameterTypes.map(CharSequence::toString))
            }
            fun checkKey(type: String, field: String, key: String) {
                val owner = classes.getValue("Lcom/ss/android/ugc/profile/platform/base/data/$type;")
                val names = owner.fields.single { it.name == field }.annotations.flatMap { it.elements }
                    .mapNotNull { (it.value as? StringEncodedValue)?.value }
                assertTrue("$type.$field", key in names)
            }
            checkKey("ProfileComponents", "componentName", "name")
            checkKey("ProfileComponents", "componentId", "component_id")
            checkKey("ProfileComponents", "bizData", "biz_data")
            checkKey("ProfileComponents", "actions", "actions")
            checkKey("Action", "type", "type")
            checkKey("Action", "router", "router")
            checkKey("Action\$RouterInfo", "url", "url")
            val base = classes.values.single { it.type.endsWith("/HeaderAdvancedFeatureBaseUIComponent;") }
            assertTrue(base.methods.any { method ->
                val code = method.implementation?.instructions?.toList().orEmpty()
                val calls = code.mapNotNull { it.getReference<MethodReference>()?.name }
                code.any { it.getReference<StringReference>()?.string == "router" } &&
                    calls.containsAll(listOf("getRouter", "getUrl", "buildRoute", "open"))
            })
        }
    }
}

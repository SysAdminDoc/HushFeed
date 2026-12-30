/*
 * Copyright 2026 Hushfeed contributors
 * https://github.com/SysAdminDoc/hushfeed
 */
package app.morphe.patches.tiktok.misc.navigation

import app.morphe.Fixtures
import app.morphe.patcher.util.proxy.mutableTypes.MutableMethod
import app.morphe.takes
import app.morphe.util.getReference
import com.android.tools.smali.dexlib2.AccessFlags
import com.android.tools.smali.dexlib2.Opcode
import com.android.tools.smali.dexlib2.Opcodes
import com.android.tools.smali.dexlib2.iface.ClassDef
import com.android.tools.smali.dexlib2.iface.reference.MethodReference
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Friends, Discover, Community and Shop on the bottom bar together: TikTok fills the bar in one
 * method, and the extension puts more tabs in its answer with TikTok's own calls.
 */
class SeveralBottomTabsAnchorTest {
    @Test
    fun `each declared build fills its bottom bar in one method whose calls the extension can make`() {
        Fixtures.forEachDeclared { apk ->
            val version = Fixtures.versionOf(apk)
            val classes = HashMap<String, ClassDef>()
            val container = Fixtures.dexContainer(apk, Opcodes.getDefault())
            container.dexEntryNames.forEach { entry ->
                container.getEntry(entry)!!.dexFile.classes.forEach { classes.putIfAbsent(it.type, it) }
            }
            val fills = classes.values.flatMap { owner -> owner.methods.filter { BottomTabsFingerprint.takes(it, owner) } }
            assertEquals("$version: methods that fill the bar", 1, fills.size)
            val calls = fills.single().bottomTabCalls()!!
            for (call in calls.all()) {
                val owner = classes.getValue(call.definingClass)
                val method = owner.methods.single {
                    it.name == call.name && it.returnType == call.returnType &&
                        it.parameterTypes.map(CharSequence::toString) == call.parameterTypes.map(CharSequence::toString)
                }
                assertTrue("$version: $call isn't public", AccessFlags.PUBLIC.isSet(method.accessFlags))
                assertTrue("$version: ${owner.type} isn't public", AccessFlags.PUBLIC.isSet(owner.accessFlags))
            }

            val returns = fills.single().implementation!!.instructions.count { it.opcode == Opcode.RETURN_OBJECT }
            val patched = MutableMethod(fills.single()).apply { offerMoreBottomTabs() }.implementation!!.instructions.toList()
            val hooks = patched.count { it.getReference<MethodReference>()?.name == "addTabs" }
            assertEquals("$version: hooks", returns, hooks)
        }
    }
}

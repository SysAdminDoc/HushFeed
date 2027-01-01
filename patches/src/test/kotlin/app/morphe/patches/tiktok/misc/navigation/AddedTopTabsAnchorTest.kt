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
import com.android.tools.smali.dexlib2.iface.reference.StringReference
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/** Tabs added above the feed (#867): TikTok makes the row from one list, and looks its tabs up by layout key. */
class AddedTopTabsAnchorTest {
    @Test
    fun `each declared build makes its top row in one method whose list and lookups the extension can use`() {
        Fixtures.forEachDeclared { apk ->
            val version = Fixtures.versionOf(apk)
            val classes = HashMap<String, ClassDef>()
            val container = Fixtures.dexContainer(apk, Opcodes.getDefault())
            container.dexEntryNames.forEach { entry ->
                container.getEntry(entry)!!.dexFile.classes.forEach { classes.putIfAbsent(it.type, it) }
            }
            val makers = classes.values.flatMap { owner -> owner.methods.filter { TopTabsFingerprint.takes(it, owner) } }
            assertEquals("$version: methods that make the row", 1, makers.size)
            val calls = classes.getValue(makers.single().definingClass).topTabCalls()!!
            for (call in calls.all()) {
                val owner = classes.getValue(call.definingClass)
                val method = owner.methods.single {
                    it.name == call.name && it.returnType == call.returnType &&
                        it.parameterTypes.map(CharSequence::toString) == call.parameterTypes.map(CharSequence::toString)
                }
                assertTrue("$version: $call isn't public", AccessFlags.PUBLIC.isSet(method.accessFlags))
                assertTrue("$version: ${owner.type} isn't public", AccessFlags.PUBLIC.isSet(owner.accessFlags))
            }

            // The tab's list is TikTok's copy, filled one instruction earlier, so it can take more.
            val patched = MutableMethod(makers.single()).apply { offerMoreTopTabs() }.implementation!!.instructions.toList()
            val hook = patched.indexOfFirst { it.getReference<MethodReference>()?.name == "addTo" }
            assertEquals("$version: what the hook follows", "Ljava/util/ArrayList;",
                patched[hook - 1].getReference<MethodReference>()?.definingClass)

            // The keys the extension asks with are the ones TikTok's layout names its tabs by.
            val keys = classes.values.filter { owner ->
                owner.staticFields.any { it.name == "STEM" } && owner.staticFields.any { it.name == "TOP_LIVE" }
            }.flatMap { owner -> owner.methods.filter { it.name == "<clinit>" } }
                .flatMap { it.implementation!!.instructions }
                .filter { it.opcode == Opcode.CONST_STRING || it.opcode == Opcode.CONST_STRING_JUMBO }
                .mapNotNull { it.getReference<StringReference>()?.string }.toSet()
            val asked = setOf("explore", "mall", "stem", "drama", "nearby")
            assertEquals("$version: layout keys", asked, asked intersect keys)
        }
    }
}

package app.morphe.patches.tiktok.misc.navigation

import app.morphe.Fixtures
import com.android.tools.smali.dexlib2.AccessFlags
import com.android.tools.smali.dexlib2.Opcodes
import com.android.tools.smali.dexlib2.iface.ClassDef
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * What the menu on a held bottom tab reaches by reflection (#762), held to every fixture: TikTok's
 * tab host, whose methods the extension finds by their shape, and the account sheet's opener,
 * whose name is kept but whose origin class is not.
 */
class TabHoldMenuShapesTest {
    private fun classes(apk: java.io.File): Map<String, ClassDef> {
        val container = Fixtures.dexContainer(apk, Opcodes.getDefault())
        val found = HashMap<String, ClassDef>()
        for (entry in container.dexEntryNames) {
            for (classDef in container.getEntry(entry)!!.dexFile.classes) found[classDef.type] = classDef
        }
        return found
    }

    @Test
    fun `TikTok's tab host has one getter by activity and one switch by bundle, tag and flag`() {
        for (apk in Fixtures.apks()) {
            val classes = classes(apk)
            val host = classes["Lcom/bytedance/hox/Hox;"]
            assertTrue("${apk.name}: the tab host is gone", host != null)
            val getters = host!!.methods.filter {
                AccessFlags.STATIC.isSet(it.accessFlags) && it.returnType == host.type && it.parameterTypes.size == 1
            }
            assertEquals("${apk.name}: ${getters.map { it.name }}", 1, getters.size)
            val activity = classes[getters.single().parameterTypes.single().toString()]
            assertTrue("${apk.name}: the getter doesn't take TikTok's activity",
                activity != null && activity.methods.any { it.name == "getSupportFragmentManager" && it.parameterTypes.isEmpty() })
            val switches = host.methods.filter {
                !AccessFlags.STATIC.isSet(it.accessFlags) && it.returnType == "V" &&
                    it.parameterTypes.map { type -> type.toString() } == listOf("Landroid/os/Bundle;", "Ljava/lang/String;", "Z")
            }
            assertEquals("${apk.name}: ${switches.map { it.name }}", 1, switches.size)
        }
    }

    @Test
    fun `the account sheet's opener takes an origin made of six strings and a mask`() {
        for (apk in Fixtures.apks()) {
            val classes = classes(apk)
            val service = classes["Lcom/ss/android/ugc/aweme/profile/IProfileService;"]
            val openers = service?.methods?.filter { it.name == "showInChooseAccountBottomSheet" }.orEmpty()
            assertEquals("${apk.name}: ${openers.size} openers", 1, openers.size)
            val takes = openers.single().parameterTypes.map { it.toString() }
            assertEquals("${apk.name}: $takes", 6, takes.size)
            assertEquals("${apk.name}: $takes", "Ljava/lang/String;", takes[2])
            val made = classes[takes[1]]?.methods?.filter { it.name == "<init>" }.orEmpty()
                .map { init -> init.parameterTypes.joinToString("") }
            assertTrue("${apk.name}: ${takes[1]} is made by $made", "Ljava/lang/String;".repeat(6) + "I" in made)
        }
    }
}

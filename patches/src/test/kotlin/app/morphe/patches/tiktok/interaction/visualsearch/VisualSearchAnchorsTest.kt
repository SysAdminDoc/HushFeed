/*
 * Copyright 2026 Hushfeed contributors
 * https://github.com/SysAdminDoc/hushfeed
 */
package app.morphe.patches.tiktok.interaction.visualsearch

import app.morphe.Fixtures
import app.morphe.patches.tiktok.feedfilter.VISUAL_SEARCH_SERVICE
import com.android.tools.smali.dexlib2.AccessFlags
import com.android.tools.smali.dexlib2.Opcodes
import com.android.tools.smali.dexlib2.iface.ClassDef
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

private const val AWEME = "Lcom/ss/android/ugc/aweme/feed/model/Aweme;"
private const val SEARCH_INFO = "Lcom/ss/android/ugc/aweme/feed/model/search/VisualSearchInfoStruct;"

/** What `Search this image` (#784) and the profile picture's "+" (#783) read by reflection, held to each declared build. */
class VisualSearchAnchorsTest {
    @Test
    fun `each declared build opens its image search and names its avatar badges as the extension expects`() {
        Fixtures.forEachDeclared { apk ->
            val version = Fixtures.versionOf(apk)
            val named = HashMap<String, ClassDef>()
            var badges = 0
            val container = Fixtures.dexContainer(apk, Opcodes.getDefault())
            for (entry in container.dexEntryNames) {
                for (classDef in container.getEntry(entry)!!.dexFile.classes) {
                    val type = classDef.type
                    if (type == VISUAL_SEARCH_SERVICE || type == AWEME || type == SEARCH_INFO) named.putIfAbsent(type, classDef)
                    if (classDef.superclass == "Landroid/widget/FrameLayout;" && classDef.virtualMethods.any {
                            it.name == "setContainerView" &&
                                it.parameterTypes.singleOrNull()?.toString()?.endsWith("/AvatarComponentView;") == true
                        }
                    ) badges++
                }
            }
            val service = named.getValue(VISUAL_SEARCH_SERVICE)
            val openers = service.methods.filter { method ->
                val takes = method.parameterTypes.map { it.toString() }
                method.returnType == "V" && takes.size == 4 && takes[1] == "Landroid/graphics/Bitmap;" &&
                    takes[2] == AWEME && takes[3] == "Ljava/lang/String;"
            }
            assertEquals("$version: openers", 1, openers.size)
            assertEquals("$version: isFeatureAvailable", 1, service.methods.count {
                it.name == "isFeatureAvailable" && it.parameterTypes.isEmpty() && it.returnType == "Z"
            })
            assertTrue("$version: getVisualSearchInfo", named.getValue(AWEME).methods.any {
                it.name == "getVisualSearchInfo" && it.returnType == SEARCH_INFO
            })
            val allowed = named.getValue(SEARCH_INFO).fields.single { it.name == "authorVisualSearchEnable" }
            assertEquals(version, "Ljava/lang/Integer;", allowed.type)
            assertTrue(version, AccessFlags.PUBLIC.isSet(allowed.accessFlags))
            assertTrue("$version: no avatar badge", badges > 0)
        }
    }
}

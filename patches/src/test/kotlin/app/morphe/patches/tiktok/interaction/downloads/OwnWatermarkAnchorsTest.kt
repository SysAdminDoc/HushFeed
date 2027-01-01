/*
 * Copyright 2026 Hushfeed contributors
 * https://github.com/SysAdminDoc/hushfeed
 */
package app.morphe.patches.tiktok.interaction.downloads

import app.morphe.Fixtures
import app.morphe.util.getReference
import com.android.tools.smali.dexlib2.AccessFlags
import com.android.tools.smali.dexlib2.Opcode
import com.android.tools.smali.dexlib2.Opcodes
import com.android.tools.smali.dexlib2.iface.ClassDef
import com.android.tools.smali.dexlib2.iface.Method
import com.android.tools.smali.dexlib2.iface.reference.StringReference
import java.io.File
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * The names a save with TikTok's watermark reads and calls (#873): the marked copy TikTok's own
 * save asks for first, its answer on who draws the mark, and the step that draws it on the phone.
 * The extension reaches all of them by reflection, so a rename here would send every such save
 * back to the server's copy without a word at build time.
 */
class OwnWatermarkAnchorsTest {
    @Test
    fun `TikTok's step for drawing its mark takes what the extension fills in`() = Fixtures.forEachDeclared { apk ->
        val found = find(apk)
        val service = found.getValue(SERVICE)
        assertTrue(AccessFlags.INTERFACE.isSet(service.accessFlags))
        for (name in listOf("prepareDataForI18n", "waterMark")) assertEquals("V", service.only(name, BUILDER).returnType)
        service.only("cancelWaterMark")

        val builder = found.getValue(BUILDER)
        assertTrue(AccessFlags.PUBLIC.isSet(builder.only("<init>").accessFlags))
        for ((name, type) in SETTERS) assertTrue(name, AccessFlags.PUBLIC.isSet(builder.only(name, type).accessFlags))
        assertEquals("aigcLabelType", "I", builder.fields.single { it.name == "aigcLabelType" }.type)
        val params = builder.methods.single { it.name == "setWaterParams" }.parameterTypes.map(CharSequence::toString)
        assertEquals(2, params.size)
        assertEquals(VIDEO, params[1])

        assertEquals(
            mapOf(
                "onCancel" to emptyList(), "onError" to listOf("I"), "onProgress" to listOf("I"),
                "onStart" to emptyList(), "onSuccess" to listOf(STRING),
            ),
            found.getValue(LISTENER).methods.associate { it.name to it.parameterTypes.map(CharSequence::toString) },
        )

        // One method of the share service wraps a user the way setWaterParams wants its creator.
        val wrappers = found.getValue(SHARE_SERVICE).methods.filter {
            it.parameterTypes.map(CharSequence::toString) == listOf(USER) &&
                assignable(apk, it.returnType, params[0])
        }
        assertEquals("ways to wrap the creator", 1, wrappers.size)

        val services = found.getValue(SERVICES).only("pluggableSpi", "Ljava/lang/Class;")
        assertTrue(AccessFlags.STATIC.isSet(services.accessFlags) && AccessFlags.PUBLIC.isSet(services.accessFlags))
    }

    @Test
    fun `the marked copy and TikTok's answer on who draws the mark are where the save reads them`() =
        Fixtures.forEachDeclared { apk ->
            val found = find(apk)
            assertEquals(STRING, found.getValue(VIDEO).only("getMiscDownloadAddrs").returnType)
            assertEquals("I", found.getValue(ACL).fields.single { it.name == "transcode" }.type)
            assertTrue("the scene TikTok's own save asks for first", found.getValue(SCENE_READER).methods.any())
            // The extension hands TikTok's scene on as an address of its own.
            val address = found.getValue(URL_MODEL)
            assertTrue(!AccessFlags.FINAL.isSet(address.accessFlags))
            assertTrue(AccessFlags.PUBLIC.isSet(address.only("<init>").accessFlags))
            for (name in listOf("getUri", "getUrlKey", "getUrlList", "getSize")) {
                assertTrue(name, !AccessFlags.FINAL.isSet(address.only(name).accessFlags))
            }
        }

    private fun ClassDef.only(name: String, vararg types: String): Method = methods.single {
        it.name == name && it.parameterTypes.map(CharSequence::toString) == types.toList()
    }

    private fun assignable(apk: File, type: String, wanted: String): Boolean {
        val container = Fixtures.dexContainer(apk, Opcodes.getDefault())
        val parents = mutableMapOf<String, List<String>>()
        for (entry in container.dexEntryNames) for (owner in container.getEntry(entry)!!.dexFile.classes) {
            parents[owner.type] = owner.interfaces + listOfNotNull(owner.superclass)
        }
        val seen = mutableSetOf<String>()
        val queue = ArrayDeque(listOf(type))
        while (queue.isNotEmpty()) queue.removeFirst().let { if (seen.add(it)) queue += parents[it].orEmpty() }
        return wanted in seen
    }

    private fun find(apk: File): Map<String, ClassDef> = cache.getOrPut(apk) {
        val container = Fixtures.dexContainer(apk, Opcodes.getDefault())
        val found = mutableMapOf<String, ClassDef>()
        for (entry in container.dexEntryNames) for (owner in container.getEntry(entry)!!.dexFile.classes) {
            if (owner.type in NAMES) found[owner.type] = owner
            if (owner.methods.any { it.reads("suffix_scene") }) found[SCENE_READER] = owner
        }
        assertEquals("classes missing", emptySet<String>(), NAMES + SCENE_READER - found.keys)
        found
    }

    private fun Method.reads(text: String) = implementation?.instructions?.any {
        (it.opcode == Opcode.CONST_STRING || it.opcode == Opcode.CONST_STRING_JUMBO) &&
            it.getReference<StringReference>()?.string == text
    } == true

    private companion object {
        const val STRING = "Ljava/lang/String;"
        const val HOST = "Lcom/ss/android/ugc/aweme"
        const val SERVICE = "$HOST/services/watermark/IWaterMarkService;"
        const val BUILDER = "$HOST/services/watermark/WaterMarkBuilder;"
        const val LISTENER = "$HOST/services/watermark/WaterMarkListener;"
        const val SHARE_SERVICE = "$HOST/share/ShareDependService;"
        const val SERVICES = "$HOST/framework/services/PluggableExtentionKt;"
        const val VIDEO = "$HOST/feed/model/Video;"
        const val ACL = "$HOST/feed/model/ACLCommonShare;"
        const val USER = "$HOST/profile/model/User;"
        const val URL_MODEL = "$HOST/base/model/UrlModel;"
        const val SCENE_READER = "suffix_scene"
        val NAMES = setOf(SERVICE, BUILDER, LISTENER, SHARE_SERVICE, SERVICES, VIDEO, ACL, URL_MODEL)
        val SETTERS = listOf(
            "setAddInterMark" to "Z", "setIsRichEndMode" to "Z", "setSaveType" to "I",
            "setForceInputResolution" to "Z", "setInputPath" to STRING, "setOutPath" to STRING, "setListener" to LISTENER,
        )
        val cache = mutableMapOf<File, Map<String, ClassDef>>()
    }
}

package app.morphe.patches.tiktok.privacy

import app.morphe.Fixtures
import app.morphe.patcher.patch.PatchException
import com.android.apksig.internal.apk.AndroidBinXmlParser
import org.junit.Assert.assertEquals
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Test
import org.w3c.dom.Document
import org.w3c.dom.Element
import java.io.File
import java.nio.ByteBuffer
import java.util.zip.ZipFile
import javax.xml.parsers.DocumentBuilderFactory

private const val ANDROID_NAME_ATTR = 0x01010003
private const val CONTACTS = "android.permission.READ_CONTACTS"
private const val FINE_LOCATION = "android.permission.ACCESS_FINE_LOCATION"

/** The permissions a reader lists come out of the manifest, whatever API level asks for them, and nothing else does. */
class RemovePermissionsTest {
    @Test
    fun `each listed permission goes, on every api level, and the rest stay`() {
        val manifest = manifest(
            """
            <uses-permission android:name="android.permission.INTERNET"/>
            <uses-permission android:name="android.permission.READ_CONTACTS"/>
            <uses-permission-sdk-23 android:name="android.permission.READ_CONTACTS"/>
            <uses-permission android:name="android.permission.ACCESS_FINE_LOCATION" android:maxSdkVersion="32"/>
            <uses-permission android:name="android.permission.CAMERA"/>
            <permission android:name="com.zhiliaoapp.musically.READ_CONTACTS"/>
            """,
        )

        val removed = removePermissions(manifest, chosenPermissions(" read_contacts, ACCESS_FINE_LOCATION;RECORD_AUDIO "))

        assertEquals(listOf("android.permission.READ_CONTACTS", "android.permission.ACCESS_FINE_LOCATION"), removed)
        assertEquals(listOf("android.permission.INTERNET", "android.permission.CAMERA"), asked(manifest))
        // A permission TikTok declares for others, under the same short name, isn't a request.
        assertEquals(1, manifest.getElementsByTagName("permission").length)
    }

    @Test
    fun `a full name from another package is taken as written`() {
        assertEquals(listOf("com.google.android.gms.permission.AD_ID", "android.permission.CAMERA"),
            chosenPermissions("com.google.android.gms.permission.AD_ID,CAMERA,camera"))
    }

    @Test
    fun `contacts and precise location come out of the tiktok and lite builds declared`() {
        for (apk in Fixtures.declared() + Fixtures.liteApk()) {
            val manifest = permissionsOf(apk)
            val before = asked(manifest)
            assertTrue("${apk.name} doesn't ask for contacts", CONTACTS in before)
            // Lite never asks for location, so only the full app has both to take out.
            val expected = listOf(CONTACTS, FINE_LOCATION).filter { it in before }

            val removed = removePermissions(manifest, chosenPermissions("READ_CONTACTS, ACCESS_FINE_LOCATION"))

            assertEquals(apk.name, expected, removed)
            assertEquals(apk.name, before.filter { it !in expected }, asked(manifest))
        }
        assertTrue(FINE_LOCATION in asked(permissionsOf(Fixtures.declared().last())))
    }

    @Test
    fun `a permission hushfeed's own patches add is refused`() {
        for (refused in listOf("FOREGROUND_SERVICE_MEDIA_PLAYBACK", "read_contacts, FOREGROUND_SERVICE_MEDIA_PROJECTION",
            "RECEIVE_BOOT_COMPLETED", "android.permission.USE_EXACT_ALARM")) {
            val failure = assertThrows("accepted: $refused", PatchException::class.java) { chosenPermissions(refused) }
            assertTrue(failure.message, failure.message!!.contains("Hushfeed's own patches add"))
        }
    }

    @Test
    fun `an empty list, internet, or a list tiktok never asks for is refused`() {
        for (refused in listOf(null, "", " , ;", "INTERNET", "camera, android.permission.INTERNET")) {
            assertThrows("accepted: $refused", PatchException::class.java) { chosenPermissions(refused) }
        }
        val manifest = manifest("""<uses-permission android:name="android.permission.CAMERA"/>""")
        assertThrows(PatchException::class.java) { removePermissions(manifest, chosenPermissions("READ_CONTCTS")) }
        assertEquals(listOf("android.permission.CAMERA"), asked(manifest))
    }

    private fun asked(manifest: Document): List<String> =
        listOf("uses-permission", "uses-permission-sdk-23", "uses-permission-sdk-m").flatMap { tag ->
            val found = manifest.getElementsByTagName(tag)
            (0 until found.length).map { (found.item(it) as Element).getAttribute("android:name") }
        }

    /** The permission requests in [apk]'s binary manifest, as the patcher's manifest document holds them. */
    private fun permissionsOf(apk: File): Document {
        val bytes = ZipFile(apk).use { zip ->
            zip.getInputStream(zip.getEntry("AndroidManifest.xml")).use { it.readBytes() }
        }
        val parser = AndroidBinXmlParser(ByteBuffer.wrap(bytes))
        val document = manifest("")
        val root = document.documentElement
        while (parser.next() != AndroidBinXmlParser.EVENT_END_DOCUMENT) {
            if (parser.eventType != AndroidBinXmlParser.EVENT_START_ELEMENT || !parser.name.startsWith("uses-permission")) continue
            val element = document.createElement(parser.name)
            for (i in 0 until parser.attributeCount) {
                if (parser.getAttributeNameResourceId(i) == ANDROID_NAME_ATTR) {
                    element.setAttribute("android:name", parser.getAttributeStringValue(i))
                }
            }
            root.appendChild(element)
        }
        return document
    }

    private fun manifest(entries: String): Document {
        val xml = """
            <manifest xmlns:android="http://schemas.android.com/apk/res/android" package="com.zhiliaoapp.musically">
                $entries
                <application android:label="@string/app_name"/>
            </manifest>
        """.trimIndent()
        val factory = DocumentBuilderFactory.newInstance()
        return factory.newDocumentBuilder().parse(xml.byteInputStream())
    }
}

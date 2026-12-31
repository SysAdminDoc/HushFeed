package app.morphe.patches.tiktok.misc.telemetry

import app.morphe.Fixtures
import com.android.apksig.internal.apk.AndroidBinXmlParser
import java.io.File
import java.nio.ByteBuffer
import java.util.zip.ZipFile
import javax.xml.parsers.DocumentBuilderFactory
import org.junit.Assert.assertEquals
import org.junit.Test
import org.w3c.dom.Document
import org.w3c.dom.Element

private const val ANDROID_NAME = 0x01010003
private const val ANDROID_ENABLED = 0x0101000e
private const val ANDROID_VALUE = 0x01010024

/**
 * `Switch off TikTok's report services` on the real manifests. TikTok 48.4.2 already ships
 * Firebase Analytics off, so only the traffic report service changes there. TikTok Lite 47.8.2
 * ships none of the flags and gets all six, and a second run changes nothing.
 */
class ReportServicesPatchTest {
    /** The application's meta-data and every service of [apk]'s manifest, as the patch's DOM has them. */
    private fun manifestOf(apk: File): Document {
        val bytes = ZipFile(apk).use { zip ->
            zip.getInputStream(zip.getEntry("AndroidManifest.xml")).use { it.readBytes() }
        }
        val xml = DocumentBuilderFactory.newInstance().newDocumentBuilder().newDocument()
        val root = xml.createElement("manifest")
        xml.appendChild(root)
        val application = xml.createElement("application")
        root.appendChild(application)
        val parser = AndroidBinXmlParser(ByteBuffer.wrap(bytes))
        while (parser.next() != AndroidBinXmlParser.EVENT_END_DOCUMENT) {
            if (parser.eventType != AndroidBinXmlParser.EVENT_START_ELEMENT) continue
            // depth 1 is the manifest, 2 the application, 3 its children.
            val wanted = parser.depth == 3 && (parser.name == "meta-data" || parser.name == "service")
            if (!wanted) continue
            val element = xml.createElement(parser.name)
            for (i in 0 until parser.attributeCount) {
                val attribute = when (parser.getAttributeNameResourceId(i)) {
                    ANDROID_NAME -> "android:name"
                    ANDROID_ENABLED -> "android:enabled"
                    ANDROID_VALUE -> "android:value"
                    else -> continue
                }
                // getAttributeStringValue reads strings only; some meta-data values are booleans,
                // integers or floats (apksig maps floats to VALUE_TYPE_UNSUPPORTED, which no check here reads).
                val value = when (parser.getAttributeValueType(i)) {
                    AndroidBinXmlParser.VALUE_TYPE_STRING -> parser.getAttributeStringValue(i)
                    AndroidBinXmlParser.VALUE_TYPE_BOOLEAN -> parser.getAttributeBooleanValue(i).toString()
                    AndroidBinXmlParser.VALUE_TYPE_INT, AndroidBinXmlParser.VALUE_TYPE_REFERENCE ->
                        parser.getAttributeIntValue(i).toString()
                    else -> continue
                }
                element.setAttribute(attribute, value)
            }
            application.appendChild(element)
        }
        return xml
    }

    private fun Document.service(name: String): Element = (0 until getElementsByTagName("service").length)
        .map { getElementsByTagName("service").item(it) as Element }
        .single { it.getAttribute("android:name") == name }

    @Test
    fun `TikTok gets its traffic service switched off and Lite gets the analytics flags too`() {
        val apps = Fixtures.declared() + Fixtures.liteApk()
        for (apk in apps) {
            val lite = apk.name.contains("musically.go")
            val xml = manifestOf(apk)
            val expected = listOf(TRAFFIC_REPORT_SERVICE) + if (lite) ANALYTICS_OFF_FLAGS else emptyList()
            assertEquals(apk.name, expected, switchOffReportServices(xml))
            assertEquals(apk.name, "false", xml.service(TRAFFIC_REPORT_SERVICE).getAttribute("android:enabled"))
            assertEquals("${apk.name}: a second run", emptyList<String>(), switchOffReportServices(xml))
        }
    }
}

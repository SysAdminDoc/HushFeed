package app.morphe.patches.tiktok.misc.settings

import app.morphe.Fixtures
import app.morphe.patcher.Patcher
import app.morphe.patcher.PatcherConfig
import app.morphe.util.styleFooterReachesATable
import javax.xml.parsers.DocumentBuilderFactory
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import org.w3c.dom.Document
import org.w3c.dom.Element

/**
 * #377: the update card's Update button opens Morphe Manager, which a TikTok targeting Android 11
 * or later can only start when its manifest names Manager in a queries element.
 */
class ManagerQueryManifestTest {
    @get:Rule val temporary = TemporaryFolder()

    /**
     * #48: editing the manifest parses TikTok's resource table, and ARSCLib's shared style footer
     * kept that table alive to the end of the run after the patcher let go of it. The edit is the
     * first resource work of nearly every run (Settings depends on it), so it lets the table go.
     */
    @Test
    fun `the manifest edit leaves no resource table behind the style footer`() {
        Fixtures.forEachDeclared { apk ->
            var edited = false
            Patcher(PatcherConfig(apk, temporary.newFolder())).use { patcher ->
                patcher += setOf(managerQueryPatch)
                runBlocking {
                    patcher().collect { result ->
                        result.exception?.let { throw it }
                        if (result.patch == managerQueryPatch) edited = true
                    }
                }
            }
            assertTrue("the manifest edit never ran", edited)
            assertFalse("the style footer still reaches a resource table", styleFooterReachesATable())
        }
    }

    private fun manifest(vararg queried: String): Document {
        val xml = DocumentBuilderFactory.newInstance().newDocumentBuilder().newDocument()
        val root = xml.createElement("manifest")
        xml.appendChild(root)
        queried.forEach { name ->
            val queries = xml.createElement("queries")
            val element = xml.createElement("package")
            element.setAttribute("android:name", name)
            queries.appendChild(element)
            root.appendChild(queries)
        }
        root.appendChild(xml.createElement("uses-permission"))
        root.appendChild(xml.createElement("application"))
        return xml
    }

    private fun Document.queried(): List<String> =
        (0 until getElementsByTagName("package").length)
            .map { getElementsByTagName("package").item(it) as Element }
            .filter { (it.parentNode as Element).tagName == "queries" }
            .map { it.getAttribute("android:name") }

    private fun Document.rootTags(): List<String> =
        (0 until documentElement.childNodes.length)
            .mapNotNull { documentElement.childNodes.item(it) as? Element }
            .map { it.tagName }

    @Test
    fun `Manager and both YouTube Musics are named in one queries element before the application`() {
        val xml = manifest("com.zhiliao.musically.livewallpaper")
        declarePackageQueries(xml)
        assertEquals(
            listOf(
                "com.zhiliao.musically.livewallpaper", "app.morphe.manager",
                "com.google.android.apps.youtube.music", "app.morphe.android.apps.youtube.music",
            ),
            xml.queried(),
        )
        assertEquals(listOf("queries", "uses-permission", "queries", "application"), xml.rootTags())
    }

    /** #865: TikTok's own manifest may already name Google's YouTube Music; only the rest are added. */
    @Test
    fun `packages a manifest already names are not added twice`() {
        val xml = manifest("app.morphe.manager", "com.google.android.apps.youtube.music")
        declarePackageQueries(xml)
        declarePackageQueries(xml)
        assertEquals(
            listOf(
                "app.morphe.manager", "com.google.android.apps.youtube.music",
                "app.morphe.android.apps.youtube.music",
            ),
            xml.queried(),
        )
    }

    @Test
    fun `the packages are the ones the update card and Find song open`() {
        assertEquals("app.morphe.manager", MORPHE_MANAGER_PACKAGE)
        assertEquals(
            listOf("com.google.android.apps.youtube.music", "app.morphe.android.apps.youtube.music"),
            YOUTUBE_MUSIC_PACKAGES,
        )
    }
}

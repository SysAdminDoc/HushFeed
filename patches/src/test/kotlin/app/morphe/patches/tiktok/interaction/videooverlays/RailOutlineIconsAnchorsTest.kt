package app.morphe.patches.tiktok.interaction.videooverlays

import app.morphe.Fixtures
import app.morphe.patches.tiktok.misc.theme.FixtureResourceTable
import com.android.tools.smali.dexlib2.AccessFlags
import com.android.tools.smali.dexlib2.Opcodes
import com.android.tools.smali.dexlib2.iface.ClassDef
import com.android.tools.smali.dexlib2.iface.Method
import com.android.tools.smali.dexlib2.iface.instruction.NarrowLiteralInstruction
import java.awt.image.BufferedImage
import java.io.ByteArrayInputStream
import java.io.File
import java.util.zip.ZipFile
import javax.imageio.ImageIO
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/** Outlined Like, Comment, Save and Share on the feed's rail (#760, RailOutlineIcons). */
class RailOutlineIconsAnchorsTest {
    /** Each outline, and a solid icon the same button carries. */
    private val outlines = mapOf(
        "icon_color_like_shadow_alt_3" to "icon_color_like_shadow_alt_1",
        "icon_color_comment_shadow_alt_3" to "icon_color_comment_shadow_alt_1",
        "icon_color_bookmark_shadow_alt_3" to "icon_color_bookmark_shadow_alt_1",
        "icon_color_share_shadow_alt_3" to "icon_color_share_shadow_alt_2",
    )

    @Test
    fun `each declared build has an outline the size of every solid button`() {
        Fixtures.forEachDeclared { apk ->
            val version = Fixtures.versionOf(apk)
            val table = FixtureResourceTable(apk)
            ZipFile(apk).use { zip ->
                fun picture(name: String): BufferedImage {
                    val path = table.rawFiles[name]?.single() ?: error("$version: no raw $name")
                    val bytes = zip.getInputStream(zip.getEntry(path)).use { it.readBytes() }
                    return ImageIO.read(ByteArrayInputStream(bytes)) ?: error("$version: $path isn't a picture")
                }
                for ((outline, solid) in outlines) {
                    val ring = picture(outline)
                    val full = picture(solid)
                    assertEquals("$version: $outline width", full.width, ring.width)
                    assertEquals("$version: $outline height", full.height, ring.height)
                    assertTrue("$version: $outline is empty", ink(ring) > 0)
                    // Hollow: well under the white of the solid picture it's drawn in place of.
                    assertTrue("$version: $outline has ${ink(ring)} of ${ink(full)}", ink(ring) < ink(full) * 0.7)
                }
            }
        }
    }

    /** Comment's and Share's own icons are told from a swapped one by the resource they came from. */
    @Test
    fun `each declared build's icon drawable keeps its resource in a public field`() {
        Fixtures.forEachDeclared { apk ->
            val version = Fixtures.versionOf(apk)
            val table = FixtureResourceTable(apk)
            val classes = classes(apk)
            val icon = classes.single { it.type == TUX_ICON }
            val field = icon.fields.single { it.name == "iconRes" }
            assertEquals("$version: iconRes", "I", field.type)
            assertTrue("$version: iconRes is public", AccessFlags.PUBLIC.isSet(field.accessFlags))
            assertTrue("$version: $TUX_ICON is public", AccessFlags.PUBLIC.isSet(icon.accessFlags))
            val makers = classes.flatMap { it.methods }.filter { it.returnType == TUX_ICON }
            for (name in listOf("icon_color_comment_shadow_alt_1", "icon_color_share_shadow_alt_2")) {
                val id = table.rawIds.getValue(name)
                assertTrue("$version: nothing makes an icon of $name", makers.any { id in literals(it) })
            }
        }
    }

    /** Pixels TikTok painted white, not the shadow around them. */
    private fun ink(image: BufferedImage): Int {
        var count = 0
        for (x in 0 until image.width) for (y in 0 until image.height) {
            val argb = image.getRGB(x, y)
            if (argb ushr 24 > 200 && (argb and 0xff) > 200) count++
        }
        return count
    }

    private fun classes(apk: File): List<ClassDef> {
        val container = Fixtures.dexContainer(apk, Opcodes.getDefault())
        return container.dexEntryNames.flatMap { container.getEntry(it)!!.dexFile.classes }
    }

    private fun literals(method: Method): Set<Int> =
        method.implementation?.instructions?.mapNotNull { (it as? NarrowLiteralInstruction)?.narrowLiteral }.orEmpty().toSet()

    private companion object {
        const val TUX_ICON = "Lcom/bytedance/tux/drawable/TuxIconDrawable;"
    }
}

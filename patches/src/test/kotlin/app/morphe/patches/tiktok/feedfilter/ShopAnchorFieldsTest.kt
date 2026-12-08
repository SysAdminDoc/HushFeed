package app.morphe.patches.tiktok.feedfilter

import app.morphe.Fixtures
import app.morphe.util.getReference
import com.android.tools.smali.dexlib2.AccessFlags
import com.android.tools.smali.dexlib2.Opcode
import com.android.tools.smali.dexlib2.Opcodes
import com.android.tools.smali.dexlib2.iface.ClassDef
import com.android.tools.smali.dexlib2.iface.reference.FieldReference
import com.android.tools.smali.dexlib2.iface.reference.MethodReference
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * #642: Hide TikTok Shop hides a feed video selling a Shop product by the e-commerce anchor
 * TikTok sends with it, which ShopFilter reads by its field name. The product card, with its
 * price, sold count and coupon, is placed in the player or under it from that anchor, and not
 * drawn at all when it's empty. A build that renames the field, or places the card from
 * something else, fails here.
 */
class ShopAnchorFieldsTest {
    private val aweme = "Lcom/ss/android/ugc/aweme/feed/model/Aweme;"

    /** The field ShopFilter.sellsInVideo reads. */
    private val anchorField = "ecomAnchorViewObject"

    @Test
    fun `Aweme holds the Shop anchor in the field ShopFilter reads, and the product card is placed from it`() {
        Fixtures.forEachDeclared { apk ->
            val container = Fixtures.dexContainer(apk, Opcodes.getDefault())
            val classes = HashMap<String, ClassDef>()
            for (entry in container.dexEntryNames) {
                for (classDef in container.getEntry(entry)!!.dexFile.classes) classes.putIfAbsent(classDef.type, classDef)
            }
            val model = classes[aweme]
            assertNotNull("$aweme is not in the APK", model)
            val field = model!!.fields.singleOrNull { it.name == anchorField }
            assertNotNull("Aweme has no $anchorField", field)
            assertEquals("$anchorField is no longer a String", "Ljava/lang/String;", field!!.type)
            assertTrue("$anchorField is static", !AccessFlags.STATIC.isSet(field.accessFlags))

            // The getter hands back that field as it is.
            val getter = model.methods.single { it.name == "getEcomAnchorViewObject" && it.parameterTypes.isEmpty() }
            val body = getter.implementation!!.instructions.filter { it.opcode != Opcode.NOP }
            assertEquals(listOf(Opcode.IGET_OBJECT, Opcode.RETURN_OBJECT), body.map { it.opcode })
            assertEquals(anchorField, body[0].getReference<FieldReference>()!!.name)

            // The card's placement: a static method of the post reads the anchor and picks the
            // player or the bottom of the card, or nothing.
            val placements = classes.values.asSequence().flatMap { it.methods.asSequence() }.filter { method ->
                AccessFlags.STATIC.isSet(method.accessFlags) &&
                    method.parameterTypes.map(CharSequence::toString) == listOf(aweme) &&
                    method.implementation?.instructions?.let { code ->
                        val fields = code.mapNotNull { it.getReference<FieldReference>()?.name }.toSet()
                        code.any { it.getReference<MethodReference>()?.let { call -> call.definingClass == aweme && call.name == "getEcomAnchorViewObject" } == true } &&
                            "CARD_BOTTOM" in fields && "PLAYER_INSIDE" in fields && "NONE" in fields
                    } == true
            }.toList()
            assertEquals("the product card's placement: ${placements.map { "${it.definingClass}->${it.name}" }}", 1, placements.size)
            val code = placements.single().implementation!!.instructions.toList()
            val read = code.indexOfFirst { it.getReference<MethodReference>()?.name == "getEcomAnchorViewObject" }
            val none = code.indexOfLast { it.getReference<FieldReference>()?.name == "NONE" }
            assertTrue("an empty anchor no longer gets no card", read in 0 until none)
            assertTrue("the anchor isn't checked before a card is placed",
                code.subList(read, code.indexOfFirst { it.getReference<FieldReference>()?.name == "CARD_BOTTOM" })
                    .any { it.opcode == Opcode.IF_EQZ })
        }
    }
}

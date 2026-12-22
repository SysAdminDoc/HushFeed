/*
 * Copyright 2026 Hushfeed contributors
 * https://github.com/SysAdminDoc/hushfeed
 */
package app.morphe.patches.tiktok.misc.navigation

import app.morphe.Fixtures
import app.morphe.takes
import app.morphe.util.getReference
import com.android.tools.smali.dexlib2.Opcode
import com.android.tools.smali.dexlib2.Opcodes
import com.android.tools.smali.dexlib2.iface.ClassDef
import com.android.tools.smali.dexlib2.iface.Method
import com.android.tools.smali.dexlib2.iface.reference.FieldReference
import com.android.tools.smali.dexlib2.iface.reference.MethodReference
import com.android.tools.smali.dexlib2.iface.reference.StringReference
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Shop in the bottom bar (#772) puts "mall" in the second spot of the layout and answers the three
 * checks both of TikTok's Shop tabs ask: is Shop in this row, is it in the other one, and does the
 * account have a Shop. Held to every declared build, so an update that moves one of them fails here.
 */
class ShopTabChecksTest {
    @Test
    fun `the Shop tabs of each declared build ask the checks the switch answers`() {
        Fixtures.forEachDeclared { apk ->
            val version = Fixtures.versionOf(apk)
            val classes = load(apk)
            val checks = checks(version, classes)

            assertTrue("$version: the bottom check never asks the layout for Shop", readsMall(classes, checks.bottom))
            assertTrue("$version: the top check never asks the layout for Shop", readsMall(classes, checks.top))
            val account = classes.method(checks.account)
            assertTrue(
                "$version: the account check doesn't read the account's Shop answer",
                account.calls().any { it.name == "isMallTabDisplay" },
            )
            for ((check, answer) in checks.answers()) {
                val code = classes.method(check).implementation!!
                assertTrue("$version $answer: never returns", code.instructions.any { it.opcode == Opcode.RETURN })
                assertTrue("$version $answer: has a try block", code.tryBlocks.isEmpty())
            }
        }
    }

    @Test
    fun `each declared build has a Shop bottom tab in the second spot that asks the service`() {
        Fixtures.forEachDeclared { apk ->
            val version = Fixtures.versionOf(apk)
            val classes = load(apk)
            val bottom = classes[BOTTOM_PROTOCOL]
            assertNotNull("$version: no $BOTTOM_PROTOCOL", bottom)
            val built = bottom!!.methods.single { it.name == "<init>" }.implementation!!.instructions.toList()
            assertTrue(
                "$version: the tag the bottom tab filter knows",
                built.any { it.getReference<StringReference>()?.string == "SHOP_MALL" },
            )
            assertTrue("$version: the spot", built.any { it.getReference<FieldReference>()?.name == "TAB_2" })
            assertEquals(
                "$version: what turns the bottom tab on",
                listOf("shouldShowMallTab"),
                bottom.methods.single { it.name == "enable" }.calls().filter { it.returnType == "Z" }.map { it.name },
            )
        }
    }

    private fun checks(version: String, classes: Map<String, ClassDef>): ShopChecks {
        val service = classes[SERVICE]
        assertNotNull("$version: no $SERVICE", service)
        val bottom = service!!.methods.filter { ShopInBottomBarFingerprint.takes(it, service) }
        val top = service.methods.filter { ShopOnTopFingerprint.takes(it, service) }
        assertEquals("$version: bottom service methods", 1, bottom.size)
        assertEquals("$version: top service methods", 1, top.size)
        val checks = shopChecks(bottom.single(), top.single()) { classes[it] }
        assertNotNull("$version: the two Shop tabs no longer share an account check", checks)
        return checks!!
    }

    /** The method reads TikTok's tab type for Shop, the enum constant whose layout key is "mall". */
    private fun readsMall(classes: Map<String, ClassDef>, check: MethodReference) =
        classes.method(check).implementation!!.instructions.mapNotNull { it.getReference<FieldReference>() }.any { field ->
            field.name == "MALL" && field.type == field.definingClass &&
                classes.getValue(field.definingClass).methods.single { it.name == "<clinit>" }
                    .implementation!!.instructions.any { it.getReference<StringReference>()?.string == "mall" }
        }

    private fun Map<String, ClassDef>.method(reference: MethodReference): Method =
        getValue(reference.definingClass).methods.single {
            it.name == reference.name && it.returnType == reference.returnType && it.parameterTypes.isEmpty()
        }

    private fun Method.calls() = implementation!!.instructions.mapNotNull { it.getReference<MethodReference>() }

    private fun load(apk: java.io.File): Map<String, ClassDef> {
        val container = Fixtures.dexContainer(apk, Opcodes.getDefault())
        val classes = HashMap<String, ClassDef>()
        container.dexEntryNames.forEach { entry ->
            container.getEntry(entry)!!.dexFile.classes.forEach { classes.putIfAbsent(it.type, it) }
        }
        return classes
    }

    private companion object {
        const val SERVICE = "Lcom/ss/android/ugc/aweme/ecommerce/mall/ECommerceMallService;"
        const val BOTTOM_PROTOCOL = "Lcom/ss/android/ugc/aweme/ecommerce/mall/ShopBottomTabProtocol;"
    }
}

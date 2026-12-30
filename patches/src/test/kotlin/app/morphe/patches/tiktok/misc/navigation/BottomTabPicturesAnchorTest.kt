/*
 * Copyright 2026 Hushfeed contributors
 * https://github.com/SysAdminDoc/hushfeed
 */
package app.morphe.patches.tiktok.misc.navigation

import app.morphe.Fixtures
import app.morphe.util.getReference
import com.android.tools.smali.dexlib2.Opcodes
import com.android.tools.smali.dexlib2.iface.ClassDef
import com.android.tools.smali.dexlib2.iface.reference.MethodReference
import org.junit.Assert.assertEquals
import org.junit.Test

/** The editor's original icons, read from the code that loads them on every declared build. */
class BottomTabPicturesAnchorTest {
    @Test
    fun `each declared build gives an original picture for all eight tabs`() {
        Fixtures.forEachDeclared { apk ->
            val version = Fixtures.versionOf(apk)
            val app = HashMap<String, ClassDef>()
            val container = Fixtures.dexContainer(apk, Opcodes.getDefault())
            container.dexEntryNames.forEach { entry ->
                container.getEntry(entry)!!.dexFile.classes.forEach { app.putIfAbsent(it.type, it) }
            }
            val pictures = tabPictures({ app[it] }) { target ->
                val owner = target.substringBefore("->")
                app.values.filter { classDef ->
                    classDef.methods.any { method ->
                        method.implementation?.instructions?.any {
                            it.getReference<MethodReference>()?.definingClass == owner
                        } == true
                    }
                }
            }
            // The upper half of an id is its type. The newer sets are raw files, whose type comes first.
            val raw = pictures.last().toString().split(",").map(String::toInt).minOf { it ushr 16 }
            val originals = pictures.filter { it.first ushr 16 != raw && it.second ushr 16 != raw }
            assertEquals("$version: no picture twice", originals.size * 2,
                originals.flatMap { listOf(it.first, it.second) }.distinct().size)
            assertEquals(
                "$version: look at each picture before changing these, since a lookalike set can stand in for a missing tab",
                ORIGINALS,
                originals.map { it.first to it.second }.toSet(),
            )
        }
    }

    private companion object {
        /** The closed and the open picture of each tab, the last being Create's light and dark ones. */
        val ORIGINALS = setOf(
            0x7f040b53 to 0x7f040b51, // Discover
            0x7f040b6a to 0x7f040b69, // Home
            0x7f040b66 to 0x7f040b65, // Friends
            0x7f040ad0 to 0x7f040acf, // Community
            0x7f0407c4 to 0x7f0407c2, // Shop
            0x7f040fed to 0x7f040fec, // Inbox
            0x7f04115f to 0x7f04115e, // Profile
            0x7f040b6b to 0x7f040b71, // A search button of TikTok's own, which the editor doesn't use
            0x7f040b5e to 0x7f040b59, // Create
        )
    }
}

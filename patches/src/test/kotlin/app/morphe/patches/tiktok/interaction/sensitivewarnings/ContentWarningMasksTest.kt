/*
 * Copyright 2026 Hushfeed contributors
 * https://github.com/SysAdminDoc/hushfeed
 */
package app.morphe.patches.tiktok.interaction.sensitivewarnings

import app.morphe.Fixtures
import app.morphe.util.getReference
import com.android.tools.smali.dexlib2.Opcodes
import com.android.tools.smali.dexlib2.iface.ClassDef
import com.android.tools.smali.dexlib2.iface.instruction.NarrowLiteralInstruction
import com.android.tools.smali.dexlib2.iface.reference.MethodReference
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

private const val MODEL = "Lcom/ss/android/ugc/aweme/feed/model/"

/**
 * SensitiveWarnings reaches a video's warnings by name and by kind, and nothing at run time says
 * when either moved: 48.4.2 put an underscore in front of the list's name and the switch went quiet.
 */
class ContentWarningMasksTest {
    @Test
    fun `each declared build keeps the masks where the switch looks for them`() {
        Fixtures.forEachDeclared { apk ->
            val version = Fixtures.versionOf(apk)
            val container = Fixtures.dexContainer(apk, Opcodes.getDefault())
            val models = mutableMapOf<String, ClassDef>()
            for (entry in container.dexEntryNames) {
                for (classDef in container.getEntry(entry)!!.dexFile.classes) {
                    if (classDef.type == "${MODEL}Aweme;" || classDef.type == "${MODEL}VideoMaskInfo;") {
                        models[classDef.type] = classDef
                    }
                }
            }
            val aweme = models.getValue("${MODEL}Aweme;")
            val fields = aweme.fields.associate { it.name to it.type }
            assertEquals(version, "${MODEL}VideoMaskInfo;", fields["videoMaskInfo"])
            assertEquals(version, "Ljava/util/List;", fields["_videoMaskInfos"])

            val mask = models.getValue("${MODEL}VideoMaskInfo;").fields.associate { it.name to it.type }
            assertEquals(version, "Ljava/lang/Boolean;", mask["showMask"])
            assertEquals(version, "Ljava/lang/Integer;", mask["maskType"])

            // The kind each typed getter asks the list for. 4 is the one that stays by default.
            for ((name, kind) in mapOf(
                "ReportMaskInfo" to 1, "GeneralMaskInfo" to 3, "PhotosensitiveMaskInfo" to 4, "ContentClassificationMaskInfo" to 5,
            )) {
                assertEquals(version, "${MODEL}VideoMaskInfo;", fields["_" + name.replaceFirstChar(Char::lowercase)])
                val body = aweme.methods.single { it.name == "get$name" }.implementation!!.instructions.toList()
                assertTrue("$version: get$name", body.any { it.getReference<MethodReference>()?.name == "getMaskInfo" })
                assertEquals("$version: get$name", listOf(kind), body.mapNotNull { (it as? NarrowLiteralInstruction)?.narrowLiteral })
            }
        }
    }
}

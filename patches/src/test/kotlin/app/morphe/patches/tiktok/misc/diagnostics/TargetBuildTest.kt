package app.morphe.patches.tiktok.misc.diagnostics

import app.morphe.Fixtures
import app.morphe.patcher.patch.PatchException
import app.morphe.patches.shared.compat.AppCompatibilities
import app.morphe.patches.tiktok.feedfilter.LITE_FEED_ITEM_LIST_CLASS
import app.morphe.patches.tiktok.feedfilter.LITE_OPENED_LIST_BUILDERS
import app.morphe.patches.tiktok.misc.extension.sharedExtensionPatch
import com.android.tools.smali.dexlib2.AccessFlags
import com.android.tools.smali.dexlib2.iface.ClassDef
import com.android.tools.smali.dexlib2.immutable.ImmutableClassDef
import com.android.tools.smali.dexlib2.immutable.ImmutableMethod
import com.android.tools.smali.dexlib2.immutable.ImmutableMethodParameter
import org.junit.Assert.*
import org.junit.Test

class TargetBuildTest {
    @Test fun `the supported compile defines every anchor`() = Fixtures.forEachDeclared { apk ->
        val owners = TARGET_BUILD_ANCHORS.map { it.substringBefore("->") }.toSet()
        val container = Fixtures.dexContainer(apk)
        val found = container.dexEntryNames.flatMap { name -> container.getEntry(name)!!.dexFile.classes.filter { it.type in owners } }
            .associateBy { it.type }
        assertEquals(emptyList<String>(), missingTargetAnchors { found[it] })
        checkTargetBuild(Fixtures.versionOf(apk)) { found[it] }
    }

    @Test fun `another compile of the same version is refused with the files to use`() {
        // A different compile of 48.3.3 defines LX/0HPe; with other members, and the others not at all.
        val other = ImmutableClassDef("LX/0HPe;", AccessFlags.PUBLIC.value, "Ljava/lang/Object;", emptyList(), null,
            emptySet(), emptyList(), listOf(ImmutableMethod("LX/0HPe;", "LIZ", listOf(ImmutableMethodParameter("LX/0EGe;", null, null)),
                "V", AccessFlags.PUBLIC.value, emptySet(), emptySet(), null)))
        val lookup: (String) -> ClassDef? = { if (it == "LX/0HPe;") other else null }
        assertEquals(TARGET_BUILD_ANCHORS, missingTargetAnchors(lookup))
        val refusal = assertThrows(PatchException::class.java) { checkTargetBuild("48.3.3", lookup) }
        assertTrue(refusal.message!!, refusal.message!!.startsWith("This TikTok 48.3.3 file is a different build"))
        assertTrue(refusal.message!!, TARGET_BUILD_FILES in refusal.message!!)
    }

    @Test fun `one moved anchor is enough to refuse`() {
        val owners = TARGET_BUILD_ANCHORS.groupBy({ it.substringBefore("->") }, { it.substringAfter("->") })
        val classes = owners.mapValues { (type, members) ->
            ImmutableClassDef(type, AccessFlags.PUBLIC.value, "Ljava/lang/Object;", emptyList(), null, emptySet(), emptyList(),
                members.drop(if (type == "LX/03Vc;") 1 else 0).map { member ->
                    val parameters = Regex("L[^;]+;|\\[*[ZBSCIJFD]").findAll(member.substringAfter('(').substringBefore(')'))
                        .map { ImmutableMethodParameter(it.value, null, null) }.toList()
                    ImmutableMethod(type, member.substringBefore('('), parameters, member.substringAfter(')'),
                        AccessFlags.PUBLIC.value, emptySet(), emptySet(), null)
                })
        }
        assertEquals(listOf("LX/03Vc;->LIZJ()Lcom/ss/android/ugc/aweme/ILoginService;"), missingTargetAnchors { classes[it] })
        assertThrows(PatchException::class.java) { checkTargetBuild(null) { classes[it] } }
    }

    @Test fun `a Lite compile without the methods its patches name is refused as Lite, and TikTok's names don't count`() {
        // Every TikTok anchor present, which a Lite APK never has, and none of Lite's.
        val tiktok = TARGET_BUILD_ANCHORS.groupBy({ it.substringBefore("->") }, { it.substringAfter("->") })
            .mapValues { (type, members) -> owner(type, members) }
        val refusal = assertThrows(PatchException::class.java) {
            checkTargetBuild(AppCompatibilities.TIKTOK_LITE_PACKAGE, "47.8.2") { tiktok[it] }
        }
        assertTrue(refusal.message!!, refusal.message!!.startsWith("This TikTok Lite 47.8.2 file is a different build"))
        assertTrue(refusal.message!!, LITE_TARGET_BUILD_FILES in refusal.message!!)
        assertFalse(refusal.message!!, TARGET_BUILD_FILES in refusal.message!!)
        // The same lookup is TikTok's supported compile.
        checkTargetBuild(AppCompatibilities.TIKTOK_PACKAGE, "48.3.3") { tiktok[it] }
        // Lite's anchors are the Feed filter's opened-list builders, and having them is enough.
        val lite = LITE_OPENED_LIST_BUILDERS.associate { builder ->
            builder.definingClass to owner(builder.definingClass,
                listOf("${builder.name}(${builder.parameter})$LITE_FEED_ITEM_LIST_CLASS"))
        }
        checkTargetBuild(AppCompatibilities.TIKTOK_LITE_PACKAGE, "47.8.2") { lite[it] }
        val dropped = LITE_OPENED_LIST_BUILDERS.last().definingClass
        assertThrows(PatchException::class.java) {
            checkTargetBuild(AppCompatibilities.TIKTOK_LITE_PACKAGE, "47.8.2") { type -> lite[type]?.takeIf { type != dropped } }
        }
    }

    private fun owner(type: String, members: List<String>) = ImmutableClassDef(type, AccessFlags.PUBLIC.value,
        "Ljava/lang/Object;", emptyList(), null, emptySet(), emptyList(), members.map { member ->
            val parameters = Regex("L[^;]+;|\\[*[ZBSCIJFD]").findAll(member.substringAfter('(').substringBefore(')'))
                .map { ImmutableMethodParameter(it.value, null, null) }.toList()
            ImmutableMethod(type, member.substringBefore('('), parameters, member.substringAfter(')'),
                AccessFlags.PUBLIC.value, emptySet(), emptySet(), null)
        })

    @Test fun `every patch that loads the extension checks the compile first`() {
        assertNull(targetBuildPatch.name)
        assertEquals(targetBuildPatch, sharedExtensionPatch.dependencies.first())
    }
}

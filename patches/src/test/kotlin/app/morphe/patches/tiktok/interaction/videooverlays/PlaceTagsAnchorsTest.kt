/*
 * Copyright 2026 Hushfeed contributors
 * https://github.com/SysAdminDoc/hushfeed
 */
package app.morphe.patches.tiktok.interaction.videooverlays

import app.morphe.Fixtures
import app.morphe.patcher.Fingerprint
import app.morphe.patcher.util.proxy.mutableTypes.MutableMethod
import app.morphe.takes
import app.morphe.util.getReference
import com.android.tools.smali.dexlib2.Opcode
import com.android.tools.smali.dexlib2.Opcodes
import com.android.tools.smali.dexlib2.builder.BuilderOffsetInstruction
import com.android.tools.smali.dexlib2.iface.ClassDef
import com.android.tools.smali.dexlib2.iface.Method
import com.android.tools.smali.dexlib2.iface.instruction.OneRegisterInstruction
import com.android.tools.smali.dexlib2.iface.instruction.RegisterRangeInstruction
import com.android.tools.smali.dexlib2.iface.instruction.TwoRegisterInstruction
import com.android.tools.smali.dexlib2.iface.reference.MethodReference
import com.android.tools.smali.dexlib2.iface.reference.StringReference
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

private const val FILTER = "Lapp/morphe/extension/tiktok/feedfilter/LocationBadgeFilter;"
private const val CONTROLS = "Lapp/morphe/extension/tiktok/feed/FeedOverlayControls;"

/**
 * What Hide location labels hooks for the places TikTok 48 sends as standard tags (#773), held to
 * each declared build: the builder of a tag row, the questions about a video's tags, the Nearby
 * feed's own gate and the one a search result's card asks, each found once.
 */
class PlaceTagsAnchorsTest {
    @Test
    fun `each declared build has the row builder, the three questions and both gates`() {
        Fixtures.forEachDeclared { apk ->
            val version = Fixtures.versionOf(apk)
            val found = Found(apk)
            assertEquals("$version: row builders ${found.names(found.rows)}", 1, found.rows.size)
            assertEquals("$version: questions ${found.names(found.questions)}", 3, found.questions.size)
            assertEquals("$version: the questions' reads", listOf(1, 1, 2), found.questions.map { tagReads(it.second).size }.sorted())
            assertEquals("$version: one class asks", 1, found.questions.map { it.first.type }.toSet().size)
            assertEquals("$version: Nearby gates ${found.names(found.gates)}", 1, found.gates.size)
            assertTrue("$version: no local for the guard", found.gates.single().second.implementation!!.registerCount >= 4)
            assertEquals("$version: search card gates ${found.names(found.cards)}", 1, found.cards.size)
            assertTrue("$version: no local for the card's guard", found.cards.single().second.implementation!!.registerCount >= 2)
            // The three kinds of card: a video's own row, the row any card shares and a photo's.
            val askers = found.cardAskers(found.cards.single().second)
            for (kind in listOf("searchvideo/core/protocols/bottomanchors/", "searchphoto/core/bottomanchors/")) {
                assertTrue("$version: no $kind card asks the gate, only $askers", askers.any { kind in it })
            }
            for ((fingerprint, shape) in listOf(
                TagRowModelFingerprint to found.rows,
                TagRowQuestionFingerprint to found.questions,
                NearbyPlaceTagGateFingerprint to found.gates,
                SearchCardPlaceGateFingerprint to found.cards,
            )) {
                assertEquals("$version: ${fingerprint::class.simpleName}", found.names(shape), found.names(found.taken.getValue(fingerprint)))
            }
        }
    }

    /** The two keys the extension takes out are the ones TikTok maps to its place tag. */
    @Test
    fun `each declared build builds a place tag from both check-in keys`() {
        Fixtures.forEachDeclared { apk ->
            val keys = Found(apk).checkInKeys
            assertEquals(Fixtures.versionOf(apk), setOf("high_tag_poi_check_in", "meta_tag_poi_check_in"), keys)
        }
    }

    @Test
    fun `each read is handed over where nothing jumps in and the rest stays as it was`() {
        Fixtures.forEachDeclared { apk ->
            val version = Fixtures.versionOf(apk)
            val found = Found(apk)
            val hooks = found.rows.map { it.second to "drawnTags" } + found.questions.map { it.second to "visibleTags" }
            for ((native, hook) in hooks) {
                val where = "$version: ${native.definingClass}->${native.name}"
                val stock = MutableMethod(native)
                val reads = tagReads(stock)
                val landings = stock.implementation!!.instructions.filterIsInstance<BuilderOffsetInstruction>()
                    .map { it.target.location.index }
                reads.forEach { assertFalse("$where: something jumps in behind the read at $it", it + 1 in landings) }

                val hooked = MutableMethod(native)
                hooked.filterPlaceTags("Hide video overlays", hook)
                val after = hooked.implementation!!.instructions.toList()
                val added = mutableSetOf<Int>()
                tagReads(hooked).forEach { read ->
                    val register = (after[read] as TwoRegisterInstruction).registerA
                    assertEquals("$where: the call", Opcode.INVOKE_STATIC_RANGE, after[read + 1].opcode)
                    val call = after[read + 1].getReference<MethodReference>()!!
                    assertEquals(FILTER, call.definingClass)
                    assertEquals(hook, call.name)
                    assertEquals("Ljava/util/List;", call.returnType)
                    assertEquals(listOf("Ljava/util/List;"), call.parameterTypes.map(CharSequence::toString))
                    val handed = after[read + 1] as RegisterRangeInstruction
                    assertEquals("$where: the list handed over", register to 1, handed.startRegister to handed.registerCount)
                    assertEquals("$where: the answer", Opcode.MOVE_RESULT_OBJECT, after[read + 2].opcode)
                    assertEquals("$where: the answer's place", register, (after[read + 2] as OneRegisterInstruction).registerA)
                    added += listOf(read + 1, read + 2)
                }
                assertEquals("$where: reads hooked", reads.size * 2, added.size)
                assertEquals(
                    "$where: the rest of the body",
                    native.implementation!!.instructions.map { it.opcode }.filter { it != Opcode.NOP },
                    after.filterIndexed { index, _ -> index !in added }.map { it.opcode }.filter { it != Opcode.NOP },
                )
            }
        }
    }

    @Test
    fun `each guard goes in front of its gate and leaves the body as it was`() {
        Fixtures.forEachDeclared { apk ->
            val version = Fixtures.versionOf(apk)
            val found = Found(apk)
            val guards = listOf<Triple<Method, String, MutableMethod.() -> Unit>>(
                Triple(found.gates.single().second, "shouldHideNearbyPlaceTag") { hideNearbyPlaceTag("Hide video overlays") },
                Triple(found.cards.single().second, "shouldHideSearchCardPlace") { hideSearchCardPlace("Hide video overlays") },
            )
            for ((native, question, hide) in guards) {
                val before = native.implementation!!.instructions.map { it.opcode }
                val guarded = MutableMethod(native)
                guarded.hide()
                val after = guarded.implementation!!.instructions.toList()
                assertEquals(
                    "$version: the guard of $question",
                    listOf(Opcode.INVOKE_STATIC, Opcode.MOVE_RESULT, Opcode.IF_EQZ, Opcode.CONST_4, Opcode.RETURN),
                    after.take(5).map { it.opcode },
                )
                val call = after[0].getReference<MethodReference>()!!
                assertEquals(CONTROLS, call.definingClass)
                assertEquals(question, call.name)
                assertEquals("Z", call.returnType)
                assertEquals(before, after.takeLast(before.size).map { it.opcode })
            }
        }
    }

    /** What one build holds of all this, from a single walk that never keeps the build's methods. */
    private class Found(apk: java.io.File) {
        val rows = mutableListOf<Pair<ClassDef, Method>>()
        val questions = mutableListOf<Pair<ClassDef, Method>>()
        val gates = mutableListOf<Pair<ClassDef, Method>>()
        val cards = mutableListOf<Pair<ClassDef, Method>>()

        /** Who calls a static answering yes or no about one video: the called method to the callers. */
        private val asked = mutableMapOf<String, MutableSet<String>>()
        val checkInKeys = mutableSetOf<String>()
        val taken: Map<Fingerprint, MutableList<Pair<ClassDef, Method>>> =
            listOf(
                TagRowModelFingerprint, TagRowQuestionFingerprint,
                NearbyPlaceTagGateFingerprint, SearchCardPlaceGateFingerprint,
            )
                .associateWith { mutableListOf() }

        init {
            val container = Fixtures.dexContainer(apk, Opcodes.getDefault())
            for (entry in container.dexEntryNames) {
                for (classDef in container.getEntry(entry)!!.dexFile.classes) {
                    for (method in classDef.methods) {
                        if (method.implementation == null) continue
                        if (isTagRowModel(method)) rows += classDef to method
                        if (isTagRowQuestion(method)) questions += classDef to method
                        if (isNearbyPlaceTagGate(method)) gates += classDef to method
                        if (isSearchCardPlaceGate(method)) cards += classDef to method
                        taken.forEach { (fingerprint, list) -> if (fingerprint.takes(method, classDef)) list += classDef to method }
                        method.implementation!!.instructions.forEach { instruction ->
                            instruction.getReference<StringReference>()?.string
                                ?.takeIf { it.endsWith("_poi_check_in") }?.let { checkInKeys += it }
                            instruction.getReference<MethodReference>()
                                ?.takeIf { it.returnType == "Z" && it.parameterTypes.map(CharSequence::toString) == listOf(AWEME) }
                                ?.let { asked.getOrPut("${it.definingClass}->${it.name}") { mutableSetOf() } += "${classDef.type}->${method.name}" }
                        }
                    }
                }
            }
        }

        /** Everything that asks [gate], straight or through one static of the same shape. */
        fun cardAskers(gate: Method): Set<String> {
            val direct = asked["${gate.definingClass}->${gate.name}"].orEmpty()
            return direct + direct.flatMap { asked[it].orEmpty() }
        }

        fun names(methods: List<Pair<ClassDef, Method>>) =
            methods.map { (owner, method) -> "${owner.type}->${method.name}${method.parameterTypes}" }.sorted()
    }
}

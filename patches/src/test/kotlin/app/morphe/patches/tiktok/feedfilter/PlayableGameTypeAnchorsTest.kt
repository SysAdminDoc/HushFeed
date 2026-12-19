package app.morphe.patches.tiktok.feedfilter

import app.morphe.Fixtures
import app.morphe.util.getReference
import com.android.tools.smali.dexlib2.AccessFlags
import com.android.tools.smali.dexlib2.Opcode
import com.android.tools.smali.dexlib2.Opcodes
import com.android.tools.smali.dexlib2.iface.Method
import com.android.tools.smali.dexlib2.iface.instruction.FiveRegisterInstruction
import com.android.tools.smali.dexlib2.iface.instruction.NarrowLiteralInstruction
import com.android.tools.smali.dexlib2.iface.instruction.OneRegisterInstruction
import com.android.tools.smali.dexlib2.iface.instruction.TwoRegisterInstruction
import com.android.tools.smali.dexlib2.iface.reference.FieldReference
import com.android.tools.smali.dexlib2.iface.reference.MethodReference
import com.android.tools.smali.dexlib2.iface.reference.StringReference
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * #486: Hide playable games drops a feed post whose aweme type is 260, with no patch of its own.
 * That number is TikTok's: the Playable tag on a For You post shows when a static Aweme check
 * says yes, and that check is getAwemeType() == 260 and nothing else. A build that moves the
 * games to another type, or adds a second condition, fails here.
 */
class PlayableGameTypeAnchorsTest {
    private val trigger = "Lcom/ss/android/ugc/aweme/socialgame/impl/feed/vh/PlayableFeedVideoTagTrigger;"
    private val aweme = "Lcom/ss/android/ugc/aweme/feed/model/Aweme;"
    private val videoItemParams = "Lcom/ss/android/ugc/aweme/feed/model/VideoItemParams;"
    private val branches = setOf(
        Opcode.IF_EQ, Opcode.IF_NE, Opcode.IF_LT, Opcode.IF_GE, Opcode.IF_GT, Opcode.IF_LE,
        Opcode.IF_EQZ, Opcode.IF_NEZ, Opcode.IF_LTZ, Opcode.IF_GEZ, Opcode.IF_GTZ, Opcode.IF_LEZ,
        Opcode.PACKED_SWITCH, Opcode.SPARSE_SWITCH,
    )

    /** The type FeedItemsFilter's PlayableGameFilter compares with (AWEME_TYPE_PLAYABLE). */
    private val playableType = 260

    @Test
    fun `the Playable tag shows for aweme type 260 and nothing else`() {
        Fixtures.forEachDeclared { apk ->
            val container = Fixtures.dexContainer(apk, Opcodes.getDefault())
            val methods = HashMap<String, Method>()
            for (entry in container.dexEntryNames) {
                for (classDef in container.getEntry(entry)!!.dexFile.classes) {
                    for (method in classDef.methods) {
                        methods["${method.definingClass}->${method.name}${method.parameterTypes.joinToString("")}"] = method
                    }
                }
            }
            val shows = methods.values.filter { method ->
                method.definingClass == trigger && method.returnType == "Z" &&
                    method.parameterTypes.map(CharSequence::toString) == listOf(videoItemParams) &&
                    method.implementation != null
            }
            assertTrue("${apk.name}: $trigger has no VideoItemParams check", shows.isNotEmpty())
            // Every one of the trigger's checks asks the same static Aweme check of the post.
            val checks = shows.map { show ->
                val calls = show.implementation!!.instructions.filter { it.opcode == Opcode.INVOKE_STATIC }
                    .mapNotNull { it.getReference<MethodReference>() }
                    .filter { it.returnType == "Z" && it.parameterTypes.map(CharSequence::toString) == listOf(aweme) }
                assertEquals("${apk.name}: ${show.name} asks one Aweme check", 1, calls.size)
                calls.single().let { "${it.definingClass}->${it.name}$aweme" }
            }.toSet()
            assertEquals("${apk.name}: the trigger's checks ask $checks", 1, checks.size)
            val check = methods[checks.single()]
            assertNotNull("${apk.name}: ${checks.single()} is not in the APK", check)
            assertTrue("${apk.name}: the check is static", AccessFlags.STATIC.isSet(check!!.accessFlags))

            // null is no; otherwise getAwemeType() against one literal, and yes only when equal.
            val code = check.implementation!!.instructions.filter { it.opcode != Opcode.NOP }.toList()
            val reads = code.withIndex().filter { (_, it) ->
                it.getReference<MethodReference>()?.let { call ->
                    call.definingClass == aweme && call.name == "getAwemeType"
                } == true
            }
            assertEquals("${apk.name}: the check reads getAwemeType once", 1, reads.size)
            val readAt = reads.single().index
            assertEquals(Opcode.MOVE_RESULT, code[readAt + 1].opcode)
            val type = (code[readAt + 1] as OneRegisterInstruction).registerA
            val literal = code[readAt + 2]
            assertTrue("${apk.name}: a literal follows the read", literal is NarrowLiteralInstruction)
            assertEquals("${apk.name}: the playable type", playableType, (literal as NarrowLiteralInstruction).narrowLiteral)
            val compare = code[readAt + 3]
            assertEquals("${apk.name}: the type is tested for equality", Opcode.IF_NE, compare.opcode)
            val compared = (compare as TwoRegisterInstruction).let { setOf(it.registerA, it.registerB) }
            assertEquals(setOf(type, (literal as OneRegisterInstruction).registerA), compared)
            // No other test of any kind: the only other branch is the null check before the read.
            val tests = code.filter { it.opcode in branches }
            assertEquals("${apk.name}: the null check and the type test", 2, tests.size)
            assertEquals(Opcode.IF_EQZ, tests.first().opcode)
        }
    }

    /**
     * #697: a video that links a TikTok Minis game goes with the same switch. The filter reads the
     * post's anchor list and its single anchor for an AnchorCommonStruct of MINIS_ANCHOR's type,
     * and its mini app card for a game, all by name. Each name, and both numbers, are TikTok's on
     * every declared build.
     */
    @Test
    fun `a Minis game link is where the filter reads it on every declared build`() {
        val model = "Lcom/ss/android/ugc/aweme/feed/model/"
        val microApp = "Lcom/ss/android/ugc/aweme/miniapp_api/model/MicroAppInfo;"
        Fixtures.forEachDeclared { apk ->
            val container = Fixtures.dexContainer(apk, Opcodes.getDefault())
            val classes = container.dexEntryNames.asSequence()
                .flatMap { container.getEntry(it)!!.dexFile.classes.asSequence() }
                .toList()
            val byType = classes.associateBy { it.type }
            fun getter(owner: String, name: String, returns: String) {
                val type = byType[owner] ?: throw AssertionError("${apk.name}: $owner is missing")
                assertTrue("${apk.name}: $owner->$name()$returns", type.methods.any {
                    it.name == name && it.parameterTypes.isEmpty() && it.returnType == returns
                })
            }
            getter(aweme, "getAnchors", "Ljava/util/List;")
            getter(aweme, "getAnchor", "${model}Anchor;")
            getter(aweme, "getMicroAppInfo", microApp)
            getter("${model}Anchor;", "getAnchorInfo", "${model}AnchorCommonStruct;")
            getter("${model}AnchorCommonStruct;", "getType", "I")
            getter(microApp, "getType", "I")

            // A mini app is a game when its type is 2: isGame() is that one comparison.
            val isGame = byType.getValue(microApp).methods.single { it.name == "isGame" && it.parameterTypes.isEmpty() }
            val gameCode = isGame.implementation!!.instructions.filter { it.opcode != Opcode.NOP }.toList()
            assertEquals("${apk.name}: isGame reads the type", "type", gameCode[0].getReference<FieldReference>()?.name)
            assertEquals("${apk.name}: the game type", 2, (gameCode[1] as NarrowLiteralInstruction).narrowLiteral)
            assertEquals("${apk.name}: isGame tests for equality", Opcode.IF_NE, gameCode[2].opcode)

            // MINIS_ANCHOR's type in TikTok's anchor type enum: its constructor's third argument.
            val enums = classes.filter { type -> type.staticFields.any { it.name == "MINIS_ANCHOR" } }
            assertEquals("${apk.name}: anchor type enums", 1, enums.size)
            val init = enums.single().methods.single { it.name == "<clinit>" }
            val code = init.implementation!!.instructions.toList()
            val named = code.indexOfFirst { it.getReference<StringReference>()?.string == "MINIS_ANCHOR" }
            assertTrue("${apk.name}: MINIS_ANCHOR is never named", named >= 0)
            val built = (named until code.size).first {
                code[it].opcode == Opcode.INVOKE_DIRECT && code[it].getReference<MethodReference>()?.name == "<init>"
            }
            val constructor = code[built].getReference<MethodReference>()!!
            assertEquals(
                listOf("Ljava/lang/String;", "I", "I", "Ljava/lang/String;"),
                constructor.parameterTypes.map(CharSequence::toString),
            )
            val call = code[built] as FiveRegisterInstruction
            fun lastWrite(register: Int) = code.subList(0, built).last {
                it is OneRegisterInstruction && it.registerA == register && it.opcode.setsRegister()
            }
            val type = lastWrite(call.registerF)
            assertEquals("${apk.name}: MINIS_ANCHOR's type", minisAnchorType, (type as NarrowLiteralInstruction).narrowLiteral)
            assertEquals("${apk.name}: MINIS_ANCHOR's key", "tt_minis", lastWrite(call.registerG).getReference<StringReference>()?.string)
        }
    }

    /** The anchor type PlayableGameFilter compares with (ANCHOR_TYPE_MINIS). */
    private val minisAnchorType = 96
}

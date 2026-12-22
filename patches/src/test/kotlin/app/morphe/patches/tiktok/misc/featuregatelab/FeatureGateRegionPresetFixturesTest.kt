package app.morphe.patches.tiktok.misc.featuregatelab

import app.morphe.Fixtures
import app.morphe.util.getReference
import com.android.tools.smali.dexlib2.Opcode
import com.android.tools.smali.dexlib2.Opcodes
import com.android.tools.smali.dexlib2.iface.Method
import com.android.tools.smali.dexlib2.iface.instruction.FiveRegisterInstruction
import com.android.tools.smali.dexlib2.iface.instruction.Instruction
import com.android.tools.smali.dexlib2.iface.instruction.NarrowLiteralInstruction
import com.android.tools.smali.dexlib2.iface.instruction.OffsetInstruction
import com.android.tools.smali.dexlib2.iface.instruction.OneRegisterInstruction
import com.android.tools.smali.dexlib2.iface.instruction.RegisterRangeInstruction
import com.android.tools.smali.dexlib2.iface.instruction.TwoRegisterInstruction
import com.android.tools.smali.dexlib2.iface.reference.FieldReference
import com.android.tools.smali.dexlib2.iface.reference.MethodReference
import com.android.tools.smali.dexlib2.iface.reference.StringReference
import com.android.tools.smali.dexlib2.iface.reference.TypeReference
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * The native readers behind the scrolling comments and several-photos presets on TikTok 48.3.3
 * (#98): which key each reads, through which AB read, and which values turn the feature on.
 */
class FeatureGateRegionPresetFixturesTest {
    private val app by lazy {
        val container = Fixtures.dexContainer(Fixtures.apkOf("48.3.3"), Opcodes.getDefault())
        val owners = setOf(
            DANMAKU_READ, DANMAKU_HOLDER, DANMAKU_MASTER, LANDSCAPE_READ, DANMAKU_SERVICE, AWEME,
            PHOTOS_READ, PHOTOS_GATE, PHOTO_COUNT, PUBLISH, KEYBOARD, TAB_READ, AB_READS, AB_CALLBACK,
            TAG_TRIGGER, FEED_TAG_GATE, FEED_TAG_READ, AFTER_BLOCK_HOLDER, AFTER_BLOCK_READ, VISION_GATE, VISION_READ,
        )
        container.dexEntryNames.flatMap { entry ->
            container.getEntry(entry)!!.dexFile.classes.filter { it.type in owners }
        }.associateBy { it.type }.also { assertEquals(owners, it.keys) }
    }

    @Test
    fun `danmaku_exp is the INT read whose groups one and two turn scrolling comments on`() {
        val read = method(DANMAKU_READ, "invoke")
        assertEquals(listOf("danmaku_exp"), read.strings())
        assertEquals(AB_INT_READ, read.calls().single { it.returnType == "I" }.toString())

        val holder = method(DANMAKU_HOLDER, "<clinit>")
        assertTrue("the holder's lazy group and master", holder.created().containsAll(listOf(DANMAKU_READ, DANMAKU_MASTER)))
        assertEquals("the master is read back as a boolean", listOf("$DANMAKU_HOLDER->LIZLLL:LX/02mt;"),
            method(DANMAKU_HOLDER, "LIZIZ").fields())
        assertEquals("the service asks the master", "$DANMAKU_HOLDER->LIZIZ()Z",
            method(DANMAKU_SERVICE, "LJFF").calls().single().toString())

        // The master keeps TikTok's own strategy switch and ends on group 1 or group 2.
        val master = method(DANMAKU_MASTER, "invoke")
        assertTrue("TikTok's strategy switch still decides first", "strategy_control_enable_danmaku" in master.strings())
        val code = master.implementation!!.instructions.toList()
        val groupReads = code.indices.filter { code[it].getReference<MethodReference>()?.toString() == "$DANMAKU_HOLDER->LIZ()I" }
        assertEquals("the group is read twice at the end", 2, groupReads.size)
        val first = groupReads[0] + 2
        val second = groupReads[1] + 3
        assertEquals(Opcode.IF_EQ, code[first].opcode)
        assertEquals(Opcode.IF_EQ, code[second].opcode)
        // The first comparison's 1 is also what the shared landing passes to Boolean.valueOf.
        assertEquals("the first comparison is with 1", 1, literalIn(code, first, (code[first] as TwoRegisterInstruction).registerB))
        assertEquals("the second comparison is with 2", 2, literalIn(code, second, (code[second] as TwoRegisterInstruction).registerB))
        val addresses = code.runningFold(0) { address, instruction -> address + instruction.codeUnits }
        val landing = { at: Int -> addresses[at] + (code[at] as OffsetInstruction).codeOffset }
        assertEquals("both comparisons land in the same place", landing(first), landing(second))
        assertEquals("Ljava/lang/Boolean;->valueOf(Z)Ljava/lang/Boolean;",
            code[addresses.indexOf(landing(first))].getReference<MethodReference>().toString())
    }

    @Test
    fun `landscape videos count only after the master and only for value one`() {
        val read = method(LANDSCAPE_READ, LANDSCAPE_METHOD)
        assertEquals(listOf("landscape_support_danmaku"), read.strings())
        assertEquals(AB_INT_READ, read.calls().single { it.returnType == "I" }.toString())
        for (master in listOf(false, true)) for (value in -1..3) {
            assertEquals("master=$master value=$value", master && value == 1, run(read) { call, _ ->
                when (call.toString()) {
                    "LX/08MR;->LJFF()Z" -> if (master) 1 else 0
                    "Lbv4/m;->LJIIIZ()Lbv4/m;" -> Any()
                    AB_INT_READ -> value
                    "Ljava/lang/Boolean;->valueOf(Z)Ljava/lang/Boolean;" -> null
                    else -> error("Unexpected call: $call")
                }
            })
        }
    }

    @Test
    fun `each video still carries its own server flag for scrolling comments`() {
        assertEquals(listOf("$AWEME->isSupportDanmaku:Z"), method(AWEME, "isSupportDanmaku").fields())
        // 48.1.3's LJIILLIIL, the same body.
        val perVideo = method(DANMAKU_SERVICE, "LJIIZILJ").calls().map { it.toString() }
        assertEquals("the video's flag is read before the master", "$AWEME->isSupportDanmaku()Z", perVideo.first())
        assertTrue("$DANMAKU_HOLDER->LIZIZ()Z" in perVideo)
    }

    @Test
    fun `comment_multi_photo_group turns several photos on for group two only`() {
        val read = method(PHOTOS_READ, "invoke\$$PHOTOS_CASE")
        assertEquals(listOf("comment_multi_photo_group"), read.strings())
        assertEquals(AB_INT_READ, read.calls().single { it.returnType == "I" }.toString())
        // 48.3.3 folds the reader into one of R8's lambda groups: the gate asks the group for its case,
        // and that case's body is the group's invoke$<case>.
        val init = method(PHOTOS_GATE, "<clinit>").implementation!!.instructions.toList()
        val fetch = init.indexOfFirst { it.getReference<MethodReference>()?.toString() == "$PHOTOS_READ->get\$arr\$(I)$PHOTOS_READ" }
        assertTrue("$PHOTOS_GATE asks the group for its reader", fetch > 0)
        assertEquals(PHOTOS_CASE.toLong(), (init[fetch - 1] as NarrowLiteralInstruction).wideLiteral)

        // 48.3.3 also answers no while TikTok's AI image task for comments is in hand: its task's flag
        // is on, or the service says it's busy.
        val gate = method(PHOTOS_GATE, "LIZ")
        for (group in -1..4) for (service in listOf(false, true)) for (task in listOf(null, false, true)) for (busy in listOf(false, true)) {
            val expected = group == 2 && !(service && (task == true || busy))
            val flag = { read: FieldReference, _: Any? ->
                check(read.toString() == "$AI_IMAGE_TASK->LIZ:Z") { "Unexpected field read: $read" }
                task!!.toInt()
            }
            assertEquals("group=$group service=$service task=$task busy=$busy", expected, run(gate, flag) { call, _ ->
                when (call.toString()) {
                    "Ljava/lang/Object;->getClass()Ljava/lang/Class;" -> Any()
                    "$AI_IMAGE_SERVICE_HOLDER->LIZ()$AI_IMAGE_SERVICE" -> if (service) Any() else null
                    "$AI_IMAGE_SERVICE->LJFF()$AI_IMAGE_TASK" -> if (task == null) null else Any()
                    "$AI_IMAGE_SERVICE->LJIIJ()Z" -> busy.toInt()
                    "LX/02mt;->getValue()Ljava/lang/Object;" -> group
                    "Ljava/lang/Number;->intValue()I" -> group
                    else -> error("Unexpected call: $call")
                }
            })
        }
        // 48.3.3 names 47.7.3's iJ iv (48.3.2's hv, 48.2.3's wu, 48.2.1's zu, 48.1.3's Ct, 48.0.4's Fs, 48.0.2's Hs,
        // 47.9.3's Sr), the same signature and the same first read.
        for ((owner, name) in listOf(KEYBOARD to "iv", KEYBOARD to "onViewCreated")) {
            assertTrue("$owner $name reads the gate", reads(owner, name, "$PHOTOS_GATE->LIZ()Z"))
        }
        // Publishing (47.7.3's x53, 48.0.2's qa3, 48.0.4's ra3, 48.1.3's zb3, 48.2.1's cb3, now gc3) asks a helper that takes the
        // photo count, and the helper asks the gate when there's more than one photo.
        assertTrue("$PUBLISH gc3 counts the photos", reads(PUBLISH, "gc3", "$PHOTO_COUNT->LIZ(I)Z"))
        assertTrue("$PHOTO_COUNT reads the gate", reads(PHOTO_COUNT, "LIZ", "$PHOTOS_GATE->LIZ()Z"))
    }

    @Test
    fun `a paused video's search tag needs enable_vision_search and the feed tag at one`() {
        for ((read, key) in listOf(VISION_READ to "enable_vision_search", FEED_TAG_READ to "visual_search_enable_feed_tag",
            AFTER_BLOCK_READ to "show_tag_after_circle_search_block")) {
            val invoke = method(read, "invoke")
            assertEquals(listOf(key), invoke.strings())
            assertEquals(AB_INT_READ, invoke.calls().single { it.returnType == "I" }.toString())
        }
        for ((holder, read) in listOf(VISION_GATE to VISION_READ, FEED_TAG_GATE to FEED_TAG_READ,
            AFTER_BLOCK_HOLDER to AFTER_BLOCK_READ)) {
            assertTrue("$holder keeps $read as its lazy", method(holder, "<clinit>").created().contains(read))
        }

        // The tag is mounted only when TikTok's visual search part is there and both gates pass.
        // 48.1.3's Qs, 48.2.1's nt, 48.2.3's lt, 48.3.2's eu, now bu(VideoItemParams)Z. 48.3.2 then asks for a
        // reason to skip it (visual_search_vtag_ineligible_user_downgrade at 1 answers "no_login"
        // or "age_limit"), and any reason means no tag. The reason it logged last is answered with
        // the one just asked for, so the run skips the log line.
        val trigger = method(TAG_TRIGGER, "bu")
        for (loaded in listOf(false, true)) for (feedTag in listOf(false, true)) for (vision in listOf(false, true))
            for (reason in listOf(null, "no_login")) {
                var asked: String? = null
                val lastReason = { read: FieldReference, _: Any? ->
                    check(read.toString() == "$TAG_TRIGGER->LLJL:Ljava/lang/String;") { "Unexpected field read: $read" }
                    asked
                }
                assertEquals("loaded=$loaded feedTag=$feedTag vision=$vision reason=$reason",
                    loaded && feedTag && vision && reason == null,
                    run(trigger, lastReason) { call, args ->
                        when (call.toString()) {
                            "$VISUAL_SEARCH_LOADED->LIZIZ()Z" -> loaded.toInt()
                            "Ljava/lang/Object;->getClass()Ljava/lang/Class;" -> Any()
                            "$FEED_TAG_GATE->LIZ()Z" -> feedTag.toInt()
                            "$VISION_GATE->LIZ()Z" -> vision.toInt()
                            "$TAG_SKIP_REASON->LIZ()Ljava/lang/String;" -> reason.also { asked = it }
                            // With a gate off the reason is a constant 0, which is null to the comparison.
                            "Lkotlin/jvm/internal/Intrinsics;->LJI(Ljava/lang/Object;Ljava/lang/Object;)Z" ->
                                (args[0].takeUnless { it == 0 } == args[1].takeUnless { it == 0 }).toInt()
                            else -> error("Unexpected call: $call")
                        }
                    })
            }

        val vision = method(VISION_GATE, "LIZ")
        for (value in -1..3) {
            assertEquals("enable_vision_search=$value", value == 1, run(vision) { call, args ->
                when (call.toString()) {
                    "LX/02mt;->getValue()Ljava/lang/Object;" -> value
                    "Ljava/lang/Number;->intValue()I" -> args.single()
                    else -> error("Unexpected call: $call")
                }
            })
        }

        // The feed tag at 1 comes first. A home page that blocks Circle to Search then takes
        // show_tag_after_circle_search_block at 1. Anything else falls to the server's Crowd: none
        // at all lets it through, and so does enableVTag (or enableFallbackVTag) from 100 to 199.
        val gate = method(FEED_TAG_GATE, "LIZ")
        for (feedTag in 0..2) for (blocked in listOf(false, true)) for (after in 0..2) for (crowd in listOf(null, 0, 150)) {
            val expected = feedTag == 1 && ((blocked && after == 1) || crowd == null || crowd == 150)
            val field = { read: FieldReference, _: Any? ->
                when (read.toString()) {
                    "$CROWD->enableVTag:Ljava/lang/Integer;", "$CROWD->enableFallbackVTag:Ljava/lang/Integer;" -> Boxed(crowd!!)
                    else -> error("Unexpected field read: $read")
                }
            }
            assertEquals("feedTag=$feedTag blocked=$blocked after=$after crowd=$crowd", expected, run(gate, field) { call, args ->
                when (call.toString()) {
                    "LX/02mt;->getValue()Ljava/lang/Object;" -> when (args.single()) {
                        "$FEED_TAG_GATE->LIZ:LX/02mt;" -> feedTag
                        "$AFTER_BLOCK_HOLDER->LIZ:LX/02mt;" -> after
                        else -> error("Unexpected lazy: ${args.single()}")
                    }
                    "Ljava/lang/Number;->intValue()I" -> args.single()
                    "Ljava/lang/Integer;->intValue()I" -> (args.single() as Boxed).value
                    "$SERVICES->get()$SERVICES" -> Any()
                    "$SERVICES->getService(Ljava/lang/Class;)Ljava/lang/Object;" -> Any()
                    "Lcom/ss/android/ugc/aweme/spi/IHomePageService;->LIZIZ()Z" -> blocked.toInt()
                    "Ljava/lang/Object;->getClass()Ljava/lang/Class;" -> Any()
                    "LX/08vo;->LIZ()$CROWD" -> if (crowd == null) null else Any()
                    else -> error("Unexpected call: $call")
                }
            })
        }
    }

    @Test
    fun `the home tab rows are a TabConfig read through the typed object getter the Lab hooks`() {
        val read = method(TAB_READ, "invoke")
        assertEquals(listOf("tab_fcp_config_v2"), read.strings())
        assertTrue("read as a TabConfig", read.implementation!!.instructions.any {
            it.opcode == Opcode.CONST_CLASS && it.getReference<TypeReference>()?.type == TAB_CONFIG
        })
        assertEquals("$AB_READS->LJIJJLI(ZLjava/lang/String;ILjava/lang/Class;Ljava/lang/Object;I)Ljava/lang/Object;",
            read.calls().single { it.returnType == "Ljava/lang/Object;" }.toString())
        // That read's callback goes on to the App AB class's (String, boolean, boolean, Class, int)
        // getter, the shape FeatureGateLabPatch hooks for OBJECT rules. 48.2.3 dropped the int the
        // twin's object read took before the Class (48.2.1's LJJIFFI), along with its timing.
        assertTrue("the callback reads through LJIJ", app.getValue(AB_CALLBACK).methods.any { callback ->
            callback.implementation?.let { callback.calls() }.orEmpty()
                .any { it.toString() == "$AB_READS->LJIJ(ZLjava/lang/String;Ljava/lang/Class;I)Ljava/lang/Object;" }
        })
        val typed = method(AB_READS, "LJIJ").calls().filter { it.returnType == "Ljava/lang/Object;" }
            .distinctBy { it.toString() }.single()
        assertEquals(listOf("Ljava/lang/String;", "Z", "Z", "Ljava/lang/Class;", "I"),
            typed.parameterTypes.map { it.toString() })
    }

    private fun method(owner: String, name: String): Method = app.getValue(owner).methods.single { it.name == name }

    private fun reads(owner: String, name: String, call: String) = app.getValue(owner).methods
        .filter { it.name == name }.any { candidate -> candidate.calls().any { it.toString() == call } }

    private fun Method.calls() = implementation!!.instructions.mapNotNull { it.getReference<MethodReference>() }

    private fun Method.strings() = implementation!!.instructions.mapNotNull { it.getReference<StringReference>()?.string }

    private fun Method.fields() = implementation!!.instructions.mapNotNull { it.getReference<FieldReference>()?.toString() }

    private fun Method.created() = implementation!!.instructions.filter { it.opcode == Opcode.NEW_INSTANCE }
        .mapNotNull { it.getReference<TypeReference>()?.type }

    /** The literal last written to [register] before [index], in code order. */
    private fun literalIn(code: List<Instruction>, index: Int, register: Int): Int {
        for (i in index - 1 downTo 0) {
            val writer = code[i]
            if (writer is OneRegisterInstruction && writer.registerA == register && writer.opcode.setsRegister()) {
                return (writer as? NarrowLiteralInstruction)?.narrowLiteral ?: error("v$register comes from ${writer.opcode}")
            }
        }
        error("v$register is never written")
    }

    private fun Boolean.toInt() = if (this) 1 else 0

    /** A boxed Integer a native gate null-checks before unboxing it. */
    private data class Boxed(val value: Int)

    /**
     * Runs a small native gate to its return, with each call answered by [answer] (booleans as
     * 0 and 1) and each object or boolean field read by [field]. Boolean.valueOf passes its argument
     * through, and a static object read leaves the field's name in its register.
     */
    private fun run(
        method: Method,
        field: (FieldReference, Any?) -> Any? = { read, _ -> error("Unexpected field read: $read") },
        answer: (MethodReference, List<Any?>) -> Any?,
    ): Boolean {
        val implementation = method.implementation!!
        val code = implementation.instructions.toList()
        val addresses = code.runningFold(0) { address, instruction -> address + instruction.codeUnits }.dropLast(1)
        val registers = arrayOfNulls<Any>(implementation.registerCount)
        var result: Any? = null
        var index = 0
        repeat(200) {
            val instruction = code[index]
            var branch = false
            when (instruction.opcode) {
                Opcode.CONST_4, Opcode.CONST_16, Opcode.CONST -> registers[(instruction as OneRegisterInstruction).registerA] =
                    (instruction as NarrowLiteralInstruction).narrowLiteral
                Opcode.CONST_STRING, Opcode.CONST_STRING_JUMBO ->
                    registers[(instruction as OneRegisterInstruction).registerA] = instruction.getReference<StringReference>()!!.string
                Opcode.SGET_OBJECT -> registers[(instruction as OneRegisterInstruction).registerA] =
                    instruction.getReference<FieldReference>()!!.toString()
                Opcode.CONST_CLASS -> registers[(instruction as OneRegisterInstruction).registerA] = Any()
                Opcode.IGET_OBJECT -> {
                    instruction as TwoRegisterInstruction
                    registers[instruction.registerA] = field(instruction.getReference<FieldReference>()!!, registers[instruction.registerB])
                }
                Opcode.IGET_BOOLEAN -> {
                    instruction as TwoRegisterInstruction
                    registers[instruction.registerA] = field(instruction.getReference<FieldReference>()!!, registers[instruction.registerB])
                }
                Opcode.CHECK_CAST -> Unit
                Opcode.MOVE_OBJECT -> {
                    instruction as TwoRegisterInstruction
                    registers[instruction.registerA] = registers[instruction.registerB]
                }
                Opcode.INVOKE_STATIC, Opcode.INVOKE_VIRTUAL, Opcode.INVOKE_INTERFACE,
                Opcode.INVOKE_STATIC_RANGE, Opcode.INVOKE_VIRTUAL_RANGE, Opcode.INVOKE_INTERFACE_RANGE -> {
                    val call = instruction.getReference<MethodReference>()!!
                    val args = when (instruction) {
                        is RegisterRangeInstruction -> (0 until instruction.registerCount).map { registers[instruction.startRegister + it] }
                        is FiveRegisterInstruction -> listOf(instruction.registerC, instruction.registerD, instruction.registerE,
                            instruction.registerF, instruction.registerG).take(instruction.registerCount).map { registers[it] }
                        else -> error("Unexpected invoke shape")
                    }
                    result = if (call.toString() == "Ljava/lang/Boolean;->valueOf(Z)Ljava/lang/Boolean;") args.single()
                    else answer(call, args)
                }
                Opcode.MOVE_RESULT, Opcode.MOVE_RESULT_OBJECT -> registers[(instruction as OneRegisterInstruction).registerA] = result
                Opcode.IF_EQ, Opcode.IF_NE -> {
                    instruction as TwoRegisterInstruction
                    val equal = registers[instruction.registerA] == registers[instruction.registerB]
                    branch = if (instruction.opcode == Opcode.IF_EQ) equal else !equal
                }
                Opcode.IF_GT, Opcode.IF_GE -> {
                    instruction as TwoRegisterInstruction
                    val a = registers[instruction.registerA] as Int
                    val b = registers[instruction.registerB] as Int
                    branch = if (instruction.opcode == Opcode.IF_GT) a > b else a >= b
                }
                Opcode.IF_EQZ, Opcode.IF_NEZ -> {
                    val value = registers[(instruction as OneRegisterInstruction).registerA]
                    val zero = value == null || value == 0
                    branch = if (instruction.opcode == Opcode.IF_EQZ) zero else !zero
                }
                Opcode.GOTO, Opcode.GOTO_16 -> branch = true
                Opcode.RETURN, Opcode.RETURN_OBJECT -> return (registers[(instruction as OneRegisterInstruction).registerA] as Int) != 0
                else -> error("Unexpected native gate instruction: ${instruction.opcode}")
            }
            index = if (branch) addresses.indexOf(addresses[index] + (instruction as OffsetInstruction).codeOffset)
                .also { check(it >= 0) { "Native gate branch does not target an instruction" } } else index + 1
        }
        error("Native gate did not return")
    }

    private companion object {
        const val AB_INT_READ = "Lbv4/m;->LJIIJJI(IILjava/lang/String;Z)I"
        const val DANMAKU_READ = "LX/0EP2;"
        const val DANMAKU_HOLDER = "LX/0EP1;"
        const val DANMAKU_MASTER = "LX/0EP7;"
        // Both native reads are cases of R8 lambda groups on 48.3.3.
        const val LANDSCAPE_READ = "Lkotlin/jvm/internal/AFwS193S0000000_40_I1;"
        const val LANDSCAPE_METHOD = "invoke\$329"
        const val DANMAKU_SERVICE = "Lcom/ss/android/ugc/aweme/service/DanmakuServiceImpl;"
        const val AWEME = "Lcom/ss/android/ugc/aweme/feed/model/Aweme;"
        const val PHOTOS_READ = "Lkotlin/jvm/internal/AFwS175S0000000_26_I1;"
        const val PHOTOS_CASE = 63
        const val PHOTOS_GATE = "LX/0vdl;"
        const val PHOTO_COUNT = "LX/0vdB;"
        const val AI_IMAGE_SERVICE = "Lcom/ss/android/ugc/aweme/comment/services/ICommentAiImageTaskService;"
        const val AI_IMAGE_SERVICE_HOLDER = "LX/0Tqt;"
        const val AI_IMAGE_TASK = "LX/0ve2;"
        const val PUBLISH = "Lcom/ss/android/ugc/aweme/commentv2/commentlist/viewmodel/CommentPublishViewModel;"
        const val KEYBOARD = "Lcom/ss/android/ugc/aweme/comment/keyboard/keyboardv2/refactor/PortraitInputKeyboard;"
        const val TAB_READ = "LX/03pr;"
        const val TAB_CONFIG = "Lcom/ss/android/ugc/aweme/experiment/TabConfig;"
        const val AB_READS = "Lbv4/m;"
        const val AB_CALLBACK = "LX/03H8;"
        const val TAG_TRIGGER = "Lcom/ss/android/ugc/aweme/search/entry/visualsearch/ui/SearchVisualTagComponentTrigger;"
        const val VISUAL_SEARCH_LOADED = "LX/092S;"
        const val TAG_SKIP_REASON = "LX/0BbO;"
        const val FEED_TAG_GATE = "LX/08qV;"
        const val FEED_TAG_READ = "LX/08qY;"
        const val AFTER_BLOCK_HOLDER = "LX/0CJd;"
        const val AFTER_BLOCK_READ = "LX/0CJs;"
        const val VISION_GATE = "LX/08jM;"
        const val VISION_READ = "LX/08jg;"
        const val CROWD = "Lcom/ss/android/ugc/aweme/config/Crowd;"
        const val SERVICES = "Lcom/ss/android/ugc/aweme/framework/services/ServiceManager;"
    }
}

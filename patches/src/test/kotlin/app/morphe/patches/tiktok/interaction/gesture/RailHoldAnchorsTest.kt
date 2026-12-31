package app.morphe.patches.tiktok.interaction.gesture

import app.morphe.BridgeTypeFlow
import app.morphe.Fixtures
import app.morphe.patcher.patch.PatchException
import app.morphe.patcher.util.proxy.mutableTypes.MutableMethod
import app.morphe.takes
import app.morphe.util.getReference
import com.android.tools.smali.dexlib2.AccessFlags
import com.android.tools.smali.dexlib2.Opcode
import com.android.tools.smali.dexlib2.Opcodes
import com.android.tools.smali.dexlib2.iface.ClassDef
import com.android.tools.smali.dexlib2.iface.Method
import com.android.tools.smali.dexlib2.iface.instruction.FiveRegisterInstruction
import com.android.tools.smali.dexlib2.iface.instruction.Instruction
import com.android.tools.smali.dexlib2.iface.instruction.NarrowLiteralInstruction
import com.android.tools.smali.dexlib2.iface.instruction.OffsetInstruction
import com.android.tools.smali.dexlib2.iface.instruction.OneRegisterInstruction
import com.android.tools.smali.dexlib2.iface.instruction.ReferenceInstruction
import com.android.tools.smali.dexlib2.iface.instruction.RegisterRangeInstruction
import com.android.tools.smali.dexlib2.iface.instruction.SwitchPayload
import com.android.tools.smali.dexlib2.iface.reference.FieldReference
import com.android.tools.smali.dexlib2.iface.reference.MethodReference
import com.android.tools.smali.dexlib2.iface.reference.StringReference
import java.io.File
import org.junit.Assert.assertEquals
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Where a long press on Comment or Share plays at the hold speed, held to every fixture.
 *
 * <p>TikTok's hold gesture sits on the feed cell and, before it starts, asks each side button
 * whether the press is on it, a press on one being no hold. The patch answers the Comment, Share
 * and Favorites asks, returns early from the methods that open Comment's emoji row and Favorites'
 * collection offer, and wraps the long presses Share sets for its own menu.
 */
class RailHoldAnchorsTest {
    @Test
    fun `the hold check asks Comment, Share and Favorites on every fixture, each answer moved into a register`() {
        for (apk in Fixtures.apks()) {
            val build = Build(apk)
            val edge = build.byType.getValue("Lcom/ss/android/ugc/aweme/feed/longvideo/edgespeedup/EdgeSpeedupAssem;")
            val checks = edge.methods.filter { method ->
                method.returnType == "Z" && method.parameterTypes.map(CharSequence::toString) == listOf("F", "F") &&
                    method.accessFlags == (AccessFlags.PUBLIC.value or AccessFlags.FINAL.value)
            }
            assertEquals("${apk.name}: the hold check is ${checks.map { it.name }}", 1, checks.size)
            val check = checks.single()
            assertTrue("${apk.name}: the hold check no longer asks Comment", check.railHitTests(COMMENT_ABILITY).isNotEmpty())
            assertTrue("${apk.name}: the hold check no longer asks Share", check.railHitTests(SHARE_ABILITY).isNotEmpty())
            assertTrue("${apk.name}: the hold check no longer asks Favorites", check.railHitTests(FAVORITES_ABILITY).isNotEmpty())
        }
    }

    /**
     * #661: one switch stands in front of the hold check's Share, Comment and Like asks, and a
     * yes from it skips all three, so a hold on one of those buttons is sped up. It is the App
     * AB boolean feed_speed_up_increase_priority, which the patch reads as off.
     */
    @Test
    fun `one switch skips the hold check's Share, Comment and Like asks, and it reads the hold-first test, on every fixture`() {
        for (apk in Fixtures.apks()) {
            val build = Build(apk)
            val edge = build.byType.getValue("Lcom/ss/android/ugc/aweme/feed/longvideo/edgespeedup/EdgeSpeedupAssem;")
            val check = edge.methods.single { method ->
                method.returnType == "Z" && method.parameterTypes.map(CharSequence::toString) == listOf("F", "F") &&
                    method.accessFlags == (AccessFlags.PUBLIC.value or AccessFlags.FINAL.value)
            }
            val code = check.implementation!!.instructions.toList()
            val like = "Lcom/ss/android/ugc/feed/platform/cell/ability/VideoDiggAssemAbility;"
            // The switch in front of an ask: the last call taking nothing and answering yes or no
            // before it whose answer, when yes, jumps to where the ask's own "not on it" goes.
            fun switchBefore(ability: String): String {
                val moveAt = check.railHitTests(ability).single()
                val past = code.targetOf((moveAt + 1 until code.size).first { code[it] is OffsetInstruction })
                val gates = (2 until moveAt).filter { index ->
                    code[index].opcode == Opcode.IF_NEZ && code.targetOf(index) == past &&
                        code[index - 1].opcode == Opcode.MOVE_RESULT && code[index - 2].opcode == Opcode.INVOKE_STATIC &&
                        code[index - 2].getReference<MethodReference>()!!.let { it.returnType == "Z" && it.parameterTypes.isEmpty() }
                }
                assertEquals("${apk.name}: switches that skip the $ability ask", 1, gates.size)
                return code[gates.single() - 2].getReference<MethodReference>()!!.definingClass
            }
            val holder = switchBefore(SHARE_ABILITY)
            assertEquals("${apk.name}: Comment's ask is skipped by another switch", holder, switchBefore(COMMENT_ABILITY))
            assertEquals("${apk.name}: Like's ask is skipped by another switch", holder, switchBefore(like))
            // The holder keeps its answer in a lazy, whose function is made in its class init.
            val reader = build.byType.getValue(holder).methods.single { it.name == "<clinit>" }
                .implementation!!.instructions.first { it.opcode == Opcode.NEW_INSTANCE }
                .let { (it as ReferenceInstruction).reference.toString() }
            val keys = build.byType.getValue(reader).methods.flatMap { method ->
                method.implementation?.instructions?.mapNotNull { it.getReference<StringReference>()?.string } ?: emptyList()
            }
            assertEquals("${apk.name}: what the switch in front of the asks reads", listOf("feed_speed_up_increase_priority"), keys)
        }
    }

    @Test
    fun `Comment's emoji row opens in one method a long click reaches, on every fixture`() {
        for (apk in Fixtures.apks()) {
            val build = Build(apk)
            val taken = build.methods.filter { (classDef, method) -> CommentMenuFingerprint.takes(method, classDef) }.toList()
            assertEquals("${apk.name}: ${taken.map { it.second.name }}", 1, taken.size)
            val menu = taken.single().second
            // 46.2.3 calls it from a static onLongClick$0 bridge on the listener, 47.0.3 from onLongClick.
            val longClicks = build.methods.filter { (classDef, method) ->
                method.name.startsWith("onLongClick") && "Landroid/view/View\$OnLongClickListener;" in classDef.interfaces &&
                    method.implementation?.instructions?.any { instruction ->
                        instruction.getReference<MethodReference>()?.let {
                            it.definingClass == VIDEO_COMMENT_ASSEM && it.name == menu.name && it.parameterTypes.isEmpty()
                        } == true
                    } == true
            }.toList()
            assertTrue("${apk.name}: no long-click listener opens the row through ${menu.name}", longClicks.isNotEmpty())
        }
    }

    @Test
    fun `Favorites' collection offer is one lambda ending in Unit, run after its press is marked long, on every fixture`() {
        for (apk in Fixtures.apks()) {
            val build = Build(apk)
            val taken = build.methods.filter { (classDef, method) -> FavoritesMenuFingerprint.takes(method, classDef) }.toList()
            assertEquals("${apk.name}: ${taken.map { "${it.first.type}->${it.second.name}" }}", 1, taken.size)
            val instructions = taken.single().second.implementation!!.instructions.toList()
            val unit = instructions.indices.filter { index ->
                instructions[index].opcode == Opcode.SGET_OBJECT &&
                    instructions[index].getReference<FieldReference>()?.type == "Lkotlin/Unit;" &&
                    instructions.getOrNull(index + 1)?.opcode == Opcode.RETURN_OBJECT
            }
            assertTrue("${apk.name}: the offer no longer returns Unit", unit.isNotEmpty())

            // TikTok's touch listener on Favorites saves the video when a press ends that its timer
            // didn't mark long. The timer marks it before it runs the offer, so skipping the offer
            // still leaves letting go unsaved. The timer names itself in a trace label.
            val timers = build.methods.filter { (classDef, method) ->
                method.name == "run" && "Ljava/lang/Runnable;" in classDef.interfaces &&
                    method.implementation?.instructions?.any {
                        (it.getReference<StringReference>()?.string ?: "").startsWith("QuickFavoriteManager")
                    } == true
            }.toList()
            assertEquals("${apk.name}: the Favorites timer is ${timers.map { it.first.type }}", 1, timers.size)
            val timer = timers.single().second.implementation!!.instructions.toList()
            val marks = timer.indexOfFirst { it.opcode == Opcode.IPUT_BOOLEAN }
            val runs = timer.indexOfFirst {
                it.opcode == Opcode.INVOKE_INTERFACE && it.getReference<MethodReference>()?.let { call ->
                    call.definingClass == "Lkotlin/jvm/functions/Function0;" && call.name == "invoke"
                } == true
            }
            assertTrue("${apk.name}: the timer no longer marks the press before the offer", marks in 0 until runs)
        }
    }

    @Test
    fun `Favorites' touch listener asks one icon check before its long press, on every fixture`() {
        for (apk in Fixtures.apks()) {
            val build = Build(apk)
            val timers = build.methods.filter { (classDef, method) -> FavoritesTouchTimerFingerprint.takes(method, classDef) }.toList()
            assertEquals("${apk.name}: ${timers.map { "${it.first.type}->${it.second.name}" }}", 1, timers.size)
            val listener = build.byType.getValue(favoritesTouchListenerType(timers.single().first) { build.byType[it] })
            val onTouch = listener.methods.single { it.name == "onTouch" }
            // The check gates the post that starts the long press, so its answer is branched on
            // and nothing else reads it (#499).
            assertEquals("${apk.name}: ${listener.type} asks the icon check", 1, onTouch.favoritesPressChecks().size)
            // The same listener runs the collection offer, through the timer.
            val menu = build.methods.filter { (classDef, method) -> FavoritesMenuFingerprint.takes(method, classDef) }.single().first.type
            val timerTakes = timers.single().first.methods.single { it.name == "<init>" }.parameterTypes.map(CharSequence::toString)
            assertTrue("${apk.name}: the timer runs $timerTakes, not the offer $menu", menu in timerTakes)
            val instructions = onTouch.implementation!!.instructions.toList()
            val answer = onTouch.favoritesPressChecks().single()
            assertTrue("${apk.name}: the check's answer isn't branched on next",
                instructions[answer + 1].opcode in listOf(Opcode.IF_EQZ, Opcode.IF_NEZ))
        }
    }

    @Test
    fun `Favorites' bind clears each button and gives it only a click when signed out, on every fixture`() {
        for (apk in Fixtures.apks()) {
            val assem = Build(apk).byType.getValue(VIDEO_FAVORITE_ASSEM)
            val bind = MutableMethod(assem.methods.single { FavoritesBindFingerprint.takes(it, assem) })
            bind.giveFavoritesItsOwnHold()
            val code = bind.implementation!!.instructions.toList()
            fun hooks(name: String) = code.indices.filter { index ->
                code[index].getReference<MethodReference>()?.let {
                    it.definingClass == RAIL_HOLD_EXTENSION && it.name == name
                } == true
            }
            val plain = hooks("favoritesClickOnly")
            val reset = hooks("favoritesBound")
            val touches = code.indices.filter { code[it].setsTouch() }
            val routes = if (Fixtures.versionOf(apk) == "48.4.2") 2 else 1
            assertEquals(routes, plain.size)
            assertEquals(routes * 2, touches.size)
            assertEquals(if (routes == 2) 3 else 1, reset.size)
            for ((index, click) in plain.withIndex()) {
                val clear = touches[index * 2]
                val install = touches[index * 2 + 1]
                val button = (code[clear] as FiveRegisterInstruction).registerC
                assertEquals(button, (code[install] as FiveRegisterInstruction).registerC)
                assertEquals(button, (code[click + 1] as FiveRegisterInstruction).registerD)
                assertEquals(button, (code[click] as RegisterRangeInstruction).startRegister)
                assertTrue(clear in 0 until click && clear + 1 in reset)
                assertEquals(button, (code[clear + 1] as RegisterRangeInstruction).startRegister)
                // The cached path swaps from plain to native without clearing the listener first.
                if (routes == 2 && index == 0) {
                    assertTrue(install + 1 in reset)
                    assertEquals(button, (code[install + 1] as RegisterRangeInstruction).startRegister)
                }
            }
            val logins = code.indices.filter {
                code[it].getReference<MethodReference>()?.let { call -> call.name == "isLogin" && call.returnType == "Z" } == true
            }
            assertEquals(routes, logins.size)
            for (login in logins) {
                assertEquals(Opcode.MOVE_RESULT, code[login + 1].opcode)
                assertEquals(Opcode.IF_EQZ, code[login + 2].opcode)
                val out = code.targetOf(login + 2)
                if (login == logins.last()) {
                    assertTrue("signed out doesn't reach the plain click", code.runsOnto(out, plain.last()))
                } else {
                    assertTrue("the cached listener has no plain path", plain.first() in code.reachedFrom(out, -1))
                }
            }
        }
    }

    /**
     * #499: Favorites' answer to TikTok's hold check was no without looking where the press landed
     * when signed out, and measured only the icon and its count for some accounts, so a hold the
     * save took was sped up too. Its sign-in answer and its area check go through the extension,
     * and TikTok's own code runs on unchanged.
     */
    @Test
    fun `Favorites' hit test hands its sign-in answer and its area check to the extension, on every fixture`() {
        for (apk in Fixtures.apks()) {
            val build = Build(apk)
            val hitTest = favoritesHitTest { build.byType[it] }
            assertEquals(VIDEO_FAVORITE_ASSEM, hitTest.definingClass)
            val stockCode = hitTest.implementation!!.instructions.toList()
            val signInAt = hitTest.favoritesSignedInAnswer()
            val areaAt = hitTest.favoritesIconOnlyAnswer()
            assertTrue("${apk.name}: the sign-in answer no longer comes before the area check", signInAt < areaAt)
            // Signed out, the stock code turns the press down at its first branch.
            val signedIn = (stockCode[signInAt] as OneRegisterInstruction).registerA
            val signedOut = stockCode.drop(signInAt + 1).first { it is OffsetInstruction }
            assertTrue("${apk.name}: the sign-in answer isn't branched on next",
                signedOut.opcode in listOf(Opcode.IF_EQZ, Opcode.IF_NEZ))
            assertEquals(signedIn, (signedOut as OneRegisterInstruction).registerA)
            // Yes measures the icon and its count, found by id; no measures the whole button.
            val iconOnly = (stockCode[areaAt] as OneRegisterInstruction).registerA
            val areaBranch = (areaAt + 1 until stockCode.size).first { stockCode[it] is OffsetInstruction }
            assertEquals("${apk.name}: the area check isn't branched on next", Opcode.IF_EQZ, stockCode[areaBranch].opcode)
            assertEquals(iconOnly, (stockCode[areaBranch] as OneRegisterInstruction).registerA)
            val wholeButton = stockCode.targetOf(areaBranch)
            assertTrue("${apk.name}: yes no longer finds the icon",
                stockCode.subList(areaBranch + 1, wholeButton).any { it.getReference<MethodReference>()?.name == "findViewById" })
            assertTrue("${apk.name}: no no longer measures the button's view",
                stockCode.drop(wholeButton).take(8).any { instruction ->
                    instruction.opcode == Opcode.INVOKE_STATIC && instruction.getReference<MethodReference>()?.let {
                        it.returnType == "Landroid/graphics/Rect;" && it.parameterTypes.map(CharSequence::toString) == listOf("Landroid/view/View;")
                    } == true
                })

            fun kind(opcode: Opcode) = if (opcode == Opcode.GOTO_16 || opcode == Opcode.GOTO_32) Opcode.GOTO else opcode
            val mutable = MutableMethod(hitTest)
            val stock = mutable.implementation!!.instructions.map { kind(it.opcode) }.filter { it != Opcode.NOP }
            mutable.letFavoritesHitTestSignedOut()
            mutable.letFavoritesHitTestTakeTheButton()
            val code = mutable.implementation!!.instructions.toList()
            fun assertHook(at: Int, register: Int, call: String) {
                val hook = code[at]
                assertEquals(Opcode.INVOKE_STATIC_RANGE, hook.opcode)
                assertEquals(register, (hook as RegisterRangeInstruction).startRegister)
                assertEquals(1, hook.registerCount)
                assertEquals("$RAIL_HOLD_EXTENSION->$call", (hook as ReferenceInstruction).reference.toString())
                assertEquals(Opcode.MOVE_RESULT, code[at + 1].opcode)
                assertEquals(register, (code[at + 1] as OneRegisterInstruction).registerA)
            }
            assertHook(signInAt + 1, signedIn, "favoritesChecksPress(I)Z")
            // The sign-in hook's two instructions come first.
            assertHook(areaAt + 3, iconOnly, "favoritesIconOnly(I)Z")
            val hooks = setOf(signInAt + 1, signInAt + 2, areaAt + 3, areaAt + 4)
            assertEquals("${apk.name}: TikTok's hit test changed", stock,
                code.filterIndexed { index, _ -> index !in hooks }.map { kind(it.opcode) }.filter { it != Opcode.NOP })
        }
    }

    @Test
    fun `a Favorites assem without its one hit test stops the patch`() {
        assertThrows(PatchException::class.java) { favoritesHitTest { null } }
    }

    /**
     * #675: Like's answer to the hold check first asks whether a hold on Like does anything on the
     * account (the held-Like repost's gates), and a no returns "not on me" without looking where
     * the press is, so the hold played a press on the heart at the hold speed. Like's long press
     * asks the same question. The hit test's answer goes through the extension, and the long press
     * keeps asking TikTok.
     */
    @Test
    fun `Like's hit test hands its hold question to the extension, and its long press asks the same one, on every fixture`() {
        for (apk in Fixtures.apks()) {
            val build = Build(apk)
            val hitTest = likeHitTest { build.byType[it] }
            assertEquals(DIGG_CLASS, hitTest.definingClass)
            val stockCode = hitTest.implementation!!.instructions.toList()
            val answerAt = hitTest.likeHoldGateAnswer()
            assertEquals(1, answerAt)
            val gate = stockCode[0].getReference<MethodReference>()!!
            // A no turns the press down at once: the branch on the answer skips a return of false.
            val answer = (stockCode[answerAt] as OneRegisterInstruction).registerA
            val branchAt = (answerAt + 1 until stockCode.size).first { stockCode[it] is OffsetInstruction }
            assertEquals("${apk.name}: the hold question isn't branched on next", Opcode.IF_NEZ, stockCode[branchAt].opcode)
            assertEquals(answer, (stockCode[branchAt] as OneRegisterInstruction).registerA)
            val no = stockCode[branchAt + 1]
            assertEquals("${apk.name}: a no doesn't return at once", Opcode.RETURN, no.opcode)
            val noRegister = (no as OneRegisterInstruction).registerA
            val zero = stockCode.subList(answerAt + 1, branchAt).single {
                it.opcode == Opcode.CONST_4 && (it as OneRegisterInstruction).registerA == noRegister
            }
            assertEquals("${apk.name}: a no isn't false", 0L,
                (zero as NarrowLiteralInstruction).wideLiteral)
            // A yes goes on to measure the heart.
            val yes = stockCode.targetOf(branchAt)
            assertTrue("${apk.name}: a yes no longer measures where the press is",
                stockCode.drop(yes).any { it.getReference<MethodReference>()?.let { m -> m.definingClass == "Landroid/graphics/Rect;" && m.name == "contains" } == true })
            // Like's long press asks the same question, and the patch leaves that one alone.
            val press = build.methods.single { (classDef, method) -> LikeLongPressFingerprint.takes(method, classDef) }.second
            assertTrue("${apk.name}: Like's long press no longer asks ${gate.name}",
                press.implementation!!.instructions.any { it.getReference<MethodReference>()?.toString() == gate.toString() })

            fun kind(opcode: Opcode) = if (opcode == Opcode.GOTO_16 || opcode == Opcode.GOTO_32) Opcode.GOTO else opcode
            val mutable = MutableMethod(hitTest)
            val stock = mutable.implementation!!.instructions.map { kind(it.opcode) }.filter { it != Opcode.NOP }
            mutable.letLikeHitTestLook()
            val code = mutable.implementation!!.instructions.toList()
            val hook = code[answerAt + 1]
            assertEquals(Opcode.INVOKE_STATIC_RANGE, hook.opcode)
            assertEquals(answer, (hook as RegisterRangeInstruction).startRegister)
            assertEquals(1, hook.registerCount)
            assertEquals("$RAIL_HOLD_EXTENSION->likeChecksPress(I)Z", (hook as ReferenceInstruction).reference.toString())
            assertEquals(Opcode.MOVE_RESULT, code[answerAt + 2].opcode)
            assertEquals(answer, (code[answerAt + 2] as OneRegisterInstruction).registerA)
            assertEquals("${apk.name}: TikTok's hit test changed", stock,
                code.filterIndexed { index, _ -> index != answerAt + 1 && index != answerAt + 2 }
                    .map { kind(it.opcode) }.filter { it != Opcode.NOP })
        }
    }

    /**
     * #675: the test a held Like asks is the one TikTok reads tt_upvote_long_press_experiment's
     * enableLongPress for, and with the hook in, its answer goes through the extension first.
     */
    @Test
    fun `Like's hold question reads the held repost test, and the switch can answer it`() {
        for (apk in Fixtures.apks()) {
            val build = Build(apk)
            val gate = likeHoldGate(likeHitTest { build.byType[it] }) { build.byType[it] }
            val code = gate.implementation!!.instructions.toList()
            val answerAt = gate.heldRepostTestAnswer()
            // The kept Boolean's holder is the class that reads the test's own config object.
            val kept = code.take(answerAt).last { it.opcode == Opcode.SGET_OBJECT }.getReference<FieldReference>()!!
            val config = "Lcom/ss/android/ugc/aweme/upvote/experiment/UpvoteLongPressConfig;"
            assertTrue("${apk.name}: ${kept.definingClass} no longer keeps the held Like test",
                build.byType.getValue(kept.definingClass).methods.any { it.returnType == config })
            assertTrue("${apk.name}: enableLongPress is gone",
                build.byType.getValue(config).fields.any { it.name == "enableLongPress" && it.type == "Z" })

            val patched = MutableMethod(gate).apply { offerHeldRepost() }
            assertEquals(emptyList<BridgeTypeFlow.Problem>(), BridgeTypeFlow.check(patched))
            val after = patched.implementation!!.instructions.toList()
            assertEquals("$RAIL_HOLD_EXTENSION->offersHeldRepost(Z)Z",
                after[answerAt + 1].getReference<MethodReference>().toString())
            assertEquals("a no still leaves at once", Opcode.IF_NEZ, after[answerAt + 3].opcode)
            assertEquals(code.size + 2, after.size)
        }
    }

    @Test
    fun `a Like assem without its one hit test stops the patch`() {
        assertThrows(PatchException::class.java) { likeHitTest { null } }
    }

    private fun List<Instruction>.address(index: Int) = take(index).sumOf { it.codeUnits }

    private fun List<Instruction>.targetOf(index: Int): Int {
        val address = address(index) + (this[index] as OffsetInstruction).codeOffset
        return indices.first { address(it) == address }
    }

    /** Whether straight-line code and plain gotos from [from] get to [to] before anything else branches or returns. */
    private fun List<Instruction>.runsOnto(from: Int, to: Int): Boolean {
        var at = from
        repeat(size) {
            if (at == to) return true
            val instruction = this[at]
            at = when {
                instruction.opcode in listOf(Opcode.GOTO, Opcode.GOTO_16, Opcode.GOTO_32) -> targetOf(at)
                instruction is OffsetInstruction || !instruction.opcode.canContinue() -> return false
                else -> at + 1
            }
        }
        return false
    }

    @Test
    fun `the hold's touch listener is one method on every fixture, dropping its post in each way a press ends`() {
        for (apk in Fixtures.apks()) {
            val build = Build(apk)
            val taken = build.methods.filter { (classDef, method) -> HoldTouchFingerprint.takes(method, classDef) }.toList()
            assertEquals("${apk.name}: ${taken.map { "${it.first.type}->${it.second.name}" }}", 1, taken.size)
            val instructions = taken.single().second.implementation!!.instructions.toList()
            val drops = instructions.filter { it.dropsCallbacks() }
            assertTrue("${apk.name}: the listener drops its post in ${drops.size} places", drops.size >= 3)
            drops.forEach { drop ->
                assertEquals("${apk.name}: a drop takes the handler and the post", 2, (drop as FiveRegisterInstruction).registerCount)
            }
            assertTrue("${apk.name}: the listener no longer runs the hold check", instructions.any { it.asksHoldCheck() })
            assertEquals("${apk.name}: the listener posts its hold once (#780)", 1, instructions.count { it.postsLater() })

            // The check's yes goes on to the post, with the extension's look at the drawn buttons between (#675).
            fun kind(opcode: Opcode) = if (opcode == Opcode.GOTO_16 || opcode == Opcode.GOTO_32) Opcode.GOTO else opcode
            val mutable = MutableMethod(taken.single().second)
            val stock = mutable.implementation!!.instructions.map { kind(it.opcode) }.filter { it != Opcode.NOP }
            mutable.checkHoldAgainstDrawnButtons()
            val code = mutable.implementation!!.instructions.toList()
            val hookAt = code.indexOfFirst { it.asksHoldCheck() } + 2
            val hook = code[hookAt] as FiveRegisterInstruction
            assertEquals("$RAIL_HOLD_EXTENSION->holdStarts(ILandroid/view/View;Landroid/view/MotionEvent;)Z",
                (hook as ReferenceInstruction).reference.toString())
            val answer = (code[hookAt - 1] as OneRegisterInstruction).registerA
            val registers = mutable.implementation!!.registerCount
            assertEquals("${apk.name}: the answer, the cell and the press", listOf(3, answer, registers - 2, registers - 1),
                listOf(hook.registerCount, hook.registerC, hook.registerD, hook.registerE))
            assertEquals(Opcode.MOVE_RESULT, code[hookAt + 1].opcode)
            assertEquals(answer, (code[hookAt + 1] as OneRegisterInstruction).registerA)
            assertEquals("${apk.name}: a no doesn't skip the post", Opcode.IF_EQZ, code[hookAt + 2].opcode)
            assertEquals(answer, (code[hookAt + 2] as OneRegisterInstruction).registerA)
            assertTrue("${apk.name}: a yes doesn't go on to the post", code.drop(hookAt + 3).any { it.postsLater() })
            assertEquals("${apk.name}: TikTok's hold listener changed", stock,
                code.filterIndexed { index, _ -> index != hookAt && index != hookAt + 1 }
                    .map { kind(it.opcode) }.filter { it != Opcode.NOP })
        }
    }

    @Test
    fun `the second menu timer's listener is one method on every fixture and takes the extension's answer`() {
        for (apk in Fixtures.apks()) {
            val build = Build(apk)
            val taken = build.methods.filter { (classDef, method) -> MenuTimerTouchFingerprint.takes(method, classDef) }.toList()
            assertEquals("${apk.name}: ${taken.map { "${it.first.type}->${it.second.name}" }}", 1, taken.size)
            val mutable = MutableMethod(taken.single().second)
            mutable.keepMenuTimerOffHeldPress()
            val code = mutable.implementation!!.instructions.toList()
            val hookAt = code.indexOfFirst { it.asksHoldCheck() } + 2
            assertEquals("$RAIL_HOLD_EXTENSION->heldForMenu(Z)Z", (code[hookAt] as ReferenceInstruction).reference.toString())
            val answer = (code[hookAt - 1] as OneRegisterInstruction).registerA
            assertEquals(answer, (code[hookAt + 1] as OneRegisterInstruction).registerA)
            assertEquals("${apk.name}: the answer isn't what's branched on", Opcode.IF_NE, code[hookAt + 2].opcode)
        }
    }

    /** Every page that opens a held video's menu shows the one class the service's builder gives back (#782). */
    @Test
    fun `the hold menu is one dialog class with a show of its own on every fixture`() {
        for (apk in Fixtures.apks()) {
            val build = Build(apk)
            val taken = build.methods.filter { (classDef, method) -> HoldMenuServiceFingerprint.takes(method, classDef) }.toList()
            assertEquals("${apk.name}: ${taken.map { "${it.first.type}->${it.second.name}" }}", 1, taken.size)
            val menu = build.byType.getValue(taken.single().second.holdMenuType())
            val show = menu.holdMenuShow()
            assertTrue("${apk.name}: the hook needs a free register", show.implementation!!.registerCount > 1)
            val dialogs = generateSequence(menu.superclass) { build.byType[it]?.superclass }.toList()
            assertTrue("${apk.name}: ${menu.type} is no dialog: $dialogs", "Landroid/app/Dialog;" in dialogs)
        }
    }

    @Test
    fun `Share's view setup sets its long presses, each on a view with a listener, on every fixture`() {
        for (apk in Fixtures.apks()) {
            val build = Build(apk)
            val taken = build.methods.filter { (classDef, method) -> ShareViewCreatedFingerprint.takes(method, classDef) }.toList()
            assertEquals("${apk.name}: ${taken.map { "${it.first.type}->${it.second.name}" }}", 1, taken.size)
            val sites = taken.single().second.implementation!!.instructions.filter { it.setsLongClick() }
            assertTrue("${apk.name}: Share sets no long press", sites.isNotEmpty())
            sites.forEach { site ->
                val call = site as FiveRegisterInstruction
                assertEquals("${apk.name}: Share's long press takes the view and the listener", 2, call.registerCount)
            }
        }
    }

    /**
     * #499: a hold on Like, beside the save button, ran TikTok's long press like. It's one method,
     * with a local for the take's answer, and a timer marks the press long before calling it, so a
     * press it answers as handled never ends as a tap.
     */
    @Test
    fun `Like's long press is one method a timer calls after marking the press long, on every fixture`() {
        for (apk in Fixtures.apks()) {
            val build = Build(apk)
            val taken = build.methods.filter { (classDef, method) -> LikeLongPressFingerprint.takes(method, classDef) }.toList()
            assertEquals("${apk.name}: ${taken.map { it.second.name }}", 1, taken.size)
            val press = taken.single().second
            val implementation = press.implementation!!
            assertTrue("${apk.name}: ${press.name} has no local for the answer",
                implementation.registerCount > press.parameterTypes.size + 1)
            val timers = build.methods.filter { (classDef, method) ->
                method.name == "run" && "Ljava/lang/Runnable;" in classDef.interfaces &&
                    method.implementation?.instructions?.toList()?.let { instructions ->
                        val call = instructions.indexOfFirst { instruction ->
                            instruction.getReference<MethodReference>()?.let {
                                it.definingClass == DIGG_CLASS && it.name == press.name &&
                                    it.parameterTypes.map(CharSequence::toString) == listOf("Landroid/view/View;")
                            } == true
                        }
                        call > 0 && instructions.take(call).any {
                            it.opcode == Opcode.IPUT_BOOLEAN && it.getReference<FieldReference>()?.definingClass == DIGG_CLASS
                        }
                    } == true
            }.toList()
            assertTrue("${apk.name}: no timer marks the press long before ${press.name}", timers.isNotEmpty())
        }
    }

    /**
     * #642: holding Like opens TikTok's like panel, which carries Repost, and a take at the top of
     * the press shut it while holds saved. The take sits on the plain like TikTok falls back to
     * where the panel is off, so on every fixture the panel is reached from the press's first
     * instruction without running the take, and the plain like's log line only through it.
     */
    @Test
    fun `the Like take guards only the plain like, never the way to the like panel, on every fixture`() {
        for (apk in Fixtures.apks()) {
            val build = Build(apk)
            val press = build.methods.single { (classDef, method) -> LikeLongPressFingerprint.takes(method, classDef) }.second
            val mutable = MutableMethod(press)
            mutable.takeLikeHoldWhenSaving()
            val code = mutable.implementation!!.instructions.toList()
            val takes = code.indices.filter { index ->
                code[index].getReference<MethodReference>()?.let {
                    it.definingClass == RAIL_HOLD_EXTENSION && it.name == "likeHoldTaken"
                } == true
            }
            assertEquals("${apk.name}: the take is asked ${takes.size} times", 1, takes.size)
            fun loads(text: String) = code.indices.filter { code[it].getReference<StringReference>()?.string == text }
            val panel = loads("long_press_like_panel")
            val plain = loads(LIKE_LONG_PRESS_ROLLBACK)
            assertEquals("${apk.name}: the like panel's source", 1, panel.size)
            assertEquals("${apk.name}: the plain like's log line", 1, plain.size)
            val everywhere = code.reachedFrom(0, skipping = -1)
            val withoutTheTake = code.reachedFrom(0, skipping = takes.single())
            assertTrue("${apk.name}: the plain like is never reached", plain.single() in everywhere)
            assertTrue("${apk.name}: the like panel can't open without the take", panel.single() in withoutTheTake)
            assertTrue("${apk.name}: the plain like runs past the take", plain.single() !in withoutTheTake)
        }
    }

    /** The instructions control flow reaches from [start] without running [skipping], handlers aside. */
    private fun List<Instruction>.reachedFrom(start: Int, skipping: Int): Set<Int> {
        val addresses = runningFold(0) { address, instruction -> address + instruction.codeUnits }
        val indexAt = addresses.withIndex().associate { it.value to it.index }
        val ends = setOf(
            Opcode.RETURN, Opcode.RETURN_VOID, Opcode.RETURN_OBJECT, Opcode.RETURN_WIDE, Opcode.THROW,
            Opcode.GOTO, Opcode.GOTO_16, Opcode.GOTO_32,
        )
        val reached = HashSet<Int>()
        val queue = ArrayDeque(listOf(start))
        while (queue.isNotEmpty()) {
            val index = queue.removeFirst()
            if (index == skipping || index !in indices || !reached.add(index)) continue
            val instruction = this[index]
            if (instruction is OffsetInstruction) {
                val target = indexAt.getValue(addresses[index] + instruction.codeOffset)
                if (instruction.opcode == Opcode.PACKED_SWITCH || instruction.opcode == Opcode.SPARSE_SWITCH) {
                    (this[target] as SwitchPayload).switchElements.forEach { queue.add(indexAt.getValue(addresses[index] + it.offset)) }
                } else {
                    queue.add(target)
                }
            }
            if (instruction.opcode !in ends) queue.add(index + 1)
        }
        return reached
    }

    @Test
    fun `the patch answers the three asks and skips each button's menu`() {
        val root = File("src/main/kotlin").takeIf { it.isDirectory } ?: File("patches/src/main/kotlin")
        val source = File(root, "app/morphe/patches/tiktok/interaction/gesture/LongPressPatch.kt").readText()
        assertTrue("the hold check's asks are not answered", source.contains("EdgeSpeedupEligibilityFingerprint.method.answerRailHitTests()"))
        assertTrue("Comment's emoji row is not skipped", source.contains("CommentMenuFingerprint.method.skipCommentMenuWhenHeld()"))
        assertTrue("Favorites' offer is not skipped", source.contains("FavoritesMenuFingerprint.method.skipFavoritesMenuWhenHeld()"))
        assertTrue("Favorites' icon check is not answered", source.contains(".letFavoritesPressAnywhere()"))
        assertTrue("Favorites' plain click gets no hold", source.contains("FavoritesBindFingerprint.method.giveFavoritesItsOwnHold()"))
        assertTrue("a dropped hold doesn't forget its passes", source.contains("HoldTouchFingerprint.method.routeHoldDrops()"))
        assertTrue("TikTok's hold-first test still reads as it came",
            source.contains("hookAppAbBooleanBoundary(RAIL_HOLD_EXTENSION, \"buttonsBeforeHold\")"))
        assertTrue("Share's long presses are not wrapped", source.contains("ShareViewCreatedFingerprint.method.routeLongClicks(\"setShareLongClick\")"))
        assertTrue("Like's hit test still turns a press down unlooked on accounts without the held repost",
            source.contains(".letLikeHitTestLook()"))
        assertTrue("a hold still starts on a button drawn away from where TikTok looks for it",
            source.contains("HoldTouchFingerprint.method.checkHoldAgainstDrawnButtons()"))
    }

    /** One fixture's classes by type; methods are walked on each ask, never held (the dex has millions). */
    private class Build(apk: File) {
        val byType = HashMap<String, ClassDef>()

        init {
            val container = Fixtures.dexContainer(apk, Opcodes.getDefault())
            for (entry in container.dexEntryNames) {
                for (classDef in container.getEntry(entry)!!.dexFile.classes) byType.putIfAbsent(classDef.type, classDef)
            }
        }

        val methods: Sequence<Pair<ClassDef, Method>>
            get() = byType.values.asSequence().flatMap { classDef -> classDef.methods.asSequence().map { classDef to it } }
    }
}

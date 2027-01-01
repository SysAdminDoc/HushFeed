/*
 * Copyright 2026 Hushfeed contributors
 * https://github.com/SysAdminDoc/hushfeed
 */
package app.morphe.patches.tiktok.interaction.videooverlays

import app.morphe.BridgeTypeFlow
import app.morphe.Fixtures
import app.morphe.takes
import app.morphe.patcher.util.proxy.mutableTypes.MutableClass
import app.morphe.patcher.util.proxy.mutableTypes.MutableMethod
import app.morphe.util.getReference
import app.morphe.util.addInstructions
import app.morphe.patches.tiktok.misc.commenttools.CaptionRowViewBindFingerprint
import app.morphe.patches.tiktok.misc.navigation.branchTargets
import com.android.tools.smali.dexlib2.AccessFlags
import com.android.tools.smali.dexlib2.immutable.ImmutableMethod
import com.android.tools.smali.dexlib2.immutable.ImmutableMethodImplementation
import com.android.tools.smali.dexlib2.Opcode
import com.android.tools.smali.dexlib2.Opcodes
import com.android.tools.smali.dexlib2.iface.ClassDef
import com.android.tools.smali.dexlib2.iface.Method
import com.android.tools.smali.dexlib2.iface.instruction.FiveRegisterInstruction
import com.android.tools.smali.dexlib2.iface.instruction.Instruction
import com.android.tools.smali.dexlib2.iface.instruction.OneRegisterInstruction
import com.android.tools.smali.dexlib2.iface.instruction.RegisterRangeInstruction
import com.android.tools.smali.dexlib2.iface.reference.MethodReference
import com.android.tools.smali.dexlib2.iface.reference.StringReference
import java.io.File
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

private const val DEFAULT_COMMENT_PAGE =
    "Lcom/ss/android/ugc/aweme/commentv2/commentpage/commonvideo/DefaultCommentPageContainerFragment;"

/**
 * What Glass sheets and menus hooks (#549), held to each declared build: every TUX sheet's
 * onStart where it has read its dialog, the comment sheet's base onViewCreated, and both profile
 * menu pages' onViewCreated, onNodeShow and onNodeHide, each call put in front of TikTok's code
 * and the rest of each body as it was.
 */
class GlassSheetsAnchorsTest {
    @Test
    fun onlyTheCommentHeightListenerChangesTheHeightReportedToThePlayer() {
        Fixtures.forEachDeclared { apk ->
            val dex = Fixtures.dexContainer(apk, Opcodes.getDefault())
            val reports = mutableListOf<Method>()
            val installed = mutableSetOf<String>()
            for (entry in dex.dexEntryNames) {
                for (owner in dex.getEntry(entry)!!.dexFile.classes) {
                    for (method in owner.methods) {
                        if (method.parameterTypes.size == 2 && method.parameterTypes.first().toString() == "F" &&
                            CommentSheetShrinkFingerprint.takes(method, owner)
                        ) reports += method
                        if (owner.type != "Lcom/ss/android/ugc/aweme/feed/panel/BaseListFragmentPanel;") continue
                        val body = method.implementation?.instructions ?: continue
                        if (body.any { it.getReference<StringReference>()?.string ==
                                "[setShowHeightChangeListenerForCommentDialog], scope not valid" }) {
                            body.mapNotNull { it.getReference<MethodReference>() }
                                .filter { it.name == "<init>" }.mapTo(installed) { it.definingClass }
                        }
                    }
                }
            }
            val report = reports.single()
            assertTrue(report.definingClass in installed)
            val hooked = MutableMethod(report)
            hooked.hookCommentSheetShrink()
            val code = hooked.implementation!!.instructions
            val shown = report.implementation!!.registerCount - 2
            val call = code[0] as RegisterRangeInstruction
            val target = code[0].getReference<MethodReference>()!!
            assertEquals(GLASS_SHEETS_EXTENSION, target.definingClass)
            assertEquals("commentShown", target.name)
            assertEquals("F", target.returnType)
            assertEquals(listOf("F"), target.parameterTypes.map { it.toString() })
            assertEquals(shown, call.startRegister)
            assertEquals(1, call.registerCount)
            assertEquals(Opcode.MOVE_RESULT, code[1].opcode)
            assertEquals(shown, (code[1] as OneRegisterInstruction).registerA)
            assertEquals(report.implementation!!.instructions.map { it.opcode }, code.drop(2).map { it.opcode })
        }
    }

    /**
     * The view behind "more" in the comments' caption (#792): the one the row's constructor turns
     * left to right, which its bind then shows or hides. The hook goes right after that call with
     * the same view, and the rest of the constructor stays as it was.
     */
    @Test
    fun theCaptionRowsConstructorHandsOverTheViewThatHoldsMore() {
        Fixtures.forEachDeclared { apk ->
            val dex = Fixtures.dexContainer(apk, Opcodes.getDefault())
            val rows = dex.dexEntryNames.flatMap { dex.getEntry(it)!!.dexFile.classes }.filter { owner ->
                owner.superclass == "Landroid/widget/LinearLayout;" &&
                    owner.methods.any { CaptionRowViewBindFingerprint.takes(it, owner) }
            }
            val native = rows.single().methods.single(::isCaptionRowConstructor)
            val before = native.implementation!!.instructions.toList()
            val at = captionToggleIndex(native)
            assertTrue("the constructor sets \"more\" up another way", at > 0)
            assertFalse(at + 1 in native.branchTargets())
            val view = (before[at] as FiveRegisterInstruction).registerC

            val hooked = MutableMethod(native)
            hooked.hookCaptionToggle("Hide video overlays")
            val after = hooked.implementation!!.instructions.toList()
            val call = after[at + 1]
            assertEquals(Opcode.INVOKE_STATIC_RANGE, call.opcode)
            val target = call.getReference<MethodReference>()!!
            assertEquals(CAPTION_TOGGLE_EXTENSION, target.definingClass)
            assertEquals("toggleCreated", target.name)
            assertEquals(listOf("Landroid/view/View;"), target.parameterTypes.map { it.toString() })
            assertEquals(view, (call as RegisterRangeInstruction).startRegister)
            assertEquals(1, call.registerCount)
            assertEquals(before.map { it.opcode }, after.filterIndexed { index, _ -> index != at + 1 }.map { it.opcode })
        }
    }

    @Test
    fun glassFollowsNativeInboxAndMessagePopupsAndBlockingWarnings() {
        val popup = sample(
            """
                invoke-interface {v2}, LX/Menu;->show()V
                invoke-virtual {v5, v6, v2, v2, v2}, LX/Popup;->showAtLocation(Landroid/view/View;III)V
                return-void
            """,
        )
        assertEquals(2, popup.hookMessagePopup())
        val code = popup.implementation!!.instructions
        assertCall("Inbox", code[1], "popupShown", listOf("Ljava/lang/Object;"), 2, 1)
        assertCall("chat", code[3], "popupShown", listOf("Ljava/lang/Object;"), 5, 1)
        val alert = sample(
            """
                invoke-virtual {v1}, LX/Wrap;->get()Landroid/app/Dialog;
                move-result-object v0
                invoke-static {v0}, LX/Show;->show(Landroid/app/Dialog;)V
                sget-object v0, Lcom/ss/android/ugc/aweme/PopupMonitorServiceImpl;->instance:Lcom/ss/android/ugc/aweme/PopupMonitorServiceImpl;
                invoke-static {v1}, Lcom/ss/android/ugc/aweme/PopupMonitorServiceImpl;->track(LX/Wrap;)V
                return-void
            """,
        )
        assertEquals(1, alert.hookAlertDialog())
        assertCall("warning", alert.implementation!!.instructions[3], "tuxSheetShown",
            listOf("Landroid/app/Dialog;"), 0, 1)
    }

    /** The dialogs' card drops every change once painted, so the glass needs its lock to let it by (#866). */
    @Test
    fun theDialogCardsLockLetsGlassThroughAndAnswersEveryoneElse() {
        Fixtures.forEachDeclared { apk ->
            val version = Fixtures.versionOf(apk)
            val card = app.morphe.classesOf(apk).single { it.type == TUX_CARD }
            val locks = card.methods.filter(::isCardLock)
            assertEquals("$version: locks on the card", 1, locks.size)
            val background = card.methods.single { it.name == "setBackground" }.implementation!!.instructions
            assertTrue("$version: the background asks it", background.any {
                it.getReference<MethodReference>()?.let { call -> call.name == locks.single().name && call.returnType == "Z" } == true
            })
            val patched = MutableMethod(locks.single())
            patched.letGlassOnCard()
            assertEquals(version, BridgeTypeFlow.check(locks.single()), BridgeTypeFlow.check(patched))
            val code = patched.implementation!!.instructions.toList()
            assertEquals(version, "dressing", code.first().getReference<MethodReference>()?.name)
            assertEquals(version, locks.single().implementation!!.instructions.map { it.opcode },
                code.takeLast(locks.single().implementation!!.instructions.count()).map { it.opcode })
        }
    }

    /**
     * The chat's hold menu and the photo page (#866), on the real code: the held message is handed
     * over on the branch that leaves it in the list, both covers over the chat go through the
     * extension, and the photo's holder names the method that says where its picture is.
     */
    @Test
    fun `the held message, its covers and the photo's place reach the extension`() {
        Fixtures.forEachDeclared { apk ->
            val version = Fixtures.versionOf(apk)
            val dex = Fixtures.dexContainer(apk, Opcodes.getDefault())
            val all = dex.dexEntryNames.flatMap { dex.getEntry(it)!!.dexFile.classes }.associateBy { it.type }
            val touched = mutableMapOf<String, MutableClass>()
            val inline = all.values.firstNotNullOf { owner ->
                owner.methods.firstOrNull { InlineMessageMenuFingerprint.takes(it, owner) }
            }
            val hookedInline = MutableMethod(inline)
            hookAdditionalGlass(hookedInline) { type ->
                all[type]?.let { touched.getOrPut(type) { MutableClass(it) } }
            }
            val first = hookedInline.implementation!!.instructions.first()
            assertCall("$version: inline menu", first, "messageMenuShown",
                listOf("Landroid/view/View;", "Landroid/view/View;"),
                inline.implementation!!.registerCount - 5, 2)

            val calls = touched.values.flatMap { it.methods }.flatMap { method ->
                method.implementation?.instructions.orEmpty()
                    .mapNotNull { it.getReference<MethodReference>() }
                    .filter { it.definingClass == GLASS_SHEETS_EXTENSION }.map { method to it.name }
            }
            fun count(name: String) = calls.count { it.second == name }
            assertEquals("$version: held message", 1, count("messageHeld"))
            assertEquals("$version: the menu's cover and both ends of the list's", 3, count("heldDim"))
            assertEquals("$version: photo", listOf(1, 1, 1),
                listOf("photoBound", "photoPictureFrom", "photoHeldBy").map(::count))

            val shown = calls.single { it.second == "messageHeld" }.first
            val code = shown.implementation!!.instructions.toList()
            val held = code.indexOfFirst { it.getReference<MethodReference>()?.name == "messageHeld" }
            assertTrue("$version: the popup is known first",
                code.indexOfFirst { it.getReference<MethodReference>()?.name == "popupShown" } in 0 until held)
            for ((method, _) in calls.filter { it.second == "heldDim" }) {
                val body = method.implementation!!.instructions.toList()
                body.indices.filter { body[it].getReference<MethodReference>()?.name == "heldDim" }.forEach {
                    assertEquals(Opcode.MOVE_RESULT, body[it + 1].opcode)
                    assertEquals((body[it] as RegisterRangeInstruction).startRegister,
                        (body[it + 1] as OneRegisterInstruction).registerA)
                }
            }

            val holder = touched.values.single { owner -> owner.methods.any { m -> calls.any { it.first === m && it.second == "photoBound" } } }
            val picture = photoPictureMethod(holder)!!
            // The holders of real photos answer it from the image itself.
            assertTrue("$version: $picture", all.values.any { owner ->
                owner.superclass == holder.type && owner.methods.any { method ->
                    method.name == picture && method.implementation!!.instructions.any {
                        it.getReference<MethodReference>()?.name == "getLocationInWindow"
                    }
                }
            })
        }
    }

    private fun sample(body: String): MutableMethod = MutableMethod(
        ImmutableMethod(
            "LX/Wrap;", "action", emptyList(), "V", AccessFlags.PUBLIC.value,
            null, null, ImmutableMethodImplementation(8, emptyList(), null, null),
        ),
    ).apply { addInstructions(body) }

    private val wanted = setOf(TUX_BASE_SHEET, COMMENT_PAGE_BASE, DEFAULT_COMMENT_PAGE, SIDEBAR_MENU_PAGE, PROFILE_PAGE_MENU)

    @Test
    fun `each declared build has every sheet's hook in one place`() {
        Fixtures.forEachDeclared { apk ->
            val version = Fixtures.versionOf(apk)
            val classes = classesOf(apk)
            assertEquals("$version: found ${classes.keys}", wanted, classes.keys)

            val tux = classes.getValue(TUX_BASE_SHEET)
            assertEquals("$version: BaseSheet.onStart", 1, tux.methods.count(::isSheetStart))
            assertTrue("$version: onStart reads no dialog", tuxSheetDialogIndex(tux.methods.single(::isSheetStart)) > 0)

            val comments = classes.getValue(COMMENT_PAGE_BASE)
            assertEquals("$version: the comment sheet's onViewCreated", 1, comments.methods.count(::isViewCreated))
            // The sheet the feed opens is the default one, and its onViewCreated runs the base's first.
            val default = classes.getValue(DEFAULT_COMMENT_PAGE)
            assertEquals(COMMENT_PAGE_BASE, default.superclass)
            val callsBase = default.methods.single(::isViewCreated).implementation!!.instructions.any { instruction ->
                instruction.opcode == Opcode.INVOKE_SUPER && instruction.getReference<MethodReference>()?.let {
                    it.definingClass == COMMENT_PAGE_BASE && it.name == "onViewCreated"
                } == true
            }
            assertTrue("$version: the default comment sheet skips the base's onViewCreated", callsBase)

            for (page in listOf(SIDEBAR_MENU_PAGE, PROFILE_PAGE_MENU)) {
                val menu = classes.getValue(page)
                assertEquals("$version: $page onViewCreated", 1, menu.methods.count(::isViewCreated))
                assertEquals("$version: $page onNodeShow", 1, menu.methods.count(::isNodeShow))
                assertEquals("$version: $page onNodeHide", 1, menu.methods.count(::isNodeHide))
            }

            val resolved = resolveGlassSheets("Hide video overlays", true) { type ->
                classes[type]?.let { MutableClass(it) }
            }
            assertEquals(
                listOf("tuxSheetHooked", "commentSheetHooked", "sidebarMenuHooked", "pageMenuHooked"),
                resolved.map { it.marker },
            )
        }
    }

    @Test
    fun `the TUX sheet hook takes the dialog onStart just read and leaves the body as it was`() {
        Fixtures.forEachDeclared { apk ->
            val version = Fixtures.versionOf(apk)
            val native = classesOf(apk).getValue(TUX_BASE_SHEET).methods.single(::isSheetStart)
            val before = native.implementation!!.instructions.toList()
            val at = tuxSheetDialogIndex(native)
            val dialog = (before[at] as OneRegisterInstruction).registerA

            val hooked = MutableMethod(native)
            hooked.hookTuxSheetStart("Hide video overlays")
            val after = hooked.implementation!!.instructions.toList()

            val call = after[at + 1]
            assertCall("$version: onStart", call, "tuxSheetShown", listOf("Landroid/app/Dialog;"), dialog, 1)
            assertEquals("$version: the getDialog call before it", Opcode.INVOKE_VIRTUAL, after[at - 1].opcode)
            assertEquals(before.map { it.opcode }, after.filterIndexed { index, _ -> index != at + 1 }.map { it.opcode })
        }
    }

    @Test
    fun `the comment and menu hooks go first with the fragment and its view`() {
        Fixtures.forEachDeclared { apk ->
            val version = Fixtures.versionOf(apk)
            val classes = classesOf(apk)

            val created = classes.getValue(COMMENT_PAGE_BASE).methods.single(::isViewCreated)
            checkFirst("$version: comment sheet", created, "commentSheetCreated", listOf("Landroid/view/View;"), 1, 1) {
                it.hookCommentSheetCreated()
            }
            for (page in listOf(SIDEBAR_MENU_PAGE, PROFILE_PAGE_MENU)) {
                val menu = classes.getValue(page)
                checkFirst("$version: $page created", menu.methods.single(::isViewCreated), "menuPageCreated",
                    listOf("Ljava/lang/Object;", "Landroid/view/View;"), 0, 2) { it.hookMenuPageCreated() }
                checkFirst("$version: $page shown", menu.methods.single(::isNodeShow), "menuPageShown",
                    listOf("Ljava/lang/Object;"), 0, 1) { it.hookMenuPageShown() }
                checkFirst("$version: $page hidden", menu.methods.single(::isNodeHide), "menuPageHidden",
                    listOf("Ljava/lang/Object;"), 0, 1) { it.hookMenuPageHidden() }
            }
        }
    }

    @Test
    fun `a build without one sheet leaves that one out and keeps the others`() {
        Fixtures.forEachDeclared { apk ->
            val classes = classesOf(apk)
            val resolved = resolveGlassSheets("Hide video overlays", false) { type ->
                if (type == SIDEBAR_MENU_PAGE) null else classes[type]?.let { MutableClass(it) }
            }
            assertEquals(listOf("tuxSheetHooked", "commentSheetHooked", "pageMenuHooked"), resolved.map { it.marker })
            assertFalse(resolved.any { it.marker == "sidebarMenuHooked" })
        }
    }

    /** Puts one hook in a copy of {@code native} and checks it went in at 0 with the parameters it names. */
    private fun checkFirst(
        what: String,
        native: Method,
        name: String,
        parameters: List<String>,
        firstParameter: Int,
        count: Int,
        hook: (MutableMethod) -> Unit,
    ) {
        val before = native.implementation!!.instructions.toList()
        val hooked = MutableMethod(native)
        hook(hooked)
        val after = hooked.implementation!!.instructions.toList()
        // p0 is this, and none of these methods takes a wide parameter.
        val p0 = native.implementation!!.registerCount - (1 + native.parameterTypes.size)
        assertCall(what, after[0], name, parameters, p0 + firstParameter, count)
        assertEquals(what, before.map { it.opcode }, after.drop(1).map { it.opcode })
    }

    private fun assertCall(what: String, call: Instruction, name: String, parameters: List<String>, first: Int, count: Int) {
        assertEquals(what, Opcode.INVOKE_STATIC_RANGE, call.opcode)
        val reference = call.getReference<MethodReference>()!!
        assertEquals(what, GLASS_SHEETS_EXTENSION, reference.definingClass)
        assertEquals(what, name, reference.name)
        assertEquals(what, parameters, reference.parameterTypes.map { it.toString() })
        assertEquals(what, "V", reference.returnType)
        assertEquals(what, first, (call as RegisterRangeInstruction).startRegister)
        assertEquals(what, count, call.registerCount)
    }

    /** The classes the hooks live in, from one build, walked once. */
    private fun classesOf(apk: File): Map<String, ClassDef> {
        val found = mutableMapOf<String, ClassDef>()
        val container = Fixtures.dexContainer(apk, Opcodes.getDefault())
        for (entry in container.dexEntryNames) {
            for (classDef in container.getEntry(entry)!!.dexFile.classes) {
                if (classDef.type in wanted) found[classDef.type] = classDef
            }
        }
        return found
    }
}

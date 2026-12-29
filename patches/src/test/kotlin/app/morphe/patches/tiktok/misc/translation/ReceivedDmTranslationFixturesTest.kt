/*
 * Copyright 2026 Hushfeed contributors
 * https://github.com/SysAdminDoc/hushfeed
 */
package app.morphe.patches.tiktok.misc.translation

import app.morphe.Fixtures
import app.morphe.patcher.patch.PatchException
import app.morphe.patcher.util.proxy.mutableTypes.MutableMethod
import app.morphe.util.getReference
import com.android.tools.smali.dexlib2.AccessFlags
import com.android.tools.smali.dexlib2.Opcode
import com.android.tools.smali.dexlib2.Opcodes
import com.android.tools.smali.dexlib2.iface.ClassDef
import com.android.tools.smali.dexlib2.iface.Method
import com.android.tools.smali.dexlib2.iface.instruction.NarrowLiteralInstruction
import com.android.tools.smali.dexlib2.iface.instruction.OneRegisterInstruction
import com.android.tools.smali.dexlib2.iface.instruction.OffsetInstruction
import com.android.tools.smali.dexlib2.iface.reference.FieldReference
import com.android.tools.smali.dexlib2.iface.reference.MethodReference
import com.android.tools.smali.dexlib2.iface.reference.TypeReference
import com.android.tools.smali.dexlib2.immutable.ImmutableClassDef
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertSame
import org.junit.Assert.assertTrue
import org.junit.Assert.assertThrows
import org.junit.Test
import java.io.File

class ReceivedDmTranslationFixturesTest {
    @Test fun `all reflected received owners and untouched native menu returns qualify on declared hosts`() = withClasses { classes ->
        val targets = findReceivedPreviewTargets(classes::get)
        assertEquals(RECEIVED_ASSEM, targets.bind.definingClass)
        assertEquals(RECEIVED_MENU, targets.menu.definingClass)
        // 48.0.2's bind finishes once after its cancellation (47.9.3's twice).
        assertEquals(1, targets.bind.receivedBindReturns().size)
        val native = targets.menu.implementation!!.instructions.toList()
        val patched = MutableMethod(targets.menu)
        patched.appendReceivedMenu(targets.result)
        val code = patched.implementation!!.instructions.toList()
        assertEquals(native.size + 2, code.size)
        assertEquals("appendAction", code[targets.result.returned].getReference<MethodReference>()!!.name)
        assertEquals(3, code.count { it.opcode == Opcode.RETURN_OBJECT })
        val originalCalls = native.mapNotNull { it.getReference<MethodReference>() }
        assertEquals(originalCalls, code.mapNotNull { it.getReference<MethodReference>() }.filter { it.definingClass != RECEIVED_PREVIEW })
        assertTrue(originalCalls.any { it.definingClass == "Lcom/bytedance/ies/powerlist/PowerCell;" && it.name == "getItem" })
    }

    @Test fun `ordinary untranslated text uses the same received model with nullable translation metadata`() = withClasses { classes ->
        // 47.5.3 obfuscates TextTranslateProtocol, so pin it by the skeleton protocol it implements and the cell it registers.
        val protocol = classes.getValue("LX/0PDA;")
        assertTrue("Lcom/ss/android/ugc/aweme/im/sdk/chat/messagelist/skeleton/protocol/SkeletonMessageListProtocol;" in protocol.interfaces)
        assertTrue(protocol.methods.single { it.name == "<init>" }.implementation!!.instructions.any {
            it.opcode == Opcode.CONST_CLASS && it.getReference<TypeReference>()?.type == RECEIVED_CELL
        })
        val enabled = protocol.methods.single { it.name == "isEnabled" }
        assertEquals(listOf(Opcode.CONST_4, Opcode.RETURN), enabled.implementation!!.instructions.map { it.opcode })
        // The received row's builder (47.9.3's LJII, 48.0.2's LIZLLL), the one that makes the received model.
        val receive = protocol.methods.single { method -> method.calls().any { it.definingClass == "LX/0fJb;" && it.name == "<init>" } }
        val code = receive.implementation!!.instructions.toList()
        val offsets = code.runningFold(0) { offset, instruction -> offset + instruction.codeUnits }
        val metadata = code.indexOfFirst { it.getReference<MethodReference>()?.let { reference ->
            reference.definingClass == "LX/0HUi;" && reference.returnType == "Lcom/ss/android/ugc/aweme/IMTranslationData;"
        } == true }
        assertTrue(metadata >= 0)
        assertEquals(Opcode.MOVE_RESULT_OBJECT, code[metadata + 1].opcode)
        assertEquals(Opcode.IF_EQZ, code[metadata + 2].opcode)
        assertEquals((code[metadata + 1] as OneRegisterInstruction).registerA, (code[metadata + 2] as OneRegisterInstruction).registerA)
        val destination = offsets[metadata + 2] + (code[metadata + 2] as OffsetInstruction).codeOffset
        val language = code.indexOfFirst { it.getReference<FieldReference>()?.name == "sourceLanguage" }
        assertTrue(language > metadata && destination > offsets[language])
        val constructor = code.indexOfFirst { it.getReference<MethodReference>()?.let { reference -> reference.definingClass == "LX/0fJb;" && reference.name == "<init>" } == true }
        assertTrue(destination < offsets[constructor])
        val model = classes.getValue("LX/0fJb;")
        assertTrue("LX/0PDp;" in model.interfaces)
        // The model's CharSequence getter (48.1.3's LJIILJJIL, 48.2.3's LJIILIIL reading LLJJJ).
        assertTrue(model.methods.single { it.name == "LJIILJJIL" }.fields().any { it.name == "LLJJJJLIIL" && it.type == "Ljava/lang/CharSequence;" })
        assertTrue(model.methods.single { it.name == RECEIVED_TRANSLATED_TEXT }.calls().any { it.definingClass == "LX/0PFz;" && it.name == "LIZJ" })
    }

    @Test fun `native menu styles custom text and invokes only the added callback`() = withClasses { classes ->
        for (owner in listOf("LX/0ffE;", "LX/0ffF;")) {
            val binder = classes.getValue(owner).methods.single { it.name == "onBindViewHolder" }
            assertTrue(binder.implementation!!.instructions.any { it.opcode == Opcode.CHECK_CAST && it.getReference<TypeReference>()?.type == "LX/0ffA;" })
            assertTrue(binder.fields().any { it.definingClass == "LX/0ffA;" && it.name == "LIZ" && it.type == "Ljava/lang/String;" })
            assertTrue(binder.calls().any { it.definingClass == "Landroid/widget/TextView;" && it.name == "setText" })
            assertTrue(binder.calls().any { it.definingClass == "Lcom/bytedance/tux/icon/TuxIconView;" && it.name == "setIconRes" })
        }
        // 48.1.3's Ljv6/AbS538S0100000_26_I1; LIZ$0 and LIZ$21, 48.2.1's Lux6/AbS678S0100000_39_I1; LIZ$5 and LIZ$9,
        // 48.2.3's Lux6/AbS653S0100000_25_I1; LIZ$14 and LIZ$16, 48.3.2's Lvx6/AbS763S0100000_33_I1; LIZ$17 and LIZ$0,
        // 48.3.3's Lxx6/AbS758S0100000_29_I1; LIZ$6 and LIZ$5. The binders above pass the case keys, 25 and 1.
        val dispatch = classes.getValue("Ljy6/AbS530S0100000_18_I1;")
        for (name in listOf("LIZ\$25", "LIZ\$1")) {
            val method = dispatch.methods.single { it.name == name }
            assertEquals(listOf("Lkotlin/jvm/functions/Function1;->invoke"), method.calls().map { "${it.definingClass}->${it.name}" })
            assertEquals(listOf("LJII"), method.fields().filter { it.definingClass == "LX/0fSw;" }.map { it.name })
            assertFalse(method.calls().any { it.name.contains("send", true) || it.name.contains("translate", true) })
        }
    }

    @Test fun `native text session and current model remain distinct from alignment and sent row owners`() = withClasses { classes ->
        val assem = classes.getValue(RECEIVED_ASSEM)
        // 48.3.3's iu, 48.3.2's nu, 48.2.3's pt, 48.2.1's It, 48.1.3's Us, 48.0.4's Mr, 48.0.2's Jr, 47.9.3's Yq.
        val rendering = assem.methods.single { it.name == "zu" }
        assertTrue(rendering.fields().any { it.definingClass == RECEIVED_ASSEM && it.name == RECEIVED_SESSION_LAZY && it.type == "LX/051w;" })
        assertTrue(rendering.fields().any { it.definingClass == "LX/0NSQ;" && it.name == "LL" && it.type.endsWith("/SessionInfo;") })
        val getter = assem.methods.single { it.name == RECEIVED_BODY }
        assertTrue(getter.fields().any { it.name == "LLJLL" && it.type == "LX/051w;" })
        assertTrue(classes.getValue("LX/0OoX;").fields.any { it.name == "LL" && it.type == "Landroid/view/View;" })
        // The skeleton's own body (48.0.4's Xr, 48.0.2's as, 47.9.3's hr) wraps the view it finds in its own
        // container. 48.0.4 built it in place and kept it in a field, with the lazy as the other path;
        // 48.1.3's bt, 48.2.1's Xt, 48.2.3's Mt, 48.3.2's and 48.3.3's vu and 48.4.2's Gu only read the lazy, and the
        // lazy's builder makes the body.
        val skeletonType = "Lcom/ss/android/ugc/aweme/im/sdk/chat/messagelist/skeleton/cell/IMSkeletonLayoutReusedUISlotAssem;"
        val skeleton = classes.getValue(skeletonType)
        val alignment = skeleton.methods.single { it.name == "Gu" && it.returnType == "LX/0OoX;" }
        val alignmentLazy = alignment.fields().single { it.definingClass == skeletonType && it.type == "LX/035B;" }.name
        val skeletonInit = skeleton.methods.single { it.name == "<init>" }.implementation!!.instructions.toList()
        val stored = skeletonInit.indexOfFirst { it.opcode == Opcode.IPUT_OBJECT && it.getReference<FieldReference>()?.name == alignmentLazy }
        val created = skeletonInit.subList(0, stored).indexOfLast { it.opcode == Opcode.NEW_INSTANCE }
        val builder = skeletonInit[created].getReference<TypeReference>()!!.type
        // 48.3.2 merged the skeleton's lazy builders into one lambda group (Lkotlin/jvm/internal/AwS596S0100000_24_I1;)
        // that switches on the case key its constructor takes (313 for this lazy), so read that case's invoke$<key>.
        val case = skeletonInit.subList(created, stored).firstNotNullOfOrNull { (it as? NarrowLiteralInstruction)?.narrowLiteral }
        val build = classes.getValue(builder).methods.singleOrNull { method -> method.name == "invoke" &&
            method.calls().any { it.definingClass == "LX/0OoX;" } } ?: classes.getValue(builder).methods.single { it.name == "invoke\$$case" }
        assertTrue(build.calls().any { it.definingClass == "LX/0OoX;" && it.name == "<init>" && it.parameterTypes.first().toString() == "Landroid/view/View;" })
        assertTrue(build.fields().any { it.definingClass == builder && it.type == skeletonType } || build.implementation!!.instructions.any {
            it.opcode == Opcode.CHECK_CAST && it.getReference<TypeReference>()?.type == skeletonType })
        val unbind = assem.methods.single { it.name == "unBind" }
        // 48.1.3's unBind only cancelled. 48.2.1's cancels first, then clears the row's own LX/0Dvo; lazy
        // (LLJLIL), which is still nothing the preview owns.
        assertEquals(listOf(RECEIVED_CANCEL, "getValue", "clear"), unbind.calls().map { it.name })
        assertEquals(listOf("LX/0OlT;"), unbind.calls().filter { it.name == "clear" }.map { it.definingClass })
        val cancel = assem.methods.single { it.name == RECEIVED_CANCEL }
        assertTrue(cancel.calls().any { it.name == "dispose" && it.definingClass == "LX/06Zm;" })
        assertTrue(cancel.calls().any { it.definingClass == "Lkotlinx/coroutines/JobSupport;" && it.name == "LIZ" })
        assertTrue(classes.getValue(RECEIVED_ROW).superclass == RECEIVED_ASSEM)
        assertFalse(RECEIVED_ROW == "${RECEIVED_CONTENT}TextTranslateSendAssem;")
    }

    @Test fun `changed received subtype session ownership and native menu constructors fail before wiring`() = withClasses { classes ->
        val menu = classes.getValue(RECEIVED_MENU)
        val noCell = replace(menu, fields = menu.fields.filterNot { it.name == RECEIVED_MENU_CELL })
        assertThrows(PatchException::class.java) { findReceivedPreviewTargets((classes + (menu.type to noCell))::get) }
        val received = classes.getValue(RECEIVED_ROW)
        val wrongRow = replace(received, superclass = "${RECEIVED_CONTENT}TextTranslateSendAssem;")
        assertThrows(PatchException::class.java) { findReceivedPreviewTargets((classes + (received.type to wrongRow))::get) }
        val holder = classes.getValue("LX/0NSQ;")
        val noSession = replace(holder, fields = holder.fields.filterNot { it.name == "LL" })
        assertThrows(PatchException::class.java) { findReceivedPreviewTargets((classes + (holder.type to noSession))::get) }
        val item = classes.getValue("LX/0fSw;")
        val noFactory = replace(item, methods = item.methods.filterNot { it.name == "<init>" })
        assertThrows(PatchException::class.java) { findReceivedPreviewTargets((classes + (item.type to noFactory))::get) }
    }

    @Test fun `both declared preview plans qualify before installation and either missing owner remains fatal`() = withClasses { classes ->
        val plans = findDmPreviewPlans(true, classes::get)
        assertNotNull(plans.outgoing)
        assertNotNull(plans.received)
        val editor = MutableMethod(plans.outgoing!!.viewCreated)
        val menu = MutableMethod(plans.received!!.menu)
        val beforeEditor = editor.implementation!!.instructions.toList()
        val beforeMenu = menu.implementation!!.instructions.toList()
        val lookup = classes + listOf(editor, menu).associate { method ->
            method.definingClass to replace(classes.getValue(method.definingClass), methods = classes.getValue(method.definingClass).methods.map {
                if (it.name == method.name && it.parameterTypes == method.parameterTypes) method else it
            })
        }
        var omitted = 0
        for (missing in listOf(DM_ASSEM, RECEIVED_MENU)) {
            assertThrows(PatchException::class.java) {
                findDmPreviewPlans(true, { if (it == missing) null else lookup[it] }) { _, _ -> omitted++ }
            }
            assertEquals(beforeEditor, editor.implementation!!.instructions.toList())
            assertEquals(beforeMenu, menu.implementation!!.instructions.toList())
        }
        assertEquals(0, omitted)
    }

    @Test fun `an undeclared host omits only its unavailable UI feature`() = withClasses { classes ->
        val omitted = mutableListOf<String>()
        val noComposer = findDmPreviewPlans(false, { if (it == DM_ASSEM) null else classes[it] }) { feature, _ -> omitted += feature }
        assertNull(noComposer.outgoing)
        assertNotNull(noComposer.received)
        assertEquals(listOf("DM draft preview"), omitted)
        omitted.clear()
        val noReceived = findDmPreviewPlans(false, { if (it == RECEIVED_MENU) null else classes[it] }) { feature, _ -> omitted += feature }
        assertNotNull(noReceived.outgoing)
        assertNull(noReceived.received)
        assertEquals(listOf("received message preview"), omitted)
    }

    @Test fun `incoming qualification independently requires the shared request language cancellation and response ABIs`() = withClasses { classes ->
        val defects = listOf(
            "LX/04De;" to replace(classes.getValue("LX/04De;"), methods = classes.getValue("LX/04De;").methods.filterNot { it.name == "LJJJJZI" }),
            "LX/0GNw;" to replace(classes.getValue("LX/0GNw;"), methods = classes.getValue("LX/0GNw;").methods.filterNot { it.name == "LIZ" }),
            "LX/0GO7;" to replace(classes.getValue("LX/0GO7;"), methods = classes.getValue("LX/0GO7;").methods.filterNot { it.name == "LIZLLL" }),
            "LX/03Ay;" to replace(classes.getValue("LX/03Ay;"), methods = classes.getValue("LX/03Ay;").methods.filterNot { it.name == "LIZJ" }),
            "LX/03AQ;" to replace(classes.getValue("LX/03AQ;"), methods = classes.getValue("LX/03AQ;").methods.filterNot { it.name == "onSubscribe" }),
            "LX/039n;" to replace(classes.getValue("LX/039n;"), methods = classes.getValue("LX/039n;").methods.filterNot { it.name == "dispose" }),
            "Lcom/ss/android/ugc/aweme/translation/model/MultiTranslationResultDM;".let { type ->
                type to replace(classes.getValue(type), fields = classes.getValue(type).fields.filterNot { it.name == "results" })
            },
            "Lcom/ss/android/ugc/aweme/translation/model/TranslationResultDM;".let { type ->
                type to replace(classes.getValue(type), fields = classes.getValue(type).fields.filterNot { it.name == "originalText" })
            },
        )
        for ((type, changed) in defects) {
            val lookup = classes + (type to changed)
            assertThrows(PatchException::class.java) { findReceivedPreviewTargets(lookup::get) }
            assertThrows(PatchException::class.java) { findDmPreviewPlans(true, lookup::get) }
            val omitted = mutableListOf<String>()
            val optional = findDmPreviewPlans(false, lookup::get) { feature, _ -> omitted += feature }
            assertNull(optional.outgoing)
            assertNull(optional.received)
            assertEquals(listOf("DM draft preview", "received message preview"), omitted)
            val withoutComposer = findDmPreviewPlans(false, { if (it == DM_ASSEM) null else lookup[it] })
            assertNull(withoutComposer.received)
        }
    }

    @Test fun `undeclared host policy never suppresses an unexpected qualification failure`() {
        val failure = IllegalStateException("unexpected reader failure")
        val actual = assertThrows(IllegalStateException::class.java) {
            findDmPreviewPlans(false, { throw failure }) { _, _ -> throw AssertionError("Unexpected failures must not be omitted") }
        }
        assertSame(failure, actual)
    }

    @Test fun `missing shared account broadcasts omit both previews and strict hosts fail before mutation`() = withClasses { classes ->
        val plans = findDmPreviewPlans(true, classes::get)
        assertNotNull(plans.accounts)
        val editor = MutableMethod(plans.outgoing!!.viewCreated)
        val menu = MutableMethod(plans.received!!.menu)
        val editorBefore = editor.implementation!!.instructions.toList()
        val menuBefore = menu.implementation!!.instructions.toList()
        val lookup = classes + (DM_ASSEM to replace(classes.getValue(DM_ASSEM),
            methods = classes.getValue(DM_ASSEM).methods.filterNot { it == plans.outgoing.viewCreated } + editor)) +
            (RECEIVED_MENU to replace(classes.getValue(RECEIVED_MENU),
                methods = classes.getValue(RECEIVED_MENU).methods.filterNot { it == plans.received.menu } + menu))
        for (missing in listOf(DM_ACCOUNT_BROADCASTER, DM_ACCOUNT_LISTENER)) {
            assertThrows(PatchException::class.java) { findDmPreviewPlans(true, { if (it == missing) null else lookup[it] }) }
            val omitted = mutableListOf<String>()
            val optional = findDmPreviewPlans(false, { if (it == missing) null else lookup[it] }) { feature, _ -> omitted += feature }
            assertNull(optional.outgoing); assertNull(optional.received); assertNull(optional.accounts)
            assertEquals(listOf("DM draft preview", "received message preview"), omitted)
            assertEquals(editorBefore, editor.implementation!!.instructions.toList())
            assertEquals(menuBefore, menu.implementation!!.instructions.toList())
            val incomingOnly = findDmPreviewPlans(false, { if (it == missing || it == DM_ASSEM) null else lookup[it] })
            assertNull(incomingOnly.received); assertNull(incomingOnly.accounts)
        }
    }

    @Test fun `independent previews share one account plan and never depend on late SDK logout`() = withClasses { classes ->
        for (missing in listOf(DM_ASSEM, RECEIVED_MENU, "LX/0F14;")) {
            val plans = findDmPreviewPlans(false, { if (it == missing) null else classes[it] })
            assertNotNull(plans.accounts)
            assertEquals(missing != DM_ASSEM, plans.outgoing != null)
            assertEquals(missing != RECEIVED_MENU, plans.received != null)
        }
        val neither = findDmPreviewPlans(false, {
            when (it) {
                DM_ASSEM, RECEIVED_MENU -> null
                DM_ACCOUNT_BROADCASTER, DM_ACCOUNT_LISTENER -> throw AssertionError("No preview needs an account hook")
                else -> classes[it]
            }
        })
        assertNull(neither.accounts)
    }

    @Test fun `an unexpected shared account reader error stays fatal on optional hosts`() = withClasses { classes ->
        val failure = IllegalStateException("unexpected account reader failure")
        val actual = assertThrows(IllegalStateException::class.java) {
            findDmPreviewPlans(false, { if (it == DM_ACCOUNT_BROADCASTER) throw failure else classes[it] }) {
                _, _ -> throw AssertionError("Unexpected shared errors must not be omitted")
            }
        }
        assertSame(failure, actual)
    }

    /**
     * The preview reads the row's body and the translate switch by reflection, and the 48.4.2
     * retarget left both on 48.3.3's names (Au, LJIIZILJ): the preview switched itself off with no
     * error. The extension's names have to be the declared host's members.
     */
    @Test fun `the preview's reflected body getter and translate switch exist on the declared host`() = withClasses { classes ->
        val repo = if (File("src/main/kotlin").isDirectory) File("..") else File(".")
        val source = File(repo, "extensions/tiktok/src/main/java/app/morphe/extension/tiktok/translation/ReceivedDmTranslationPreview.java").readText()
        val body = Regex("""owner\.getMethod\("(\w+)"\)\.invoke\(assem\);\s*Class<\?> bodyType = NativeDmTranslation\.type\(loader, "X\.(\w+)"\)""")
            .find(source) ?: throw AssertionError("the preview no longer reads the row's body")
        assertEquals(RECEIVED_BODY, body.groupValues[1])
        val getter = classes.getValue(RECEIVED_ASSEM).methods.singleOrNull {
            it.name == body.groupValues[1] && it.parameterTypes.isEmpty()
        }
        assertNotNull("TextTranslateAssem.${body.groupValues[1]}()", getter)
        assertEquals("LX/${body.groupValues[2]};", getter!!.returnType)
        val switch = Regex("""Class<\?> service = NativeDmTranslation\.type\(loader, "X\.(\w+)"\);\s*if \(!Boolean\.TRUE\.equals\(service\.getMethod\("(\w+)"\)\.invoke\(service\.getField\("(\w+)"\)""")
            .find(source) ?: throw AssertionError("the preview no longer reads the translate switch")
        val service = classes.getValue("LX/${switch.groupValues[1]};")
        assertTrue("${service.type}->${switch.groupValues[2]}()Z", service.methods.any {
            it.name == switch.groupValues[2] && it.parameterTypes.isEmpty() && it.returnType == "Z"
        })
        assertTrue("${service.type}->${switch.groupValues[3]}", service.fields.any {
            it.name == switch.groupValues[3] && it.type == service.type && AccessFlags.STATIC.isSet(it.accessFlags)
        })
    }

    private fun Method.calls() = implementation?.instructions?.mapNotNull { it.getReference<MethodReference>() }.orEmpty()
    private fun Method.fields() = implementation?.instructions?.mapNotNull { it.getReference<FieldReference>() }.orEmpty()
    private fun replace(owner: ClassDef, superclass: String? = owner.superclass,
        fields: Iterable<com.android.tools.smali.dexlib2.iface.Field> = owner.fields,
        methods: Iterable<Method> = owner.methods) = ImmutableClassDef(owner.type, owner.accessFlags, superclass,
        owner.interfaces, owner.sourceFile, owner.annotations, fields, methods)
    private fun withClasses(block: (Map<String, ClassDef>) -> Unit) {
        Fixtures.forEachDeclared { apk ->
            val container = Fixtures.dexContainer(apk, Opcodes.getDefault())
            val classes = container.dexEntryNames.asSequence().flatMap { container.getEntry(it)!!.dexFile.classes.asSequence() }.associateBy { it.type }
            block(classes)
        }
    }
}

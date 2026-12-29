/*
 * Copyright 2026 Hushfeed contributors
 * https://github.com/SysAdminDoc/hushfeed
 */
package app.morphe.patches.tiktok.misc.translation

import app.morphe.Fixtures
import app.morphe.patcher.patch.PatchException
import app.morphe.patcher.util.proxy.mutableTypes.MutableMethod
import app.morphe.util.addInstructions
import app.morphe.util.getReference
import app.morphe.patcher.extensions.InstructionExtensions.replaceInstruction
import com.android.tools.smali.dexlib2.Opcode
import com.android.tools.smali.dexlib2.iface.Annotation
import com.android.tools.smali.dexlib2.iface.ClassDef
import com.android.tools.smali.dexlib2.iface.Method
import com.android.tools.smali.dexlib2.iface.instruction.FiveRegisterInstruction
import com.android.tools.smali.dexlib2.iface.instruction.RegisterRangeInstruction
import com.android.tools.smali.dexlib2.iface.reference.FieldReference
import com.android.tools.smali.dexlib2.iface.reference.MethodReference
import com.android.tools.smali.dexlib2.iface.reference.StringReference
import com.android.tools.smali.dexlib2.iface.value.StringEncodedValue
import com.android.tools.smali.dexlib2.immutable.ImmutableClassDef
import org.junit.Assert.*
import org.junit.Test
import java.io.File

/** No native call or live message is exercised by these read-only vendor fixtures. */
class DmTranslationAnchorsTest {
    companion object {
        private val cache = mutableMapOf<String, Map<String, ClassDef>>()
        private const val RESPONSE = "Lcom/ss/android/ugc/aweme/translation/model/MultiTranslationResultDM;"
        private const val RESULT = "Lcom/ss/android/ugc/aweme/translation/model/TranslationResultDM;"
    }

    @Test fun `the declared build has exactly the typed composer editor lifecycle`() {
        Fixtures.forEachDeclared { apk ->
            assertEquals("48.4.2", Fixtures.versionOf(apk))
            val owners = owners(apk)
            val targets = findDmPreviewTargets(owners::get)
            assertEquals(DM_ASSEM, targets.viewCreated.definingClass)
            assertEquals("onViewCreated", targets.viewCreated.name)
            assertEquals(DM_COMPOSER, targets.constructor.definingClass)
            // 48.3.2 dropped the composer's eighth argument (48.2.3's had nine and 14 registers,
            // 48.3.3's eight and 13).
            assertEquals(8, targets.constructor.parameterTypes.size)
            assertEquals(12, targets.constructor.implementation!!.registerCount)
            assertEquals(DM_ABILITY, targets.constructor.parameterTypes[0].toString())
            assertEquals(DM_SESSION, targets.constructor.parameterTypes[4].toString())
            assertEquals("onCleared", targets.cleared.name)
            assertEquals(0, targets.editorStore.input)
            // The cached editor sits in v7 (48.3.3's v6); the hook reads it from the store itself.
            assertEquals(7, targets.editorStore.editor)
            assertEquals(DM_SESSION, owners.getValue("LX/0L2U;").superclass)
        }
    }

    @Test fun `capture calls follow real ownership stores and preserve every native lifecycle instruction`() {
        Fixtures.forEachDeclared { apk ->
            val targets = findDmPreviewTargets(owners(apk)::get)
            val editor = MutableMethod(targets.viewCreated)
            assertIntact(editor) { captureDmEditor(targets.editorStore) }
            val code = editor.implementation!!.instructions.toList()
            val store = code.indexOfFirst { it.opcode == Opcode.IPUT_OBJECT &&
                it.getReference<FieldReference>()?.let { field -> field.definingClass == DM_INPUT && field.name == "LLJJJJ" } == true }
            val captured = code[store + 1]
            assertEquals("bindInput", captured.getReference<MethodReference>()!!.name)
            assertEquals(listOf("Ljava/lang/Object;", "Landroid/view/View;"),
                captured.getReference<MethodReference>()!!.parameterTypes.map(CharSequence::toString))
            val registers = captured as FiveRegisterInstruction
            assertEquals(targets.editorStore.input, registers.registerC)
            assertEquals(targets.editorStore.editor, registers.registerD)
            code.forEachIndexed { index, instruction -> if (instruction.opcode == Opcode.RETURN_VOID) {
                val ready = code[index - 1]
                assertEquals("inputReady", ready.getReference<MethodReference>()!!.name)
                assertEquals(editor.implementation!!.registerCount - 2, (ready as RegisterRangeInstruction).startRegister)
                assertEquals(1, ready.registerCount)
            } }
            val composer = MutableMethod(targets.constructor)
            assertIntact(composer) { captureDmComposer() }
            val created = composer.implementation!!.instructions.single { it.getReference<MethodReference>()?.name == "composerCreated" }
            val args = created as FiveRegisterInstruction
            assertEquals(3, args.registerCount)
            val receiver = composer.implementation!!.registerCount - 9
            assertEquals(receiver, args.registerC)
            assertEquals(receiver + 1, args.registerD)
            assertEquals(receiver + 5, args.registerE)
            val cleared = MutableMethod(targets.cleared)
            assertIntact(cleared) { retireDmComposer() }
            assertEquals("composerCleared", cleared.implementation!!.instructions.first().getReference<MethodReference>()!!.name)
        }
    }

    @Test fun `the single chat scoped ability reaches the constructor as the actual InputFieldVM`() {
        Fixtures.forEachDeclared { apk ->
            val owners = owners(apk)
            assertTrue(DM_ABILITY in owners.getValue(DM_INPUT).interfaces)
            // 48.1.3's AObjectS181S0100000_26_I1 invoke$55 and LLLLLLLLL, 48.2.1's AObjectS154S0100000_18_I1 invoke$43,
            // 48.2.3's AObjectS156S0100000_18_I1 invoke$56 (the bot chat's input) and LLLLLLIL. 48.3.2's factory is
            // LX/02tf;->a, and 48.3.3's AObjectS185S0100000_29_I1 invoke$1 calls it. On 48.4.2 the factory is
            // LX/03Fc;->LLZZLLIL, and invoke$109 is the single chat input's case (SingleChatroomInputAssem).
            val scopeFactory = owners.getValue("LY/AObjectS161S0100000_18_I1;").methods.single { it.name == "invoke\$109" }
            assertTrue(scopeFactory.implementation!!.instructions.any { it.getReference<StringReference>() == null &&
                it.getReference<com.android.tools.smali.dexlib2.iface.reference.TypeReference>()?.type == DM_ABILITY })
            assertTrue(calls(scopeFactory).any { it.definingClass == "LX/04DD;" && it.name == "getAbility" })
            assertTrue(calls(scopeFactory).any { it.definingClass == "LX/03Fc;" && it.name == "LLZZLLIL" })
            val factory = owners.getValue("LX/03Fc;").methods.single { it.name == "LLZZLLIL" }
            val call = factory.implementation!!.instructions.single { it.getReference<MethodReference>()?.let { target ->
                target.definingClass == DM_COMPOSER && target.name == "<init>"
            } == true } as RegisterRangeInstruction
            assertEquals(9, call.registerCount)
            assertEquals(DM_ABILITY, factory.parameterTypes[0].toString())
            assertEquals(DM_SESSION, factory.parameterTypes[4].toString())
        }
    }

    @Test fun `the raw request has only text language and exclusion fields and exact response schemas`() {
        Fixtures.forEachDeclared { apk ->
            val owners = owners(apk)
            val request = owners.getValue("LX/0GO7;").methods.single { it.name == "LIZLLL" }
            assertEquals("/aweme/v1/translation/dm/", annotation(request.annotations, "LX/06ZZ;"))
            assertTrue(request.annotations.any { it.type == "LX/078n;" })
            assertEquals(listOf("original_list", "target_lang", "dnt_lang_list"),
                request.parameters.map { annotation(it.annotations, "LX/0AcP;") })
            assertEquals(List(3) { "Ljava/lang/String;" }, request.parameterTypes.map(CharSequence::toString))
            assertEquals("LX/03Ay;", request.returnType)
            for ((owner, expected) in mapOf(
                RESPONSE to mapOf("statusCode" to "status_code", "statusMsg" to "status_msg", "results" to "translated_list"),
                RESULT to mapOf("translationStatusCode" to "translation_status_code", "originalText" to "original_text",
                    "translatedText" to "translated_text", "textExtraList" to "text_extra_list"),
                "Lcom/ss/android/ugc/aweme/translation/repo/BizCompTranslationContent;" to mapOf("originalText" to "original_text",
                    "sourceLang" to "source_lang", "textExtraList" to "text_extra_list"),
            )) {
                assertEquals(expected, owners.getValue(owner).fields.filter { it.name in expected }.associate { it.name to annotation(it.annotations, "LX/03GG;") })
            }
        }
    }

    @Test fun `the API factory uses the native Retrofit origin and target and DNT come from the same service`() {
        Fixtures.forEachDeclared { apk ->
            val owners = owners(apk)
            val getter = owners.getValue("LX/0GNw;").methods.single { it.name == "LIZ" }
            assertTrue(getter.implementation!!.instructions.any { it.getReference<FieldReference>()?.definingClass == "LX/0GNz;" })
            val lazy = owners.getValue("LX/0GNz;").methods.single { it.name == "<clinit>" }
            // 48.1.3 un-merged the lazy's factory from a shared lambda (AFwS145S0000000_8_I1's invoke$47 on
            // 48.0.4) into a class of its own.
            assertTrue(calls(lazy).any { it.definingClass == "LX/0GO4;" && it.name == "<init>" })
            val factory = owners.getValue("LX/0GO4;").methods.single { it.name == "invoke" }
            assertTrue(calls(factory).any { it.definingClass == "Lcom/ss/android/ugc/aweme/framework/services/ServiceManager;" && it.name == "getService" })
            assertTrue(factory.implementation!!.instructions.any { it.getReference<FieldReference>()?.let { field ->
                field.definingClass == "LX/0GO5;" && field.name == "LIZ" && field.type == "Ljava/lang/String;"
            } == true })
            assertTrue(calls(factory).any { it.definingClass == "Lcom/bytedance/ies/ugc/aweme/network/IRetrofitFactory;" && it.name == "LIZ" })
            assertTrue(calls(factory).any { it.definingClass == "LX/061D;" && it.name == "create" })
            val origin = owners.getValue("LX/0GO5;").methods.single { it.name == "<clinit>" }
            assertTrue(strings(origin).contains("https://"))
            assertTrue(origin.implementation!!.instructions.any { it.getReference<FieldReference>()?.definingClass == "LX/035x;" })
            val caller = owners.getValue("LX/1Gni;").methods.single { it.name == "LJIILJJIL" }
            assertTrue(calls(caller).any { it.definingClass == "LX/0GO7;" && it.name == "LIZLLL" })
            assertTrue(calls(caller).any { it.definingClass == "LX/04De;" && it.name == "LJJJJZI" })
        }
    }

    @Test fun `both native adapters offer cancellable HTTP ownership before execute and enqueue`() {
        Fixtures.forEachDeclared { apk ->
            val owners = owners(apk)
            // The execute adapter's cancel handle is LX/07mk; on 48.4.2 (48.3.3's LX/07z7;, 48.3.2's LX/07yR;).
            for ((adapter, operation, handle) in listOf(Triple("LX/07mU;", "execute", "LX/07mk;"), Triple("LX/0AaO;", "enqueue", "LX/0AdZ;"))) {
                val subscribe = owners.getValue(adapter).methods.single { it.name == "LJLIL" }
                val calls = calls(subscribe)
                val before = calls.indexOfFirst { it.definingClass == "LX/03AQ;" && it.name == "onSubscribe" }
                val after = calls.indexOfFirst { it.definingClass == "LX/05u4;" && it.name == operation }
                assertTrue(before >= 0 && after > before)
                val dispose = owners.getValue(handle).methods.single { it.name == "dispose" }
                assertEquals(listOf("LX/05u4;->cancel"), calls(dispose).map { "${it.definingClass}->${it.name}" })
                val isDisposed = owners.getValue(handle).methods.single { it.name == "isDisposed" }
                assertTrue(calls(isDisposed).any { it.definingClass == "LX/05u4;" && it.name == "isCanceled" })
            }
            for (name in listOf("onFailure", "onResponse")) {
                val callback = owners.getValue("LX/0AdZ;").methods.single { it.name == name }
                val methods = calls(callback)
                assertTrue(methods.indexOfFirst { it.name == "isCanceled" } in 0 until methods.indexOfFirst { it.definingClass == "LX/03AQ;" })
            }
        }
    }

    @Test fun `native Send still owns message construction and the ordinary text watcher only updates input state`() {
        Fixtures.forEachDeclared { apk ->
            val owners = owners(apk)
            // 48.1.3's kb3, r82 and qz1, 48.2.1's Na3, o72 and dy1, 48.2.3's Oa3, F72 and sy1,
            // 48.3.2's Rb3, X82 and Oz1, 48.3.3's Rb3, P82 and Fz1, 48.4.2's Gb3, F82 and iz1.
            val send = owners.getValue(DM_COMPOSER).methods.single { it.name == "Gb3" }
            assertTrue(calls(send).any { it.definingClass == DM_ABILITY && it.name == "F82" })
            assertTrue(calls(send).any { it.definingClass == "LX/0MBm;" && it.name == "iz1" })
            // 48.0.2 through 48.3.2 give this composer's text watcher a class of its own (48.1.3's As).
            // 48.3.3's LX/13Ct;, 48.4.2's LX/0flA;.
            val watcher = owners.getValue("LX/0flA;").methods.single { it.name == "afterTextChanged" }
            // 48.2.1's Vs, 48.2.3's Ts, 48.3.2's Gt, 48.3.3's Dt.
            assertTrue(calls(watcher).any { it.definingClass == DM_ASSEM && it.name == "Rt" })
            assertFalse(calls(watcher).any { it.name in setOf("Gb3", "iz1", "gu", "Cb3") })
            // The assembly's send is gu on 48.4.2 (Pt on 48.3.3, Tt on 48.3.2, et on 48.2.1 and 48.2.3, Is on 48.1.3, tr on 48.0.4, rr on 48.0.2, Pq on 47.9.3, Lq on 47.9.2, Cq on 47.9.1); the CharSequence parameter is what pins it.
            val assemblySend = owners.getValue("Lcom/ss/android/ugc/aweme/im/sdk/chat/ui/base/assems/input/sendmsg/SendMessageAssem;").methods.single { it.name == "gu" && it.parameterTypes.map(CharSequence::toString) == listOf("Ljava/lang/CharSequence;") }
            // SendMessageVM's send (48.1.3's hb3, 48.2.1's Ka3, 48.2.3's La3, 48.3.3's Ob3).
            assertTrue(calls(assemblySend).any { it.name == "Cb3" })
            assertFalse(listOf(findDmPreviewTargets(owners::get).viewCreated, findDmPreviewTargets(owners::get).constructor).contains(send))
        }
    }

    @Test fun `duplicate editor stores a changed constructor and a wrong session fail before any hook`() {
        Fixtures.forEachDeclared { apk ->
            val owners = owners(apk)
            val original = findDmPreviewTargets(owners::get)
            val duplicate = MutableMethod(original.viewCreated)
            duplicate.addInstructions(0, "iget-object v1, p0, $DM_ASSEM->LLJJJJJIL:LX/03F9;\niput-object v1, v0, $DM_INPUT->LLJJJJ:Landroid/widget/EditText;")
            rejected { duplicate.dmEditorStore() }
            val input = owners.getValue(DM_INPUT)
            val changed = copy(input, fields = input.fields.filterNot { it.name == "LLJJJJ" })
            rejected { findDmPreviewTargets { if (it == DM_INPUT) changed else owners[it] } }
            val composer = owners.getValue(DM_COMPOSER)
            val wrongConstructor = MutableMethod(original.constructor)
            val sessionStore = wrongConstructor.implementation!!.instructions.indexOfFirst {
                it.getReference<FieldReference>()?.let { field -> field.definingClass == DM_COMPOSER &&
                    field.name == "LLJJJJLIIL" && field.type == DM_SESSION } == true
            }
            assertTrue(sessionStore >= 0)
            wrongConstructor.replaceInstruction(sessionStore, "iput-object p4, p0, $DM_COMPOSER->LLJJJJLIIL:$DM_SESSION")
            val changedComposer = copy(composer, methods = composer.methods.filterNot { it == original.constructor } + wrongConstructor)
            assertEquals(1, changedComposer.methods.count { it.name == "<init>" })
            val changedStore = changedComposer.methods.single { it.name == "<init>" }.implementation!!.instructions.elementAt(sessionStore)
            assertEquals(wrongConstructor.implementation!!.registerCount - 5, (changedStore as com.android.tools.smali.dexlib2.iface.instruction.TwoRegisterInstruction).registerA)
            rejected { findDmPreviewTargets { if (it == DM_COMPOSER) changedComposer else owners[it] } }
            val wrongSession = copy(owners.getValue("LX/0L2U;"), superclass = "Ljava/lang/Object;")
            rejected { findDmPreviewTargets { if (it == wrongSession.type) wrongSession else owners[it] } }
        }
    }

    private fun assertIntact(method: MutableMethod, change: MutableMethod.() -> Unit) {
        val registers = method.implementation!!.registerCount
        val tries = method.implementation!!.tryBlocks.size
        fun signature(method: Method) = method.implementation!!.instructions.filterNot { it.getReference<MethodReference>()?.definingClass == DM_PREVIEW }
            .map { it.opcode to (it.getReference<MethodReference>()?.toString() ?: it.getReference<FieldReference>()?.toString() ?: it.getReference<StringReference>()?.string) }
        val before = signature(method)
        method.change()
        assertEquals(registers, method.implementation!!.registerCount)
        assertEquals(tries, method.implementation!!.tryBlocks.size)
        assertEquals(before, signature(method))
    }

    private fun annotation(annotations: Set<Annotation>, type: String): String =
        ((annotations.single { it.type == type }.elements.single { it.name == "value" }).value as StringEncodedValue).value

    private fun calls(method: Method) = method.implementation!!.instructions.mapNotNull { it.getReference<MethodReference>() }
    private fun strings(method: Method) = method.implementation!!.instructions.mapNotNull { it.getReference<StringReference>()?.string }.toSet()
    private fun rejected(action: () -> Unit) {
        try { action(); fail("Changed native ownership was accepted") } catch (expected: PatchException) {}
    }

    private fun copy(owner: ClassDef, superclass: String? = owner.superclass,
        fields: Iterable<com.android.tools.smali.dexlib2.iface.Field> = owner.fields,
        methods: Iterable<Method> = owner.methods): ClassDef = ImmutableClassDef(owner.type, owner.accessFlags, superclass,
            owner.interfaces, owner.sourceFile, owner.annotations, fields, methods)

    private fun owners(apk: File): Map<String, ClassDef> = cache.getOrPut(apk.canonicalPath) {
        val container = Fixtures.dexContainer(apk)
        val result = mutableMapOf<String, ClassDef>()
        for (entry in container.dexEntryNames) {
            for (owner in container.getEntry(entry)!!.dexFile.classes) result[owner.type] = owner
        }
        result
    }
}

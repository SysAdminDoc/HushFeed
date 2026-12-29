/*
 * Copyright 2026 Hushfeed contributors
 * https://github.com/SysAdminDoc/hushfeed
 */
package app.morphe.patches.tiktok.misc.inbox

import app.morphe.Fixtures
import app.morphe.patcher.util.proxy.mutableTypes.MutableMethod
import app.morphe.takes
import app.morphe.util.getReference
import com.android.tools.smali.dexlib2.Opcode
import com.android.tools.smali.dexlib2.Opcodes
import com.android.tools.smali.dexlib2.iface.ClassDef
import com.android.tools.smali.dexlib2.iface.reference.MethodReference
import com.android.tools.smali.dexlib2.iface.reference.StringReference
import com.android.tools.smali.dexlib2.iface.reference.TypeReference
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class ChatComposerAnchorsTest {
    @Test fun `each role has a single native binding without hooking the Send button or the card`() {
        Fixtures.forEachDeclared { apk ->
            val container = Fixtures.dexContainer(apk, Opcodes.getDefault())
            val names = composerControls.map { it.owner }.toSet() + setOf(
                "LX/0OKQ;", "LX/0aFu;", "Lcom/bytedance/tux/button/TuxButton;", "Lcom/ss/android/ugc/aweme/im/marshal/UiStateViewAssem;",
                "LX/0P0F;",
                "Lcom/ss/android/ugc/aweme/im/sdk/chat/ui/aweme/AwemeCardAssem;", "LX/0feE;",
                "Lcom/by/andInflater/im_layout_dm_reaction_panel;",
            )
            val found = container.dexEntryNames.asSequence()
                .flatMap { container.getEntry(it)!!.dexFile.classes.asSequence() }
                .filter { it.type in names }.associateBy { it.type }
            fun strings(owner: ClassDef) = owner.methods.flatMap { method ->
                method.implementation?.instructions?.toList().orEmpty().mapNotNull { it.getReference<StringReference>()?.string }
            }
            assertTrue(strings(found.getValue("LX/0OKQ;")).containsAll(listOf("camera_btn", "scaling_album_btn",
                "emoji_btn", "voice_record_btn", "scaling_send_btn", "voice_record_delete_btn")))
            val base = found.getValue("Lcom/ss/android/ugc/aweme/im/marshal/UiStateViewAssem;")
            assertTrue(base.methods.any { it.name == "r8" && it.returnType == "Ljava/lang/String;" })
            // 48.3.3 folded the role's key into an R8 lambda group; 48.4.2 gives the base its own lambda.
            val keyLambda = found.getValue("LX/0P0F;")
            assertTrue(keyLambda.fields.any { it.type == base.type })
            val key = keyLambda.methods.single { it.name == "invoke" }
            val keyCode = key.implementation!!.instructions
            assertTrue(keyCode.any { it.getReference<StringReference>()?.string == "TRACK_PERF_KEY" })
            assertTrue(keyCode.any { it.getReference<MethodReference>()?.toString() == "LX/0OKQ;->getKey()Ljava/lang/String;" })
            val effect = found.getValue("LX/0aFu;")
            assertTrue(base.methods.any { ComposerRoleFingerprint.takes(it, base) })
            assertTrue(effect.methods.any { TryEffectButtonFingerprint.takes(it, effect) })
            assertTrue("LX/0VkM;" in effect.interfaces && "try_effect" in strings(effect))
            assertEquals("Lcom/bytedance/tux/input/TuxTextView;", found.getValue("Lcom/bytedance/tux/button/TuxButton;").superclass)
            for (source in listOf("Lcom/ss/android/ugc/aweme/im/sdk/chat/ui/aweme/AwemeCardAssem;", "LX/0feE;")) {
                assertTrue(found.getValue(source).methods.any { method ->
                    val calls = method.implementation?.instructions?.toList().orEmpty().mapNotNull { it.getReference<MethodReference>() }
                    calls.any { it.definingClass == effect.type && it.name == "<init>" } &&
                        calls.any { it.definingClass == "LX/0Ore;" && it.name == "LIZIZ" }
                })
            }
            val tray = composerControls.single { it.callback == "reaction" }
            assertTrue(found.getValue("Lcom/by/andInflater/im_layout_dm_reaction_panel;").methods.any { method ->
                method.implementation?.instructions?.toList().orEmpty().any {
                    it.opcode == Opcode.NEW_INSTANCE && it.getReference<TypeReference>()?.type == tray.owner
                }
            })
            assertEquals(setOf("icon", "camera", "emoji", "voice", "reaction", "effect"),
                composerControls.map { it.callback }.toSet())
            val allClasses by lazy {
                container.dexEntryNames.asSequence()
                    .flatMap { container.getEntry(it)!!.dexFile.classes.asSequence() }.associateBy { it.type }
            }
            for (control in composerControls) {
                val owner = found.getValue(control.owner)
                val stock = owner.methods.single { control.takes(it, owner) }
                val bind = MutableMethod(stock)
                bind.bindComposerControl(control)
                val code = bind.implementation!!.instructions.toList()
                // Every TikTok method the hook adds has to exist on this build, or ART throws
                // NoSuchMethodError the first time the control binds (the 48.3.3 b8() left in the
                // icon hook crashed every DM chat on 48.4.2). Rt calls r8 natively, so finding the
                // name anywhere in the body proved nothing.
                val stockCalls = stock.implementation!!.instructions.mapNotNull { it.getReference<MethodReference>()?.toString() }.toSet()
                for (added in code.mapNotNull { it.getReference<MethodReference>() }) {
                    if (added.definingClass.startsWith("Lapp/morphe/") || added.toString() in stockCalls) continue
                    assertTrue("${control.callback} hook calls $added, which ${apk.name} lacks",
                        declares(allClasses, added))
                }
                assertEquals(control.callback, code.mapNotNull { it.getReference<MethodReference>() }
                    .singleOrNull { it.definingClass == "Lapp/morphe/extension/tiktok/inbox/ChatComposer;" }?.name)
                when (control.callback) {
                    "effect" -> assertTrue(code.any {
                        it.opcode == Opcode.INSTANCE_OF && it.getReference<TypeReference>()?.type == effect.type
                    })
                    "icon" -> {
                        assertEquals(base.type, owner.superclass)
                        assertEquals("${base.type}->r8()Ljava/lang/String;", code.first().getReference<MethodReference>()?.toString())
                    }
                    "reaction" -> assertEquals(Opcode.INVOKE_STATIC_RANGE, code[code.lastIndex - 1].opcode)
                }
            }
        }
    }

    /** Whether [ref]'s class, or a class or interface above it in the APK, declares that method. */
    private fun declares(classes: Map<String, ClassDef>, ref: MethodReference): Boolean {
        val parameters = ref.parameterTypes.map { it.toString() }
        val seen = HashSet<String>()
        val queue = ArrayDeque(listOf(ref.definingClass))
        while (queue.isNotEmpty()) {
            val owner = classes[queue.removeFirst()] ?: continue
            if (!seen.add(owner.type)) continue
            if (owner.methods.any { method ->
                    method.name == ref.name && method.returnType == ref.returnType &&
                        method.parameterTypes.map { it.toString() } == parameters
                }) return true
            owner.superclass?.let(queue::add)
            queue.addAll(owner.interfaces)
        }
        return false
    }
}

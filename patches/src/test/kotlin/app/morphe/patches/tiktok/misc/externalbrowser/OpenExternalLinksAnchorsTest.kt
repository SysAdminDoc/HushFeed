package app.morphe.patches.tiktok.misc.externalbrowser

import app.morphe.Fixtures
import app.morphe.patcher.Fingerprint
import app.morphe.patcher.util.proxy.mutableTypes.MutableMethod
import app.morphe.takes
import app.morphe.util.getReference
import com.android.tools.smali.dexlib2.Opcode
import com.android.tools.smali.dexlib2.Opcodes
import com.android.tools.smali.dexlib2.iface.ClassDef
import com.android.tools.smali.dexlib2.iface.Method
import com.android.tools.smali.dexlib2.iface.instruction.RegisterRangeInstruction
import com.android.tools.smali.dexlib2.iface.reference.MethodReference
import com.android.tools.smali.dexlib2.iface.reference.StringReference
import com.android.tools.smali.dexlib2.iface.reference.TypeReference
import java.io.File
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

private const val EXTENSION = "Lapp/morphe/extension/tiktok/externalbrowser/ExternalBrowserPatch;"
private const val NEWS_ROUTE = "Lcom/ss/android/ugc/aweme/ogc/news/NewsRouterInterceptor;"
private const val IN_APP_BROWSER = "Lcom/ss/android/ugc/aweme/crossplatform/activity/CrossPlatformActivity;"

/**
 * Open external links directly, held to every declared build. A video's news link (#764), a
 * story's article sticker and a link in a chat each open through one method of their own, apart
 * from the profile and story links the patch already took.
 */
class OpenExternalLinksAnchorsTest {
    @Test
    fun `every link opener is one method`() {
        Fixtures.forEachDeclared { apk ->
            val methods = methodsOf(apk).toList()
            listOf(
                SparkThirdRouterOpenFingerprint, StoryLinkSheetFingerprint, SparkActivityOnCreateFingerprint,
                NewsLinkOpenFingerprint, ArticleStickerOpenFingerprint, ChatLinkOpenFingerprint,
            ).forEach { only(apk, it, methods) }
        }
    }

    @Test
    fun `the chip on a video and TikTok's news route share the news link opener`() {
        Fixtures.forEachDeclared { apk ->
            val methods = methodsOf(apk).toList()
            val news = only(apk, NewsLinkOpenFingerprint, methods)
            val callers = methods.filter { (_, method) -> method.calls { it.sameAs(news) } }
            assertTrue(
                "${apk.name}: the news route calls ${callers.map { it.first.type }}",
                callers.any { it.first.type == NEWS_ROUTE && it.second.name == "onInterceptRoute" },
            )
            // The chip hands over the anchor's own link, not an address it has read already.
            assertTrue(
                "${apk.name}: no caller hands over an anchor's link",
                callers.any { (_, method) ->
                    method.calls { it.definingClass.endsWith("/AnchorCommonStruct;") && it.name == "getSchema" }
                },
            )

            // What newsPage repeats: the link's url parameter, decoded once more.
            val reader = news.references().first { it.parameterTypes.map(CharSequence::toString) == listOf("Ljava/lang/String;") }
            val read = methods.single { (_, method) -> reader.sameAs(method) }.second
            assertTrue(
                "${apk.name}: ${read.name} doesn't read url",
                read.instructions().any { it.getReference<StringReference>()?.string == "url" },
            )
            assertTrue(
                "${apk.name}: ${read.name} doesn't decode",
                read.calls { it.definingClass == "Landroid/net/Uri;" && it.name == "decode" },
            )
        }
    }

    @Test
    fun `the article sticker's opener is what TikTok's news route calls`() {
        Fixtures.forEachDeclared { apk ->
            val methods = methodsOf(apk).toList()
            val sticker = only(apk, ArticleStickerOpenFingerprint, methods)
            val owner = methods.first { it.second === sticker }.first
            val route = methods.single { it.first.type == NEWS_ROUTE && it.second.name == "onInterceptRoute" }.second
            assertTrue(
                "${apk.name}: the route doesn't reach ${sticker.definingClass}->${sticker.name}",
                route.calls {
                    it.definingClass in owner.interfaces && it.name == sticker.name &&
                        it.parameterTypes.map(CharSequence::toString) == sticker.parameterTypes.map(CharSequence::toString)
                },
            )
        }
    }

    @Test
    fun `the chat opener is the one that starts TikTok's browser`() {
        Fixtures.forEachDeclared { apk ->
            val chat = only(apk, ChatLinkOpenFingerprint, methodsOf(apk).toList())
            assertTrue(
                "${apk.name}: ${chat.definingClass}->${chat.name} doesn't start $IN_APP_BROWSER",
                chat.instructions().any { it.getReference<TypeReference>()?.type == IN_APP_BROWSER },
            )
        }
    }

    @Test
    fun `each new opener asks Hushfeed first and leaves when the link was opened`() {
        Fixtures.forEachDeclared { apk ->
            val methods = methodsOf(apk).toList()
            listOf(
                Triple(NewsLinkOpenFingerprint, "openNewsLink", "Ljava/lang/String;"),
                Triple(ArticleStickerOpenFingerprint, "openArticleSticker", "Ljava/lang/String;"),
                Triple(ChatLinkOpenFingerprint, "openChatLink", "Ljava/lang/String;Z"),
            ).forEach { (fingerprint, hook, arguments) ->
                val native = only(apk, fingerprint, methods)
                val patched = MutableMethod(native)
                patched.openInBrowserFirst(hook, arguments)
                val code = patched.implementation!!.instructions.toList()
                val call = code[0] as RegisterRangeInstruction
                val called = code[0].getReference<MethodReference>()!!
                assertEquals(EXTENSION, called.definingClass)
                assertEquals(hook, called.name)
                assertEquals("Landroid/content/Context;$arguments", called.parameterTypes.joinToString(""))
                // p0 is the opener itself, so the context is the first register after it.
                val parameters = native.parameterTypes.size + 1
                assertEquals(
                    "${apk.name}: $hook starts at the wrong register",
                    patched.implementation!!.registerCount - parameters + 1, call.startRegister,
                )
                assertEquals(called.parameterTypes.size, call.registerCount)
                assertEquals(
                    listOf(Opcode.INVOKE_STATIC_RANGE, Opcode.MOVE_RESULT, Opcode.IF_EQZ, Opcode.RETURN_VOID),
                    code.take(4).map { it.opcode },
                )
                assertEquals(
                    "${apk.name}: $hook changed TikTok's own code",
                    native.instructions().map { it.opcode }, code.drop(4).map { it.opcode },
                )
            }
        }
    }

    private fun only(apk: File, fingerprint: Fingerprint, methods: List<Pair<ClassDef, Method>>): Method {
        val taken = methods.filter { (classDef, method) -> fingerprint.takes(method, classDef) }
        assertEquals(
            "${apk.name}: ${fingerprint.javaClass.simpleName} took ${taken.map { "${it.first.type}->${it.second.name}" }}",
            1, taken.size,
        )
        return taken.single().second
    }

    private fun Method.instructions() = implementation?.instructions?.toList().orEmpty()
    private fun Method.references() = instructions().mapNotNull { it.getReference<MethodReference>() }
    private fun Method.calls(wanted: (MethodReference) -> Boolean) = references().any(wanted)
    private fun MethodReference.sameAs(method: Method) = definingClass == method.definingClass &&
        name == method.name && returnType == method.returnType &&
        parameterTypes.map(CharSequence::toString) == method.parameterTypes.map(CharSequence::toString)

    private fun methodsOf(apk: File): Sequence<Pair<ClassDef, Method>> {
        val byType = HashMap<String, ClassDef>()
        val container = Fixtures.dexContainer(apk, Opcodes.getDefault())
        for (entry in container.dexEntryNames) {
            for (classDef in container.getEntry(entry)!!.dexFile.classes) byType.putIfAbsent(classDef.type, classDef)
        }
        return byType.values.asSequence().flatMap { classDef -> classDef.methods.asSequence().map { classDef to it } }
    }
}

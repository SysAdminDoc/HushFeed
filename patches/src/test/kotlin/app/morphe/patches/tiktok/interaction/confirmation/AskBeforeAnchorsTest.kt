/*
 * Copyright 2026 Hushfeed contributors
 * https://github.com/SysAdminDoc/hushfeed
 */
package app.morphe.patches.tiktok.interaction.confirmation

import app.morphe.BridgeTypeFlow
import app.morphe.Fixtures
import app.morphe.classesOf
import app.morphe.patcher.Fingerprint
import app.morphe.patcher.util.proxy.mutableTypes.MutableMethod
import app.morphe.takes
import app.morphe.util.getReference
import com.android.tools.smali.dexlib2.AccessFlags
import com.android.tools.smali.dexlib2.Opcode
import com.android.tools.smali.dexlib2.builder.BuilderOffsetInstruction
import com.android.tools.smali.dexlib2.iface.ClassDef
import com.android.tools.smali.dexlib2.iface.Method
import com.android.tools.smali.dexlib2.iface.instruction.OneRegisterInstruction
import com.android.tools.smali.dexlib2.iface.instruction.RegisterRangeInstruction
import com.android.tools.smali.dexlib2.iface.reference.MethodReference
import com.android.tools.smali.dexlib2.iface.reference.TypeReference
import com.android.tools.smali.dexlib2.immutable.ImmutableMethod
import com.android.tools.smali.dexlib2.immutable.ImmutableMethodImplementation
import com.android.tools.smali.dexlib2.immutable.ImmutableMethodParameter
import com.android.tools.smali.dexlib2.immutable.instruction.ImmutableInstruction10x
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * #639, Ask before: where it stops TikTok's Not interested in the share and long press menu and
 * TikTok's unfollow, held to every declared fixture with the patch's own fingerprints and hooks,
 * and the bridges that run the same click again after a Yes.
 */
class AskBeforeAnchorsTest {
    private val user = "Lcom/ss/android/ugc/aweme/profile/model/User;"
    private val obj = "Ljava/lang/Object;"
    private val context = "Landroid/content/Context;"

    private fun ClassDef.ownsKey(value: String) = methods.any { method ->
        val code = method.implementation?.instructions?.toList()
        method.name == "key" && method.parameterTypes.isEmpty() && code?.size == 2 &&
            code[0].opcode == Opcode.CONST_STRING && code[0].getReference<com.android.tools.smali.dexlib2.iface.reference.StringReference>()?.string == value
    }

    private fun takenOn(classes: List<ClassDef>, fingerprint: Fingerprint): List<Pair<ClassDef, Method>> =
        classes.flatMap { classDef -> classDef.methods.filter { fingerprint.takes(it, classDef) }.map { classDef to it } }

    /** The guard at the top: the registers the click came with go over, and a no runs TikTok's body untouched. */
    private fun assertAsksFirst(version: String, native: Method, patched: MutableMethod, hook: String, parameters: List<String>) {
        val stock = native.implementation!!.instructions.toList()
        val after = patched.implementation!!.instructions.toList()
        val call = after[0] as RegisterRangeInstruction
        val target = after[0].getReference<MethodReference>()!!
        assertEquals(ASK_BEFORE, target.definingClass)
        assertEquals(hook, target.name)
        assertEquals(parameters, target.parameterTypes.map(CharSequence::toString))
        assertEquals("Z", target.returnType)
        val count = parameters.size
        assertEquals("$version: the click's own registers go over", native.implementation!!.registerCount - count, call.startRegister)
        assertEquals(count, call.registerCount)
        assertEquals(Opcode.MOVE_RESULT, after[1].opcode)
        assertEquals(Opcode.IF_EQZ, after[2].opcode)
        assertEquals("$version: a no runs TikTok's own body", 4, (after[2] as BuilderOffsetInstruction).target.location.index)
        assertEquals(Opcode.RETURN_VOID, after[3].opcode)
        assertEquals(Opcode.NOP, after[4].opcode)
        assertEquals(stock.map { it.opcode }, after.drop(5).map { it.opcode })
        assertEquals(emptyList<BridgeTypeFlow.Problem>(), BridgeTypeFlow.check(patched))
    }

    /** The extension's empty stand-in, the shape D8 gives a static void method with no body. */
    private fun stub(name: String, parameters: List<String>) = MutableMethod(ImmutableMethod(ASK_BEFORE, name,
        parameters.map { ImmutableMethodParameter(it, null, null) }, "V",
        AccessFlags.PUBLIC.value or AccessFlags.STATIC.value, null, null,
        ImmutableMethodImplementation(parameters.size, listOf(ImmutableInstruction10x(Opcode.RETURN_VOID)), null, null)))

    /** The bridge casts both objects back and calls the very method the hook stopped, on the same three values. */
    private fun assertRunsAgain(version: String, bridge: MutableMethod, native: Method, receiver: String, second: String) {
        val code = bridge.implementation!!.instructions.toList()
        assertEquals(listOf(Opcode.CHECK_CAST, Opcode.CHECK_CAST, Opcode.INVOKE_VIRTUAL, Opcode.RETURN_VOID, Opcode.RETURN_VOID),
            code.map { it.opcode })
        assertEquals(0, (code[0] as OneRegisterInstruction).registerA)
        assertEquals(receiver, code[0].getReference<TypeReference>()!!.type)
        assertEquals(1, (code[1] as OneRegisterInstruction).registerA)
        assertEquals(second, code[1].getReference<TypeReference>()!!.type)
        val called = code[2].getReference<MethodReference>()!!
        assertEquals("$version: the bridge calls the stopped click", native.definingClass, called.definingClass)
        assertEquals(native.name, called.name)
        assertEquals(native.parameterTypes.map(CharSequence::toString), called.parameterTypes.map(CharSequence::toString))
        assertEquals(native.returnType, called.returnType)
        assertEquals(emptyList<BridgeTypeFlow.Problem>(), BridgeTypeFlow.check(bridge))
    }

    @Test
    fun `TikTok's Not interested in the share menu asks first and a Yes runs the same click`() {
        Fixtures.forEachDeclared { apk ->
            val version = Fixtures.versionOf(apk)
            val classes = classesOf(apk)
            val taken = takenOn(classes, DislikeShareClickFingerprint)
            assertEquals("$version: Not interested clicks taken ${taken.map { "${it.first.type}->${it.second.name}" }}", 1, taken.size)
            val (action, native) = taken.single()
            // TikTok has more than one dislike action; only the one holding a video is the menu's.
            assertTrue("$version: one dislike action is all there is", classes.count { it.ownsKey("dislike") } > 1)
            assertTrue("$version: the taken action holds its video", action.isVideoDislikeAction())

            assertAsksFirst(version, native, MutableMethod(native).apply { askBeforeNotInterested("Confirm feed interactions") },
                "holdNotInterested", listOf(obj, obj, context))
            val bridge = stub("runNotInterested", listOf(obj, obj, context)).apply { fillNotInterestedBridge(native) }
            assertRunsAgain(version, bridge, native, action.type, BASE_SHARE_PACKAGE)
        }
    }

    @Test
    fun `TikTok's follow button request asks first and a Yes sends the same request`() {
        Fixtures.forEachDeclared { apk ->
            val version = Fixtures.versionOf(apk)
            val classes = classesOf(apk)
            val taken = takenOn(classes, RelationRequestFingerprint)
            assertEquals("$version: follow requests taken ${taken.map { "${it.first.type}->${it.second.name}" }}", 1, taken.size)
            val (delegate, native) = taken.single()
            // The extension tells an unfollow by the account's status, read off the one User the
            // button's logic holds, and the request reads that status itself before it changes it.
            assertEquals("$version: the button's logic holds one account",
                1, delegate.fields.count { it.type == user && !AccessFlags.STATIC.isSet(it.accessFlags) })
            assertTrue("$version: the request reads the account's follow status",
                native.implementation!!.instructions.any {
                    it.getReference<MethodReference>()?.let { called ->
                        called.definingClass == user && called.name == "getFollowStatus"
                    } == true
                })
            // No subclass on the build answers the request with a method of its own.
            val subclasses = classes.filter { it.superclass == RELATION_VIEW_DELEGATE }
            assertTrue("$version: the button's logic has a subclass", subclasses.isNotEmpty())
            subclasses.forEach { subclass ->
                assertTrue("$version: ${subclass.type} answers the request itself", subclass.methods.none {
                    it.name == native.name && it.parameterTypes.map(CharSequence::toString) == native.parameterTypes.map(CharSequence::toString)
                })
            }

            assertAsksFirst(version, native, MutableMethod(native).apply { askBeforeUnfollow("Confirm feed interactions") },
                "holdUnfollow", listOf(obj, obj, "I"))
            val bridge = stub("runUnfollow", listOf(obj, obj, "Z")).apply { fillUnfollowBridge(native) }
            assertRunsAgain(version, bridge, native, RELATION_VIEW_DELEGATE, "Lkotlin/jvm/functions/Function2;")
        }
    }

    /**
     * #639: a profile's Following button opens TikTok's sheet, and its Unfollow row unfollowed at
     * once. The row, TikTok's own confirm sheets and the button's tap all send the profile Follow
     * button's request, which isn't the follow button logic above.
     */
    @Test
    fun `a profile's Follow button request asks first and a Yes sends the same request`() {
        Fixtures.forEachDeclared { apk ->
            val version = Fixtures.versionOf(apk)
            val classes = classesOf(apk)
            val taken = takenOn(classes, ProfileFollowRequestFingerprint)
            assertEquals("$version: profile follow requests taken ${taken.map { "${it.first.type}->${it.second.name}" }}", 1, taken.size)
            val (button, native) = taken.single()
            val calls = native.implementation!!.instructions.mapNotNull { it.getReference<MethodReference>() }
            // The request reads the account's status itself, and sends both statuses to the view model.
            assertTrue("$version: the request reads the account's follow status",
                calls.any { it.definingClass == user && it.name == "getFollowStatus" })
            assertTrue("$version: the request goes to the profile's follow view model",
                calls.any { it.definingClass == "Lcom/ss/android/ugc/profile/business/ur/follow/UserProfileFollowVM;" })
            // One whole method, never a merged dispatch a return at its top would stop more of.
            assertTrue("$version: the request dispatches on a switch", native.implementation!!.instructions.none {
                it.opcode == Opcode.PACKED_SWITCH || it.opcode == Opcode.SPARSE_SWITCH
            })
            // The sheet's Unfollow row reaches the request through the profile's ability.
            assertTrue("$version: the button is the profile's social interaction ability",
                button.interfaces.any { it.endsWith("/ICTASocialInteractionAbility;") })
            // The extension reads the account through the button's one getter of TikTok's User.
            assertEquals("$version: the button has one account getter", 1, button.methods.count {
                it.returnType == user && it.parameterTypes.isEmpty() && !AccessFlags.STATIC.isSet(it.accessFlags)
            })
            assertTrue("$version: the button holds no account of its own",
                button.fields.none { it.type == user && !AccessFlags.STATIC.isSet(it.accessFlags) })

            assertAsksFirst(version, native, MutableMethod(native).apply { askBeforeProfileUnfollow("Confirm feed interactions") },
                "holdProfileUnfollow", listOf(obj, "I"))
            val bridge = stub("runProfileUnfollow", listOf(obj, "I")).apply { fillProfileUnfollowBridge(native) }
            val code = bridge.implementation!!.instructions.toList()
            assertEquals(listOf(Opcode.CHECK_CAST, Opcode.INVOKE_VIRTUAL, Opcode.RETURN_VOID, Opcode.RETURN_VOID),
                code.map { it.opcode })
            assertEquals(button.type, code[0].getReference<TypeReference>()!!.type)
            val called = code[1].getReference<MethodReference>()!!
            assertEquals("$version: the bridge calls the stopped request", native.definingClass, called.definingClass)
            assertEquals(native.name, called.name)
            assertEquals(listOf("I"), called.parameterTypes.map(CharSequence::toString))
            assertEquals("V", called.returnType)
            assertEquals(emptyList<BridgeTypeFlow.Problem>(), BridgeTypeFlow.check(bridge))
        }
    }
}

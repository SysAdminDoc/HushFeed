/*
 * Copyright 2026 Hushfeed contributors
 * https://github.com/SysAdminDoc/hushfeed
 */
package app.morphe.patches.tiktok.misc.commenttools

import app.morphe.Fixtures
import app.morphe.patcher.Fingerprint
import app.morphe.patcher.util.proxy.mutableTypes.MutableMethod
import app.morphe.takes
import app.morphe.util.getReference
import com.android.tools.smali.dexlib2.AccessFlags
import com.android.tools.smali.dexlib2.Opcode
import com.android.tools.smali.dexlib2.Opcodes
import com.android.tools.smali.dexlib2.iface.ClassDef
import com.android.tools.smali.dexlib2.iface.Method
import com.android.tools.smali.dexlib2.iface.instruction.NarrowLiteralInstruction
import com.android.tools.smali.dexlib2.iface.instruction.OffsetInstruction
import com.android.tools.smali.dexlib2.iface.reference.FieldReference
import com.android.tools.smali.dexlib2.iface.reference.MethodReference
import com.android.tools.smali.dexlib2.iface.reference.StringReference
import com.android.tools.smali.dexlib2.iface.reference.TypeReference
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

private const val SHARE_EXT_SERVICE = "Lcom/ss/android/ugc/aweme/share/ShareExtServiceImpl;"
private const val SHARE_INFO_KT = "Lcom/ss/android/ugc/aweme/comment/model/CommentShareInfoKt;"
private const val BASE_COMMENT_CELL = "Lcom/ss/android/ugc/aweme/commentv2/commentlist/powercell/BaseCommentCell;"
private const val SHARE_BUTTON_GATE = "comment_share_expose_revamp"
private const val COMMENT_MENU_VM = "Lcom/ss/android/ugc/aweme/commentv2/commentlist/viewmodel/CommentActionMenuVM;"
private const val COMMENT_MENU = "Lcom/ss/android/ugc/aweme/comment/longpresspanel/ui/CommentLongPressFragment;"
private const val COMMENT_POPOVER =
    "Lcom/ss/android/ugc/aweme/comment/longpresspanel/ui/CommentGenreLongPressDialogFragment;"
private const val SHARE_CHECK_VIDEO = "Lcom/ss/android/ugc/aweme/feed/model/Aweme;"
private const val LONG_PRESS_REPOSITORY =
    "Lcom/ss/android/ugc/aweme/comment/longpresspanel/repo/CommentLongPressRepository;"

/**
 * Share any comment (#481) answers 0 from a comment's two share blocks: the reason it can't go
 * to a chat, and its share ACL's code. Held to every declared build: each getter is a plain field
 * read, only TikTok's share checks ask them, a chat share is still refused for a comment whose
 * status rules it out, and the shared link is built on the phone from the video's link.
 */
class ShareAnyCommentAnchorsTest {
    @Test
    fun `both share blocks are plain getters and the guard answers 0 in front of each`() {
        Fixtures.forEachDeclared { apk ->
            val version = Fixtures.versionOf(apk)
            val build = Build(apk)
            for ((fingerprint, field) in listOf(
                CommentDmShareBlockFingerprint to "disableShareToDmReason",
                CommentShareAclCodeFingerprint to "code",
            )) {
                val taken = build.methods.filter { (classDef, method) -> fingerprint.takes(method, classDef) }.toList()
                assertEquals("$version: ${fingerprint.javaClass.simpleName}", 1, taken.size)
                val getter = taken.single().second
                val stock = getter.implementation!!.instructions.toList()
                assertEquals("$version: $field getter", listOf(Opcode.IGET, Opcode.RETURN), stock.map { it.opcode })
                assertEquals("$version: $field getter's field", field, stock[0].getReference<FieldReference>()!!.name)

                val patched = MutableMethod(getter)
                patched.answerShareable()
                val after = patched.implementation!!.instructions.toList()
                assertEquals(
                    "$version: the guard on $field",
                    listOf(
                        Opcode.INVOKE_STATIC, Opcode.MOVE_RESULT, Opcode.IF_EQZ, Opcode.CONST_4, Opcode.RETURN,
                        Opcode.NOP, Opcode.IGET, Opcode.RETURN,
                    ),
                    after.map { it.opcode },
                )
                val asked = after[0].getReference<MethodReference>()!!
                assertEquals(SHARE_ANY_COMMENT_CLASS_DESCRIPTOR, asked.definingClass)
                assertEquals("allow", asked.name)
            }
        }
    }

    @Test
    fun `only TikTok's share checks ask the blocks, and the chat check rules out a comment's status first`() {
        Fixtures.forEachDeclared { apk ->
            val version = Fixtures.versionOf(apk)
            val build = Build(apk)
            val dmAskers = build.callers(SHARE_BLOCK_COMMENT, "getDisableShareToDmReason")
            assertEquals("$version: chat share askers ${dmAskers.map { it.second.name }}", 1, dmAskers.size)
            val dmCheck = dmAskers.single().second.implementation!!.instructions.toList()
            val statusAt = dmCheck.indexOfFirst { it.getReference<MethodReference>()?.name == "getStatus" }
            val blockAt = dmCheck.indexOfFirst { it.getReference<MethodReference>()?.name == "getDisableShareToDmReason" }
            assertTrue("$version: the chat check reads the comment's status before its block", statusAt in 0 until blockAt)
            assertTrue(
                "$version: the chat check is still TikTok's long_press_to_share_comment gate",
                dmCheck.any { it.getReference<StringReference>()?.string == "long_press_to_share_comment" },
            )

            val aclAskers = build.callers(SHARE_BLOCK_ACL, "getCode")
            assertEquals("$version: ACL askers ${aclAskers.map { "${it.first.type}->${it.second.name}" }}", 2, aclAskers.size)
            assertTrue(
                "$version: TikTok's comment share check asks the ACL",
                aclAskers.any { (classDef, method) ->
                    classDef.type == SHARE_EXT_SERVICE && method.returnType == "Z" &&
                        method.parameterTypes.map(CharSequence::toString) == listOf(SHARE_BLOCK_COMMENT)
                },
            )
            assertTrue(
                "$version: the long-press share step asks the ACL of the info it fetched",
                aclAskers.any { (_, method) ->
                    method.implementation!!.instructions.any {
                        it.getReference<StringReference>()?.string == "comment_external_share_disable"
                    }
                },
            )
        }
    }

    @Test
    fun `a comment without share details gets them before TikTok reads its link or checks its ACL`() {
        // #872: the ACL check gives up on a comment with no details, and details without an ACL.
        Fixtures.forEachDeclared { apk ->
            val version = Fixtures.versionOf(apk)
            val build = Build(apk)
            fun one(fingerprint: Fingerprint) = build.methods
                .filter { (classDef, method) -> fingerprint.takes(method, classDef) }.toList()
                .also { assertEquals("$version: ${fingerprint.javaClass.simpleName} ${it.map { m -> m.second.name }}", 1, it.size) }
                .single()
            val (checkClass, check) = one(CommentChatShareCheckFingerprint)
            val panel = one(CommentSharePanelFingerprint).second
            for ((method, hook) in listOf(check to "beforeShareCheck", panel to "beforeSharePanel")) {
                val patched = MutableMethod(method)
                patched.fillShareDetails(hook)
                val first = patched.implementation!!.instructions.first()
                assertEquals("$version: $hook", Opcode.INVOKE_STATIC_RANGE, first.opcode)
                assertEquals(hook, first.getReference<MethodReference>()!!.name)
            }
            // The full menu asks the chat check before the ACL check.
            val menu = build.byType.getValue(LONG_PRESS_REPOSITORY).methods.single { method ->
                method.returnType == "Ljava/util/List;" && method.implementation?.instructions?.any {
                    it.getReference<MethodReference>()?.let { ref -> ref.definingClass == checkClass.type && ref.name == check.name } == true
                } == true
            }.implementation!!.instructions.toList()
            val chatAt = menu.indexOfFirst {
                it.getReference<MethodReference>()?.let { ref -> ref.definingClass == checkClass.type && ref.name == check.name } == true
            }
            val aclAt = menu.indexOfFirst {
                it.getReference<MethodReference>()?.let { ref ->
                    ref.returnType == "Z" && ref.definingClass.endsWith("/ShareExtService;") &&
                        ref.parameterTypes.map(CharSequence::toString) == listOf(SHARE_BLOCK_COMMENT)
                } == true
            }
            assertTrue("$version: chat check at $chatAt, ACL check at $aclAt", chatAt in 0 until aclAt)

            // What the extension reaches by name.
            val info = build.byType.getValue("Lcom/ss/android/ugc/aweme/comment/model/CommentShareInfo;")
            val acl = build.byType.getValue(SHARE_BLOCK_ACL)
            for (type in listOf(info, acl)) {
                assertTrue(
                    "$version: ${type.type} can be made empty",
                    type.methods.any { it.name == "<init>" && it.parameterTypes.isEmpty() && AccessFlags.PUBLIC.isSet(it.accessFlags) },
                )
            }
            fun setter(owner: ClassDef, name: String, value: String) = assertTrue(
                "$version: ${owner.type}->$name",
                owner.methods.any { it.name == name && it.parameterTypes.map(CharSequence::toString) == listOf(value) },
            )
            setter(info, "setAcl", SHARE_BLOCK_ACL)
            setter(build.byType.getValue(SHARE_BLOCK_COMMENT), "setShareInfo", info.type)
            assertTrue(
                "$version: TikTok's own writer of the link",
                build.byType.getValue(SHARE_INFO_KT).methods.any {
                    it.name == "updateShareInfo" &&
                        it.parameterTypes.map(CharSequence::toString) == listOf(SHARE_BLOCK_COMMENT, SHARE_CHECK_VIDEO)
                },
            )
        }
    }

    @Test
    fun `past its gate the chat check refuses only an under-16 account, a story and the comment's own state`() {
        // #667: with the gate answered 1 and the block answered 0, these are all that stand
        // between a comment and its send to chat row (48.4.2 `LX/11g3;->LIZ`: Under16Feature,
        // the story check `LX/08Iu;->LJJIFFI`, the gate twice, getStatus and the block). A build
        // that adds another yes/no or number ask to the check shows up here by name.
        Fixtures.forEachDeclared { apk ->
            val version = Fixtures.versionOf(apk)
            val build = Build(apk)
            val dmCheck = build.callers(SHARE_BLOCK_COMMENT, "getDisableShareToDmReason").single().second
            val asks = dmCheck.implementation!!.instructions.mapNotNull { it.getReference<MethodReference>() }
                .filter { it.returnType == "Z" || it.returnType == "I" }
            val named = asks.map { "${it.definingClass}->${it.name}" }
            val under16 = asks.count { it.returnType == "Z" && it.definingClass.endsWith("/Under16Feature;") }
            val video = asks.count {
                it.returnType == "Z" && it.parameterTypes.map(CharSequence::toString) == listOf(SHARE_CHECK_VIDEO)
            }
            val gate = asks.count { it.returnType == "I" && "Ljava/lang/String;" in it.parameterTypes.map(CharSequence::toString) }
            val comment = asks.filter { it.definingClass == SHARE_BLOCK_COMMENT }.map { it.name }
            assertEquals("$version: under-16 asks in $named", 1, under16)
            assertEquals("$version: asks about the video in $named", 1, video)
            assertTrue("$version: the gate is read by its key in $named", gate >= 1)
            assertEquals("$version: asks of the comment", listOf("getStatus", "getDisableShareToDmReason"), comment)
            assertEquals("$version: every ask is one of those: $named", asks.size, under16 + video + gate + comment.size)
        }
    }

    @Test
    fun `the share button under a comment shows only behind TikTok's comment_share_expose_revamp gate`() {
        Fixtures.forEachDeclared { apk ->
            val version = Fixtures.versionOf(apk)
            val build = Build(apk)
            // The static yes/no getters TikTok asks the gate through (D#632: an account left at 0
            // has no share button, so Share any comment answers 1 for it).
            val gates = build.methods.filter { (_, method) ->
                method.returnType == "Z" && method.parameterTypes.isEmpty() &&
                    method.implementation?.instructions?.any {
                        it.getReference<StringReference>()?.string == SHARE_BUTTON_GATE
                    } == true
            }.map { (classDef, method) -> classDef.type to method.name }.toSet()
            assertTrue("$version: a getter reads $SHARE_BUTTON_GATE", gates.isNotEmpty())

            val binds = build.byType.getValue(BASE_COMMENT_CELL).methods.filter { method ->
                method.implementation?.instructions?.any {
                    it.getReference<MethodReference>()?.name == "setOnExposeShareClick"
                } == true
            }
            assertTrue("$version: the comment cell sets its share button's tap", binds.isNotEmpty())
            for (bind in binds) {
                val code = bind.implementation!!.instructions.toList()
                val setAt = code.indexOfFirst { it.getReference<MethodReference>()?.name == "setOnExposeShareClick" }
                val gateAt = code.indexOfFirst { instruction ->
                    instruction.getReference<MethodReference>()?.let { (it.definingClass to it.name) in gates } == true
                }
                assertTrue("$version: ${bind.name} asks the gate before the share button's tap", gateAt in 0 until setAt)
            }
        }
    }

    /**
     * #667: the box beside a comment's heart is one control. Behind comment_share_expose_revamp at
     * 1 or more its tap shares, and the long-press panel gets a Dislike row in exchange (48.4.2
     * `CommentLongPressRepository.LIZJ` builds it only then), so Share any comment's 1 puts Share
     * back without taking Dislike away. Below 1 the same tap dislikes and the panel has no row.
     */
    @Test
    fun `behind the share gate the box beside the heart shares and Dislike moves to the long-press panel`() {
        Fixtures.forEachDeclared { apk ->
            val version = Fixtures.versionOf(apk)
            val build = Build(apk)
            // The getter that says yes from 1 up, not the one that asks for 3 (the long-press popover).
            val fromOne = build.methods.filter { (_, method) ->
                method.returnType == "Z" && method.parameterTypes.isEmpty() &&
                    method.implementation?.instructions?.let { code ->
                        code.any { it.getReference<StringReference>()?.string == SHARE_BUTTON_GATE } &&
                            code.any { it.opcode == Opcode.IF_LT || it.opcode == Opcode.IF_GE }
                    } == true
            }.map { (classDef, method) -> classDef.type to method.name }.toSet()
            assertEquals("$version: the gate's from-1 getters $fromOne", 1, fromOne.size)
            fun asksGate(instruction: com.android.tools.smali.dexlib2.iface.instruction.Instruction) =
                instruction.getReference<MethodReference>()?.let { (it.definingClass to it.name) in fromOne } == true

            // Its static init lists "dislike" among the rows' keys too; the builder is the one with code past that.
            val rows = build.byType.getValue(LONG_PRESS_REPOSITORY).methods.filter { method ->
                method.name != "<clinit>" &&
                    method.implementation?.instructions?.any { it.getReference<StringReference>()?.string == "dislike" } == true
            }
            assertEquals("$version: long-press Dislike row builders ${rows.map { it.name }}", 1, rows.size)
            val row = rows.single().implementation!!.instructions.toList()
            val rowGate = row.indexOfFirst(::asksGate)
            val rowKey = row.indexOfFirst { it.getReference<StringReference>()?.string == "dislike" }
            assertTrue("$version: the Dislike row is built only behind the gate", rowGate in 0 until rowKey)
            assertTrue(
                "$version: the row builder gives up without the gate",
                row.subList(rowGate, rowKey).any { it.opcode == Opcode.RETURN_OBJECT },
            )

            val touches = build.methods.filter { (_, method) ->
                // R8 files a grouped listener's handler under its case number (48.4.2's onTouch$7).
                (method.name == "onTouch" || method.name.startsWith("onTouch\$")) && method.implementation?.instructions?.any {
                    it.getReference<MethodReference>()?.name == "getOnExposeShareClick"
                } == true
            }.toList()
            assertEquals("$version: touch handlers that share from the box", 1, touches.size)
            val touch = touches.single().second.implementation!!.instructions.toList()
            val touchGate = touch.indexOfFirst(::asksGate)
            val share = touch.indexOfFirst { it.getReference<MethodReference>()?.name == "getOnExposeShareClick" }
            assertTrue("$version: the box shares only behind the gate", touchGate in 0 until share)
        }
    }

    /**
     * #667: Send to is a row of the full long-press menu, built only past the chat check. With the
     * share gate at exactly 3 the hold fills a small popover and returns before that menu (48.4.2
     * `CommentActionMenuVM.Kb3`), so Hold a comment to share answers 2 for 3.
     */
    @Test
    fun `Send to is in the full long-press menu, and the share gate at 3 leaves for the popover before it`() {
        Fixtures.forEachDeclared { apk ->
            val version = Fixtures.versionOf(apk)
            val build = Build(apk)
            val (checkClass, chatCheck) = build.callers(SHARE_BLOCK_COMMENT, "getDisableShareToDmReason").single()
            val menus = build.byType.getValue(LONG_PRESS_REPOSITORY).methods.filter { method ->
                method.returnType == "Ljava/util/List;" && method.implementation?.instructions?.any { instruction ->
                    instruction.getReference<MethodReference>()
                        ?.let { it.definingClass == checkClass.type && it.name == chatCheck.name } == true
                } == true
            }
            assertEquals("$version: menu builders past the chat check ${menus.map { it.name }}", 1, menus.size)

            val atThree = build.methods.filter { (_, method) ->
                method.returnType == "Z" && method.parameterTypes.isEmpty() &&
                    method.implementation?.instructions?.let { code ->
                        code.any { it.getReference<StringReference>()?.string == SHARE_BUTTON_GATE } &&
                            code.any { (it as? NarrowLiteralInstruction)?.narrowLiteral == 3 } &&
                            code.any { it.opcode == Opcode.IF_NE || it.opcode == Opcode.IF_EQ }
                    } == true
            }.map { (classDef, method) -> classDef.type to method.name }.toSet()
            assertEquals("$version: the gate's exactly-3 getters $atThree", 1, atThree.size)

            val opens = build.byType.getValue(COMMENT_MENU_VM).methods.filter { method ->
                method.implementation?.instructions?.any {
                    it.opcode == Opcode.NEW_INSTANCE && it.getReference<TypeReference>()?.type == COMMENT_MENU
                } == true
            }
            assertEquals("$version: methods that open the full menu ${opens.map { it.name }}", 1, opens.size)
            val code = opens.single().implementation!!.instructions.toList()
            val offsets = code.runningFold(0) { at, instruction -> at + instruction.codeUnits }
            val asked = code.indexOfFirst { instruction ->
                instruction.getReference<MethodReference>()?.let { (it.definingClass to it.name) in atThree } == true
            }
            assertTrue("$version: the hold asks for 3", asked >= 0)
            assertEquals("$version: and leaves when it isn't", Opcode.IF_EQZ, code[asked + 2].opcode)
            // The popover's own path when nothing it needs is missing: each check falls through and
            // each jump is taken, up to the return. 48.4.2 lays the popover's showing out after
            // other branches, so the path jumps rather than running straight down.
            val popover = mutableListOf<com.android.tools.smali.dexlib2.iface.instruction.Instruction>()
            var at = asked + 3
            while (popover.size < code.size && code[at].opcode != Opcode.RETURN_VOID) {
                val instruction = code[at]
                popover += instruction
                at = if (instruction.opcode == Opcode.GOTO || instruction.opcode == Opcode.GOTO_16 || instruction.opcode == Opcode.GOTO_32) {
                    offsets.indexOf(offsets[at] + (instruction as OffsetInstruction).codeOffset)
                } else {
                    at + 1
                }
            }
            assertEquals("$version: and that's the end of the hold", Opcode.RETURN_VOID, code[at].opcode)
            assertTrue(
                "$version: at 3 the popover is filled",
                popover.any { it.getReference<FieldReference>()?.definingClass == COMMENT_POPOVER },
            )
            assertTrue(
                "$version: the full menu isn't opened there",
                popover.none { it.getReference<TypeReference>()?.type == COMMENT_MENU },
            )
        }
    }

    @Test
    fun `the shared link is the video's own link with the comment's id, built on the phone`() {
        Fixtures.forEachDeclared { apk ->
            val version = Fixtures.versionOf(apk)
            val build = Build(apk)
            val update = build.byType.getValue(SHARE_INFO_KT).methods.single { it.name == "updateShareInfo" }
            val code = update.implementation!!.instructions.toList()
            assertTrue(
                "$version: the link starts from the video's share link",
                code.any { it.getReference<MethodReference>()?.name == "getShareUrl" },
            )
            assertTrue(
                "$version: the comment's id goes on the link",
                code.any { it.getReference<StringReference>()?.string == "share_comment_id" },
            )
            assertTrue(
                "$version: the comment's share info takes the link",
                code.any { it.getReference<MethodReference>()?.name?.startsWith("setUrl") == true },
            )
        }
    }

    /** One fixture's classes by type; methods are walked on each ask, never held. */
    private class Build(apk: java.io.File) {
        val byType = HashMap<String, ClassDef>()

        init {
            val container = Fixtures.dexContainer(apk, Opcodes.getDefault())
            for (entry in container.dexEntryNames) {
                for (classDef in container.getEntry(entry)!!.dexFile.classes) byType.putIfAbsent(classDef.type, classDef)
            }
        }

        val methods: Sequence<Pair<ClassDef, Method>>
            get() = byType.values.asSequence().flatMap { classDef -> classDef.methods.asSequence().map { classDef to it } }

        /** Methods outside the getter's own class that call it. */
        fun callers(owner: String, name: String): List<Pair<ClassDef, Method>> = methods.filter { (classDef, method) ->
            classDef.type != owner && method.implementation?.instructions?.any { instruction ->
                instruction.getReference<MethodReference>()?.let { it.definingClass == owner && it.name == name } == true
            } == true
        }.toList()
    }
}

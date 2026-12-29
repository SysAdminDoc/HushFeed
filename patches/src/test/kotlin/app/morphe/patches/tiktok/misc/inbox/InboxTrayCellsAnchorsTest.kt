/*
 * Copyright 2026 Hushfeed contributors
 * https://github.com/SysAdminDoc/hushfeed
 */
package app.morphe.patches.tiktok.misc.inbox

import app.morphe.BridgeTypeFlow
import app.morphe.Fixtures
import app.morphe.patcher.Fingerprint
import app.morphe.patcher.util.proxy.mutableTypes.MutableMethod
import app.morphe.takes
import app.morphe.util.getReference
import com.android.tools.smali.dexlib2.AccessFlags
import com.android.tools.smali.dexlib2.Opcode
import com.android.tools.smali.dexlib2.Opcodes
import com.android.tools.smali.dexlib2.builder.BuilderOffsetInstruction
import com.android.tools.smali.dexlib2.iface.ClassDef
import com.android.tools.smali.dexlib2.iface.instruction.FiveRegisterInstruction
import com.android.tools.smali.dexlib2.iface.instruction.NarrowLiteralInstruction
import com.android.tools.smali.dexlib2.iface.instruction.OneRegisterInstruction
import com.android.tools.smali.dexlib2.iface.instruction.RegisterRangeInstruction
import com.android.tools.smali.dexlib2.iface.instruction.TwoRegisterInstruction
import com.android.tools.smali.dexlib2.iface.reference.MethodReference
import com.android.tools.smali.dexlib2.iface.reference.StringReference
import com.android.tools.smali.dexlib2.iface.reference.TypeReference
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test

private const val FILTER = "Lapp/morphe/extension/tiktok/inbox/InboxFilter;"

/**
 * What the stories tray switches of #449 hook, held to each declared build: the binds of the
 * tray's two LIVE cells, its Widget cell and its Thoughts cell. Each cell goes to the extension before TikTok binds
 * it, the LIVE ones with the item, and TikTok's own bind follows untouched.
 */
class InboxTrayCellsAnchorsTest {
    private val liveCells = listOf(
        INBOX_LIVE_CELL to InboxLiveBindFingerprint,
        INBOX_LIVE_DOUBLE_CELL to InboxLiveDoubleBindFingerprint,
    )
    /** The tray cells that go over without their item. */
    private val singleCells = listOf(
        WIDGET_GUIDE_CELL to StoryWidgetGuideBindFingerprint,
        THOUGHT_INBOX_CELL to ThoughtInboxBindFingerprint,
    )

    @Test
    fun `each declared build has the tray's cells and each fingerprint takes exactly its bind`() {
        Fixtures.forEachDeclared { apk ->
            val version = Fixtures.versionOf(apk)
            val classes = classesOf(apk)
            for ((type, fingerprint) in liveCells + singleCells) {
                val bind = bindOf(version, classes, type, fingerprint)
                assertFalse("$version: $type's bind is static", AccessFlags.STATIC.isSet(bind.accessFlags))
                assertEquals("$version: $type", 1, bind.parameterTypes.size)
            }
        }
    }

    @Test
    fun `the item each LIVE cell binds answers isUnfollow`() {
        Fixtures.forEachDeclared { apk ->
            val version = Fixtures.versionOf(apk)
            val classes = classesOf(apk)
            for ((type, fingerprint) in liveCells) {
                val bind = bindOf(version, classes, type, fingerprint)
                val cast = bind.implementation!!.instructions.first { it.opcode == Opcode.CHECK_CAST }
                val itemType = cast.getReference<TypeReference>()!!.type
                var current: ClassDef? = classes[itemType]
                var answers = false
                while (current != null && !answers) {
                    answers = current.methods.any {
                        it.name == "isUnfollow" && it.returnType == "Z" && it.parameterTypes.isEmpty() &&
                            !AccessFlags.STATIC.isSet(it.accessFlags)
                    }
                    current = current.superclass?.let(classes::get)
                }
                assertTrue("$version: $type binds $itemType, which has no isUnfollow()", answers)
            }
        }
    }

    @Test
    fun `each cell goes to the extension first and its bind keeps its body`() {
        Fixtures.forEachDeclared { apk ->
            val version = Fixtures.versionOf(apk)
            val classes = classesOf(apk)
            for ((type, fingerprint) in liveCells) {
                val native = bindOf(version, classes, type, fingerprint)
                val (first, body) = hooked(native) { reportInboxLiveBind("Hide inbox items") }
                val call = first.getReference<MethodReference>()!!
                assertEquals(FILTER, call.definingClass)
                assertEquals("onLiveCellBound", call.name)
                assertEquals(
                    listOf("Ljava/lang/Object;", "Ljava/lang/Object;"),
                    call.parameterTypes.map(CharSequence::toString),
                )
                val registers = first as FiveRegisterInstruction
                assertEquals("$version: $type hands over the cell and the item", 2, registers.registerCount)
                assertEquals(body.registerCount - 2, registers.registerC)
                assertEquals(body.registerCount - 1, registers.registerD)
            }
            val native = bindOf(version, classes, WIDGET_GUIDE_CELL, StoryWidgetGuideBindFingerprint)
            val (first, body) = hooked(native) { reportWidgetGuideBind("Hide inbox items") }
            val call = first.getReference<MethodReference>()!!
            assertEquals(FILTER, call.definingClass)
            assertEquals("onWidgetGuideBound", call.name)
            assertEquals(listOf("Ljava/lang/Object;"), call.parameterTypes.map(CharSequence::toString))
            assertEquals(1, (first as FiveRegisterInstruction).registerCount)
            assertEquals(body.registerCount - 2, first.registerC)
        }
    }

    /**
     * #449: a Thoughts circle in the Inbox tray goes to the extension before TikTok binds it. Its
     * bind has a frame too big for a plain call to name the cell, so the cell is first copied into
     * a local, which nothing holds yet at the top of the method.
     */
    @Test
    fun `the Thoughts cell goes to the extension first and its bind keeps its body`() {
        Fixtures.forEachDeclared { apk ->
            val version = Fixtures.versionOf(apk)
            val native = bindOf(version, classesOf(apk), THOUGHT_INBOX_CELL, ThoughtInboxBindFingerprint)
            val body = native.implementation!!
            val before = body.instructions.filter { it.opcode != Opcode.NOP }
            val method = MutableMethod(native)
            method.reportThoughtBind("Hide inbox items")
            val after = method.implementation!!.instructions.filter { it.opcode != Opcode.NOP }
            val call = after.indexOfFirst { it.opcode == Opcode.INVOKE_STATIC }
            assertTrue("$version: the call comes first, after at most one copy", call in 0..1)
            assertEquals("$version: TikTok's bind follows untouched", before.map { it.opcode }, after.drop(call + 1).map { it.opcode })
            val invoke = after[call]
            val target = invoke.getReference<MethodReference>()!!
            assertEquals(FILTER, target.definingClass)
            assertEquals("onThoughtCellBound", target.name)
            assertEquals(listOf("Ljava/lang/Object;"), target.parameterTypes.map(CharSequence::toString))
            assertEquals("$version: only the cell goes over", 1, (invoke as FiveRegisterInstruction).registerCount)
            val self = body.registerCount - 2
            if (call == 0) {
                assertEquals(self, invoke.registerC)
            } else {
                val copy = after[0]
                assertEquals(Opcode.MOVE_OBJECT_FROM16, copy.opcode)
                assertEquals("$version: the copy reads this", self, (copy as TwoRegisterInstruction).registerB)
                assertEquals(copy.registerA, invoke.registerC)
                assertTrue("$version: the copy lands in a local", copy.registerA < body.registerCount - 2)
            }
        }
    }

    @Test
    fun `the story cell goes to the extension first with an item that can say whose it is`() {
        Fixtures.forEachDeclared { apk ->
            val version = Fixtures.versionOf(apk)
            val classes = classesOf(apk)
            val native = bindOf(version, classes, STORY_INBOX_CELL, StoryInboxBindFingerprint)
            assertFalse("$version: the story bind is static", AccessFlags.STATIC.isSet(native.accessFlags))
            assertEquals("$version: the story bind takes the item and its payloads", 2, native.parameterTypes.size)

            val cast = native.implementation!!.instructions.first { it.opcode == Opcode.CHECK_CAST }
            val itemType = cast.getReference<TypeReference>()!!.type
            val item = classes[itemType]
            assertNotNull("$version: no $itemType", item)
            for ((name, returns) in listOf(
                "isUnfollow" to "Z",
                "isMe" to "Z",
                "getUser" to "Lcom/ss/android/ugc/aweme/profile/model/User;",
            )) {
                assertTrue(
                    "$version: $itemType has no $name()",
                    item!!.methods.any {
                        it.name == name && it.returnType == returns && it.parameterTypes.isEmpty() &&
                            !AccessFlags.STATIC.isSet(it.accessFlags)
                    },
                )
            }

            val (first, body) = hooked(native) { reportInboxStoryBind("Hide inbox items") }
            val call = first.getReference<MethodReference>()!!
            assertEquals(FILTER, call.definingClass)
            assertEquals("onStoryCellBound", call.name)
            assertEquals(
                listOf("Ljava/lang/Object;", "Ljava/lang/Object;"),
                call.parameterTypes.map(CharSequence::toString),
            )
            val registers = first as FiveRegisterInstruction
            assertEquals("$version: the cell and the item go over", 2, registers.registerCount)
            assertEquals(body.registerCount - 3, registers.registerC)
            assertEquals(body.registerCount - 2, registers.registerD)
        }
    }

    @Test
    fun `the Following feed's story cell goes to the extension first with an item that says its uid`() {
        Fixtures.forEachDeclared { apk ->
            val version = Fixtures.versionOf(apk)
            val classes = classesOf(apk)
            val native = bindOf(version, classes, STORY_SKYLIGHT_CELL, StorySkylightBindFingerprint)
            assertFalse("$version: the story bind is static", AccessFlags.STATIC.isSet(native.accessFlags))
            assertEquals("$version: the story bind takes the item and its payloads", 2, native.parameterTypes.size)

            val cast = native.implementation!!.instructions.first { it.opcode == Opcode.CHECK_CAST }
            val itemType = cast.getReference<TypeReference>()!!.type
            val item = classes[itemType]
            assertNotNull("$version: no $itemType", item)
            for ((name, returns) in listOf(
                "isUnfollow" to "Z",
                "getUid" to "Ljava/lang/String;",
                "getUser" to "Lcom/ss/android/ugc/aweme/profile/model/User;",
                "getCellType" to "Ljava/lang/String;",
                "getStoryCollection" to "Lcom/ss/android/ugc/aweme/feed/model/Aweme;",
            )) {
                assertTrue(
                    "$version: $itemType has no $name()",
                    item!!.methods.any {
                        it.name == name && it.returnType == returns && it.parameterTypes.isEmpty() &&
                            !AccessFlags.STATIC.isSet(it.accessFlags)
                    },
                )
            }

            val (first, body) = hooked(native) { reportInboxStoryBind("Hide inbox items") }
            val call = first.getReference<MethodReference>()!!
            assertEquals(FILTER, call.definingClass)
            assertEquals("onStoryCellBound", call.name)
            val registers = first as FiveRegisterInstruction
            assertEquals("$version: the cell and the item go over", 2, registers.registerCount)
            assertEquals(body.registerCount - 3, registers.registerC)
            assertEquals(body.registerCount - 2, registers.registerD)
        }
    }

    @Test
    fun `Following orders cached circles and the combined viewer state without writing the original list`() {
        Fixtures.forEachDeclared { apk ->
            val aweme = "Lcom/ss/android/ugc/aweme/feed/model/Aweme;"
            val userStory = "Lcom/ss/android/ugc/aweme/feed/model/story/UserStory;"
            val protocol = "Lcom/ss/android/ugc/aweme/business/common/protocol/FollowingFeedSkylightProtocol;"
            val base = "Lcom/bytedance/ext_power_list/AssemSingleListViewModel;"
            val classes = classesOf(apk, setOf(aweme, userStory, protocol, base))
            for ((owner, getters) in listOf(
                aweme to mapOf("getUserStory" to userStory, "getCreateTime" to "J"),
                userStory to mapOf("getLastStoryCreatedAt" to "J", "getStories" to "Ljava/util/List;",
                    "isStoryGuideCard" to "Z", "getFakeSelfStoryCollection" to "Z"),
            )) {
                for ((getter, returns) in getters) {
                    assertTrue("$owner->$getter()$returns", classes.getValue(owner).methods.any {
                        it.name == getter && it.parameterTypes.isEmpty() && it.returnType == returns
                    })
                }
            }
            val setup = classes.getValue(protocol).methods.single { method ->
                method.implementation?.instructions?.any {
                    it.getReference<StringReference>()?.string == "homepage_follow"
                } == true
            }.implementation!!.instructions.toList()
            val scene = setup.first { it.opcode == Opcode.CONST_4 &&
                (it as NarrowLiteralInstruction).narrowLiteral == 2 } as OneRegisterInstruction
            assertTrue(setup.any { it.opcode == Opcode.IPUT && (it as TwoRegisterInstruction).registerA == scene.registerA })
            val model = classes.getValue(FEED_STORY_LIST_MODEL)
            val publish = MutableMethod(model.methods.single { FollowingStoryState.takes(it, model) })
            val preview = MutableMethod(model.methods.single { FollowingStoryPreview.takes(it, model) })
            val order = FollowingStoryOrder(publish, preview) { classes.getValue(it) }
            order.install()
            for ((method, call) in listOf(publish to order.bridge.name, preview to "newestFirst")) {
                val code = method.implementation!!.instructions
                val p1 = method.implementation!!.registerCount - 1
                assertEquals(call, code[2].getReference<MethodReference>()!!.name)
                val sent = code[2] as FiveRegisterInstruction
                // The published state goes over with its model, which the next page is asked of.
                if (method === publish) assertEquals(listOf(p1 - 1, p1), listOf(sent.registerC, sent.registerD))
                else assertEquals(p1, sent.registerC)
                assertEquals(p1, (code[3] as OneRegisterInstruction).registerA)
                assertEquals(emptyList<BridgeTypeFlow.Problem>(), BridgeTypeFlow.check(method))
            }
            val body = order.bridge.implementation!!.instructions
            assertEquals("published", body[1].getReference<MethodReference>()!!.name)
            assertEquals("newestFirst", body[3].getReference<MethodReference>()!!.name)
            assertEquals(7, (body[5] as BuilderOffsetInstruction).target.location.index)
            assertEquals(Opcode.RETURN_OBJECT, body[6].opcode)
            assertEquals(7, (body[11] as NarrowLiteralInstruction).narrowLiteral)
            val copy = body[12].getReference<MethodReference>()!!
            val original = classes.getValue(base).methods.single { it.name == "modifyListState" }
            assertTrue(original.implementation!!.instructions.any { it.getReference<MethodReference>() == copy })
            assertEquals(emptyList<BridgeTypeFlow.Problem>(), BridgeTypeFlow.check(order.bridge))
        }
    }

    @Test
    fun `the Inbox tray orders its published list and the shared one its viewer reads`() {
        Fixtures.forEachDeclared { apk ->
            val classes = classesOf(apk, setOf(INBOX_TOP_LIST_POD, STORY_INBOX_ITEM))
            // The item answers everything the order asks a Following circle.
            val item = classes.getValue(STORY_INBOX_ITEM).methods
            for ((getter, returns) in listOf("getCellType" to "Ljava/lang/String;", "isUnfollow" to "Z",
                "getUid" to "Ljava/lang/String;", "getStoryCollection" to "Lcom/ss/android/ugc/aweme/feed/model/Aweme;")) {
                assertTrue(getter, item.any { it.name == getter && it.parameterTypes.isEmpty() && it.returnType == returns })
            }
            val model = classes.getValue(INBOX_STORY_LIST_MODEL)
            val pod = classes.getValue(INBOX_TOP_LIST_POD)
            val publish = MutableMethod(model.methods.single { InboxStoryState.takes(it, model) })
            val shared = MutableMethod(pod.methods.single { InboxSharedStories.takes(it, pod) })
            assertTrue(model.methods.single { it.name == "listGetAll" && it.returnType == "Ljava/util/List;" }
                .implementation!!.instructions.any {
                    it.getReference<MethodReference>()?.let { call ->
                        call.definingClass == INBOX_TOP_LIST_POD && call.name == shared.name
                    } == true
                })
            val order = InboxStoryOrder(publish, shared) { classes.getValue(it) }
            order.install()
            val code = publish.implementation!!.instructions
            val p1 = publish.implementation!!.registerCount - 1
            assertEquals(-1, (code[0] as NarrowLiteralInstruction).narrowLiteral)
            val call = code[1].getReference<MethodReference>()!!
            assertEquals(INBOX_STORY_LIST_MODEL to order.bridge.name, call.definingClass to call.name)
            assertEquals(listOf(p1 - 1, p1), (code[1] as FiveRegisterInstruction).let { listOf(it.registerC, it.registerD) })
            assertEquals(p1, (code[2] as OneRegisterInstruction).registerA)
            val answer = shared.implementation!!.instructions
            assertEquals(listOf(Opcode.INVOKE_STATIC, Opcode.MOVE_RESULT_OBJECT, Opcode.RETURN_OBJECT),
                answer.takeLast(3).map { it.opcode })
            assertEquals("newestInInbox", answer[answer.size - 3].getReference<MethodReference>()!!.name)
            for (method in listOf(publish, shared, order.bridge)) {
                assertEquals(emptyList<BridgeTypeFlow.Problem>(), BridgeTypeFlow.check(method))
            }
        }
    }

    /**
     * #738: StoryPages reads the next page's cursor from the loader behind a tray's model and hands it
     * back through the model's own call. It knows a finished refresh by how TikTok prints one.
     */
    @Test
    fun `a stories tray keeps its next cursor in the one pair its loader has`() {
        Fixtures.forEachDeclared { apk ->
            val base = "Lcom/bytedance/ext_power_list/AssemListViewModel;"
            val loader = "Lcom/bytedance/ies/powerlist/page/PowerPageLoader;"
            val source = "Lcom/bytedance/ies/powerlist/page/config/PowerPageSource;"
            val classes = classesOf(apk, setOf(base, loader, source))
            val pair = classes.getValue(loader).fields.filter { it.type == "Lkotlin/Pair;" }
            assertEquals(1, pair.size)
            assertFalse(AccessFlags.STATIC.isSet(pair.single().accessFlags))
            for (model in listOf(INBOX_STORY_LIST_MODEL, FEED_STORY_LIST_MODEL)) {
                val asks = generateSequence(classes.getValue(model)) { classes[it.superclass] }.flatMap { it.methods }.filter {
                    it.name == "manualListLoadMore" && it.parameterTypes.map(CharSequence::toString) == listOf("Ljava/lang/Object;")
                }.toList()
                assertTrue(model, asks.isNotEmpty() && asks.all { AccessFlags.PUBLIC.isSet(it.accessFlags) })
            }
            val config = classes.getValue(base).methods.single { it.name == "getConfig" && it.parameterTypes.isEmpty() }
            val state = classes.getValue(FEED_STORY_LIST_MODEL).methods.single { it.name == "newState" }.parameterTypes.single().toString()
            val refresh = classes.getValue(state).refreshState()
            // Success(...) is the one way a page's state starts with that word.
            val operator = classes.getValue(source).methods.single {
                it.name == "getOperator" && it.parameterTypes.isEmpty() && AccessFlags.PUBLIC.isSet(it.accessFlags)
            }.returnType
            var configIsASource = false
            var says = 0
            val container = Fixtures.dexContainer(apk, Opcodes.getDefault())
            for (classDef in container.dexEntryNames.flatMap { container.getEntry(it)!!.dexFile.classes }) {
                if (classDef.type == config.returnType) configIsASource = classDef.superclass == source
                if (classDef.superclass == refresh.type && classDef.methods.any { method ->
                        method.name == "toString" && method.implementation?.instructions?.any {
                            it.getReference<StringReference>()?.string == "Success(value="
                        } == true
                    }) says++
            }
            assertTrue("${config.returnType}", configIsASource)
            assertTrue(operator, operator in classes.getValue(loader).interfaces)
            assertEquals("the states of ${refresh.type} that say Success", 1, says)
        }
    }

    /**
     * #449: the full-screen viewer each tray opens maps the tray's items to its pages one at a time,
     * and its list skips an item the mapping answers null for. The guard asks the extension about
     * the item first and answers that null for a dropped one; a kept one runs TikTok's own mapping.
     */
    @Test
    fun `each story viewer's page mapping asks the extension first and answers null for a dropped item`() {
        Fixtures.forEachDeclared { apk ->
            val version = Fixtures.versionOf(apk)
            val classes = classesOf(apk)
            for ((type, fingerprint) in listOf(
                INBOX_STORY_LIST_MODEL to InboxStoryPageFingerprint,
                FEED_STORY_LIST_MODEL to FeedStoryPageFingerprint,
            )) {
                val classDef = classes[type]
                assertNotNull("$version: no $type", classDef)
                val taken = classDef!!.methods.filter { fingerprint.takes(it, classDef) }
                assertEquals("$version: $type mappings matched ${taken.map { it.name }}", 1, taken.size)
                val native = taken.single()
                assertEquals(1, native.parameterTypes.size)
                val stock = native.implementation!!.instructions.toList()
                assertTrue(
                    "$version: $type's mapping answers null for an item it has no story for",
                    stock.withIndex().any { (index, instruction) ->
                        instruction.opcode == Opcode.RETURN_OBJECT && stock.subList(0, index).any {
                            it.opcode == Opcode.CONST_4 && (it as OneRegisterInstruction).registerA ==
                                (instruction as OneRegisterInstruction).registerA && (it as NarrowLiteralInstruction).narrowLiteral == 0
                        }
                    },
                )

                val patched = MutableMethod(native).apply { dropSuggestedStoryPages("Hide inbox items") }
                val after = patched.implementation!!.instructions.toList()
                val call = after[0] as RegisterRangeInstruction
                val target = after[0].getReference<MethodReference>()!!
                assertEquals(FILTER, target.definingClass)
                assertEquals("dropStoryPage", target.name)
                assertEquals(listOf("Ljava/lang/Object;"), target.parameterTypes.map(CharSequence::toString))
                assertEquals("Z", target.returnType)
                assertEquals("$version: $type hands over its item", native.implementation!!.registerCount - 1, call.startRegister)
                assertEquals(1, call.registerCount)
                assertEquals(Opcode.MOVE_RESULT, after[1].opcode)
                assertEquals(Opcode.IF_EQZ, after[2].opcode)
                assertEquals("$version: a kept item runs TikTok's own mapping", 5, (after[2] as BuilderOffsetInstruction).target.location.index)
                assertEquals(Opcode.CONST_4, after[3].opcode)
                assertEquals(0, (after[3] as NarrowLiteralInstruction).narrowLiteral)
                assertEquals(Opcode.RETURN_OBJECT, after[4].opcode)
                assertEquals((after[3] as OneRegisterInstruction).registerA, (after[4] as OneRegisterInstruction).registerA)
                assertEquals(Opcode.NOP, after[5].opcode)
                assertEquals(stock.map { it.opcode }, after.drop(6).map { it.opcode })
                assertEquals(emptyList<BridgeTypeFlow.Problem>(), BridgeTypeFlow.check(patched))
            }
        }
    }

    @Test
    fun `the close friends prompt returns false before inserting its fake story only when hidden`() {
        Fixtures.forEachDeclared { apk ->
            val container = Fixtures.dexContainer(apk, Opcodes.getDefault())
            val methods = container.dexEntryNames.asSequence()
                .flatMap { container.getEntry(it)!!.dexFile.classes.asSequence() }
                .flatMap { owner -> owner.methods.asSequence().filter { method ->
                    StoryCloseFriendsCardFingerprint.takes(method, owner)
                } }
            val native = methods.single()
            val stock = native.implementation!!.instructions.toList()
            assertTrue(stock.any {
                it.getReference<StringReference>()?.string == "story_immersive_inner_circle_guide_card_aid"
            })
            val actions = stock.mapNotNull { it.getReference<MethodReference>()?.name }
            assertTrue(actions.containsAll(listOf("setStoryFakeAweme", "setFakeAid", "add")))

            val patched = MutableMethod(native).apply { dropStoryUploadCard("Hide inbox items") }
            val after = patched.implementation!!.instructions.toList()
            val target = after[0].getReference<MethodReference>()!!
            assertEquals(FILTER, target.definingClass)
            assertEquals("dropStoryUploadCard", target.name)
            assertEquals(listOf("Ljava/lang/Object;"), target.parameterTypes.map(CharSequence::toString))
            assertEquals("Z", target.returnType)
            assertEquals(Opcode.INVOKE_STATIC_RANGE, after[0].opcode)
            val source = after[0] as RegisterRangeInstruction
            assertEquals(native.implementation!!.registerCount - 3, source.startRegister)
            assertEquals(1, source.registerCount)
            assertEquals(Opcode.MOVE_RESULT, after[1].opcode)
            assertEquals(Opcode.IF_EQZ, after[2].opcode)
            assertEquals("a hidden card reports no insertion", Opcode.CONST_4, after[3].opcode)
            assertEquals(0, (after[3] as NarrowLiteralInstruction).narrowLiteral)
            assertEquals(Opcode.RETURN, after[4].opcode)
            assertEquals((after[3] as OneRegisterInstruction).registerA, (after[4] as OneRegisterInstruction).registerA)
            assertEquals(5, (after[2] as BuilderOffsetInstruction).target.location.index)
            assertEquals(Opcode.NOP, after[5].opcode)
            assertEquals(stock.map { it.opcode }, after.drop(6).map { it.opcode })
            assertEquals(emptyList<BridgeTypeFlow.Problem>(), BridgeTypeFlow.check(patched))
        }
    }

    /**
     * #449: the "Create a story" page after the last story comes from a card the server sends with
     * the story feed, which TikTok keeps per signed-in account before the viewer reads it. The
     * guard asks the extension about the card first and leaves without keeping it when told; a
     * kept card runs TikTok's own body untouched.
     */
    @Test
    fun `the Create a story card asks the extension first and is left unkept when it says so`() {
        Fixtures.forEachDeclared { apk ->
            val version = Fixtures.versionOf(apk)
            val classDef = classesOf(apk)[STORY_UPLOAD_CARD_MANAGER]
            assertNotNull("$version: no $STORY_UPLOAD_CARD_MANAGER", classDef)
            val taken = classDef!!.methods.filter { StoryUploadCardFingerprint.takes(it, classDef) }
            assertEquals("$version: card keepers matched ${taken.map { it.name }}", 1, taken.size)
            val native = taken.single()
            val stock = native.implementation!!.instructions.toList()
            assertTrue(
                "$version: the keeper puts the card in a map by account",
                stock.any { instruction ->
                    instruction.opcode == Opcode.INVOKE_INTERFACE &&
                        instruction.getReference<MethodReference>()?.let {
                            it.definingClass == "Ljava/util/Map;" && it.name == "put" &&
                                (instruction as FiveRegisterInstruction).registerE == native.implementation!!.registerCount - 1
                        } == true
                },
            )

            val patched = MutableMethod(native).apply { dropStoryUploadCard("Hide inbox items") }
            val after = patched.implementation!!.instructions.toList()
            val call = after[0] as RegisterRangeInstruction
            val target = after[0].getReference<MethodReference>()!!
            assertEquals(FILTER, target.definingClass)
            assertEquals("dropStoryUploadCard", target.name)
            assertEquals(listOf("Ljava/lang/Object;"), target.parameterTypes.map(CharSequence::toString))
            assertEquals("Z", target.returnType)
            assertEquals("$version: the card goes over", native.implementation!!.registerCount - 1, call.startRegister)
            assertEquals(1, call.registerCount)
            assertEquals(Opcode.MOVE_RESULT, after[1].opcode)
            assertEquals(Opcode.IF_EQZ, after[2].opcode)
            assertEquals("$version: a kept card runs TikTok's own body", 4, (after[2] as BuilderOffsetInstruction).target.location.index)
            assertEquals(Opcode.RETURN_VOID, after[3].opcode)
            assertEquals(Opcode.NOP, after[4].opcode)
            assertEquals(stock.map { it.opcode }, after.drop(5).map { it.opcode })
            assertEquals(emptyList<BridgeTypeFlow.Problem>(), BridgeTypeFlow.check(patched))
        }
    }

    /**
     * #449: behind one of TikTok's experiments the Inbox viewer reads its stories straight from the
     * tray's data, past the mapping. Its model goes to the extension as the list is read, and each
     * list it returns goes through the extension's filter in a block after the body, the way the
     * Following feed's loader is filtered, so TikTok's own code and labels keep their places.
     */
    @Test
    fun `the Inbox viewer's list goes to the extension and every list it returns is filtered`() {
        Fixtures.forEachDeclared { apk ->
            val version = Fixtures.versionOf(apk)
            val classes = classesOf(apk)
            val classDef = classes[INBOX_STORY_LIST_MODEL]
            assertNotNull("$version: no $INBOX_STORY_LIST_MODEL", classDef)
            val taken = classDef!!.methods.filter { InboxStoryListFingerprint.takes(it, classDef) }
            assertEquals("$version: list reads matched ${taken.map { it.name }}", 1, taken.size)
            heldAsFilteredList(version, taken.single(), "onStoryListRead", "storyPages") {
                filterStoryViewerList("Hide inbox items")
            }
        }
    }

    /**
     * #449: on 48.4.2 the full-screen viewer builds its own pages from the items its model holds,
     * past the mapping and the model's list, so a story whose circle the tray hid was still a page
     * to swipe to. That page list is found by what it does, the viewer goes to the extension as it
     * starts, and each list it returns goes through the extension's filter the same way. The
     * extension reaches the items through the getter the page list itself reads them through,
     * named by the patch: 48.4.2's viewer has a second getter of the model's type, one that builds
     * a new model and writes the viewer's listeners, and the extension must never call that one.
     */
    @Test
    fun `the story viewer's own page list goes to the extension and every list it returns is filtered`() {
        Fixtures.forEachDeclared { apk ->
            val version = Fixtures.versionOf(apk)
            val container = Fixtures.dexContainer(apk, Opcodes.getDefault())
            val classes = container.dexEntryNames.asSequence()
                .flatMap { container.getEntry(it)!!.dexFile.classes.asSequence() }
                .associateBy { it.type }
            val classDef = classes[STORY_VIEWER_FEED]
            assertNotNull("$version: no $STORY_VIEWER_FEED", classDef)
            val taken = classDef!!.methods.filter { StoryViewerPagesFingerprint.takes(it, classDef) }
            assertEquals("$version: page lists matched ${taken.map { it.name }}", 1, taken.size)
            val native = taken.single()
            val getter = native.storyViewerModelGetter("Hide inbox items")
            heldAsFilteredList(version, native, "onStoryViewerRead", "storyViewerPages", getter) {
                filterStoryViewerList("Hide inbox items", "onStoryViewerRead", "storyViewerPages", getter)
            }

            fun listsItems(type: String, seen: MutableSet<String> = HashSet()): Boolean {
                val definition = classes[type] ?: return false
                if (!seen.add(type)) return false
                if (definition.methods.any { it.name == "listGetAll" && it.parameterTypes.isEmpty() }) return true
                return definition.interfaces.any { listsItems(it, seen) } ||
                    definition.superclass?.let { listsItems(it, seen) } == true
            }
            val getters = generateSequence(classDef) { it.superclass?.let(classes::get) }.flatMap { owner ->
                owner.methods.asSequence().filter {
                    it.parameterTypes.isEmpty() && !AccessFlags.STATIC.isSet(it.accessFlags) && listsItems(it.returnType)
                }
            }.toList()
            assertTrue(
                "$version: $getter isn't one of the viewer's getters whose answer lists items: " +
                    "${getters.map { "${it.definingClass}->${it.name}" }}",
                getters.any { it.name == getter },
            )
        }
    }

    /**
     * Patches a copy of [native] with [filter] and holds what [filterStoryViewerList] leaves: the
     * method's own object goes to the extension's [read] first, with the name of the model's
     * [getter] when there is one, TikTok's body keeps its place with each return now a jump, and
     * each jump lands on a block after the body that hands its list to the extension's [pages]
     * and returns the answer.
     */
    private fun heldAsFilteredList(
        version: String,
        native: com.android.tools.smali.dexlib2.iface.Method,
        read: String,
        pages: String,
        getter: String? = null,
        filter: MutableMethod.() -> Unit,
    ) {
        val stock = native.implementation!!.instructions.toList()
        val returns = stock.indices.filter { stock[it].opcode == Opcode.RETURN_OBJECT }
        assertTrue("$version: ${native.name} returns nothing", returns.isNotEmpty())

        val patched = MutableMethod(native).apply(filter)
        val after = patched.implementation!!.instructions.toList()
        val readAt = if (getter == null) 0 else 1
        if (getter != null) {
            assertEquals("$version: the getter's name goes first", Opcode.CONST_STRING, after[0].opcode)
            assertEquals(0, (after[0] as OneRegisterInstruction).registerA)
            assertEquals(getter, (after[0].getReference<StringReference>())!!.string)
        }
        val first = after[readAt].getReference<MethodReference>()!!
        assertEquals(FILTER, first.definingClass)
        assertEquals(read, first.name)
        assertEquals(
            listOfNotNull("Ljava/lang/Object;", getter?.let { "Ljava/lang/String;" }),
            first.parameterTypes.map(CharSequence::toString),
        )
        assertEquals(
            "$version: ${native.name}'s own object goes over",
            native.implementation!!.registerCount - 1,
            (after[readAt] as FiveRegisterInstruction).registerC,
        )
        if (getter != null) assertEquals("and the getter's name with it", 0, (after[readAt] as FiveRegisterInstruction).registerD)
        fun kind(opcode: Opcode) = if (opcode == Opcode.GOTO_16 || opcode == Opcode.GOTO_32) Opcode.GOTO else opcode
        val body = after.subList(readAt + 1, readAt + 1 + stock.size)
        assertEquals(
            "$version: TikTok's body, each return now a jump",
            stock.map { kind(if (it.opcode == Opcode.RETURN_OBJECT) Opcode.GOTO else it.opcode) },
            body.map { kind(it.opcode) },
        )
        for (index in returns) {
            val register = (stock[index] as OneRegisterInstruction).registerA
            val block = (body[index] as BuilderOffsetInstruction).target.location.index
            assertTrue("$version: the return at $index jumps past TikTok's body", block > readAt + stock.size)
            val call = after[block] as RegisterRangeInstruction
            val handed = after[block].getReference<MethodReference>()!!
            assertEquals(FILTER, handed.definingClass)
            assertEquals(pages, handed.name)
            assertEquals(listOf("Ljava/util/List;"), handed.parameterTypes.map(CharSequence::toString))
            assertEquals("Ljava/util/List;", handed.returnType)
            assertEquals("$version: the return at $index hands over its own list", register, call.startRegister)
            assertEquals(1, call.registerCount)
            assertEquals(Opcode.MOVE_RESULT_OBJECT, after[block + 1].opcode)
            assertEquals(register, (after[block + 1] as OneRegisterInstruction).registerA)
            assertEquals(Opcode.RETURN_OBJECT, after[block + 2].opcode)
            assertEquals(register, (after[block + 2] as OneRegisterInstruction).registerA)
        }
        // TikTok's own body is typed as it was, so anything new here is the hook's.
        assertEquals(
            "$version: ${native.name}'s typing after the hook",
            BridgeTypeFlow.check(native).map { it.message },
            BridgeTypeFlow.check(patched).map { it.message },
        )
    }

    /**
     * #449: the LIVE circles in the tray above the Following feed, for Stories tray shows and Story
     * circle size. Each class TikTok picks between binds its own item; only the cell goes over.
     */
    @Test
    fun `each Following tray LIVE cell goes to the extension first and its bind keeps its body`() {
        Fixtures.forEachDeclared { apk ->
            val version = Fixtures.versionOf(apk)
            val classes = classesOf(apk)
            for ((type, fingerprint) in FOLLOWING_LIVE_CELLS.zip(FollowingLiveBindFingerprints)) {
                val native = bindOf(version, classes, type, fingerprint)
                assertFalse("$version: $type's bind is static", AccessFlags.STATIC.isSet(native.accessFlags))
                assertEquals("$version: $type", 1, native.parameterTypes.size)
                val body = native.implementation!!
                val before = body.instructions.filter { it.opcode != Opcode.NOP }
                val method = MutableMethod(native)
                method.reportTrayLiveBind("Hide inbox items")
                val after = method.implementation!!.instructions.filter { it.opcode != Opcode.NOP }
                // A bind whose frame is too big for a plain call to name the cell (one of them on
                // 48.4.2) copies it into a local first, which nothing holds yet at the top.
                val call = after.indexOfFirst { it.opcode == Opcode.INVOKE_STATIC }
                assertTrue("$version: $type's call comes first, after at most one copy", call in 0..1)
                assertEquals("$version: $type's bind follows untouched",
                    before.map { it.opcode }, after.drop(call + 1).map { it.opcode })
                val target = after[call].getReference<MethodReference>()!!
                assertEquals(FILTER, target.definingClass)
                assertEquals("onTrayLiveCellBound", target.name)
                assertEquals(listOf("Ljava/lang/Object;"), target.parameterTypes.map(CharSequence::toString))
                val invoke = after[call] as FiveRegisterInstruction
                assertEquals("$version: $type hands over the cell", 1, invoke.registerCount)
                val self = body.registerCount - 2
                if (call == 0) {
                    assertEquals(self, invoke.registerC)
                } else {
                    val copy = after[0]
                    assertEquals(Opcode.MOVE_OBJECT_FROM16, copy.opcode)
                    assertEquals("$version: $type's copy reads the cell", self, (copy as TwoRegisterInstruction).registerB)
                    assertEquals(copy.registerA, invoke.registerC)
                    assertTrue("$version: $type's copy lands in a local", copy.registerA < self)
                }
            }
        }
    }

    /** Hooks a copy of [native] and checks the hook is the one new instruction, ahead of TikTok's body. */
    private fun hooked(
        native: com.android.tools.smali.dexlib2.iface.Method,
        hook: MutableMethod.() -> Unit,
    ): Pair<com.android.tools.smali.dexlib2.iface.instruction.Instruction, com.android.tools.smali.dexlib2.iface.MethodImplementation> {
        val before = native.implementation!!.instructions.filter { it.opcode != Opcode.NOP }
        val method = MutableMethod(native)
        method.hook()
        val after = method.implementation!!.instructions.filter { it.opcode != Opcode.NOP }
        assertEquals(Opcode.INVOKE_STATIC, after.first().opcode)
        assertEquals(before.size + 1, after.size)
        assertEquals(before.map { it.opcode }, after.drop(1).map { it.opcode })
        return after.first() to native.implementation!!
    }

    private fun bindOf(
        version: String,
        classes: Map<String, ClassDef>,
        type: String,
        fingerprint: Fingerprint,
    ): com.android.tools.smali.dexlib2.iface.Method {
        val classDef = classes[type]
        assertNotNull("$version: no $type", classDef)
        val taken = classDef!!.methods.filter { fingerprint.takes(it, classDef) }
        assertEquals("$version: $type binds matched ${taken.map { it.name }}", 1, taken.size)
        assertEquals("onBindItemView", taken.single().name)
        return taken.single()
    }

    private val cellTypes = setOf(
        INBOX_LIVE_CELL, INBOX_LIVE_DOUBLE_CELL, WIDGET_GUIDE_CELL, THOUGHT_INBOX_CELL, STORY_INBOX_CELL, STORY_SKYLIGHT_CELL,
    ) + FOLLOWING_LIVE_CELLS

    /** The cells and the two story viewers' models, then each class a cell casts its item to and that class's superclasses. */
    private fun classesOf(apk: java.io.File, extra: Set<String> = emptySet()): Map<String, ClassDef> {
        val found = HashMap<String, ClassDef>()
        var wanted: Set<String> = extra + cellTypes + setOf(INBOX_STORY_LIST_MODEL, FEED_STORY_LIST_MODEL, STORY_UPLOAD_CARD_MANAGER)
        repeat(4) {
            if (wanted.isEmpty()) return found
            val container = Fixtures.dexContainer(apk, Opcodes.getDefault())
            for (entry in container.dexEntryNames) {
                for (classDef in container.getEntry(entry)!!.dexFile.classes) {
                    if (classDef.type in wanted) found.putIfAbsent(classDef.type, classDef)
                }
            }
            wanted = found.values.flatMap { classDef ->
                val casts = if (classDef.type in cellTypes) {
                    classDef.methods.flatMap { method ->
                        method.implementation?.instructions?.filter { it.opcode == Opcode.CHECK_CAST }
                            ?.mapNotNull { it.getReference<TypeReference>()?.type } ?: emptyList()
                    }
                } else if (classDef.type == FEED_STORY_LIST_MODEL && extra.isNotEmpty()) {
                    classDef.methods.single { it.name == "newState" }.parameterTypes.map(CharSequence::toString)
                } else {
                    emptyList()
                }
                casts + listOfNotNull(classDef.superclass)
            }.filter { it !in found && it.startsWith("L") && !it.startsWith("Ljava/") && !it.startsWith("Landroid") }.toSet()
        }
        return found
    }
}

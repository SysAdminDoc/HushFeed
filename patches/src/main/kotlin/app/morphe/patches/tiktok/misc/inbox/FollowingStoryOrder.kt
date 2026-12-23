/*
 * Copyright 2026 Hushfeed contributors
 * https://github.com/SysAdminDoc/hushfeed
 */
package app.morphe.patches.tiktok.misc.inbox

import app.morphe.patcher.Fingerprint
import app.morphe.patcher.util.proxy.mutableTypes.MutableMethod
import app.morphe.util.addInstructions
import app.morphe.util.addInstructionsAtControlFlowLabel
import app.morphe.util.getReference
import app.morphe.util.namedRegisters
import com.android.tools.smali.dexlib2.AccessFlags
import com.android.tools.smali.dexlib2.Opcode
import com.android.tools.smali.dexlib2.iface.ClassDef
import com.android.tools.smali.dexlib2.iface.reference.FieldReference
import com.android.tools.smali.dexlib2.iface.reference.MethodReference
import com.android.tools.smali.dexlib2.iface.reference.StringReference
import com.android.tools.smali.dexlib2.immutable.ImmutableMethod
import com.android.tools.smali.dexlib2.immutable.ImmutableMethodImplementation
import com.android.tools.smali.dexlib2.immutable.ImmutableMethodParameter

private const val ITEMS = "Ljava/util/List;"
private const val ORDER = "Lapp/morphe/extension/tiktok/inbox/StoryTray;->newestFirst(Ljava/util/List;I)Ljava/util/List;"
private const val INBOX_ORDER = "Lapp/morphe/extension/tiktok/inbox/StoryTray;->newestInInbox(Ljava/util/List;)Ljava/util/List;"
private const val PAGES = "Lapp/morphe/extension/tiktok/inbox/StoryPages;->published(Ljava/lang/Object;Ljava/lang/Object;I)V"
private const val ORDER_STATE = "hushFollowingStoryOrder"
/** What the extension reads as the Inbox. TikTok's own scenes count up from 0. */
private const val INBOX_SCENE = "-0x1"

internal object FollowingStoryState : Fingerprint(
    definingClass = FEED_STORY_LIST_MODEL, name = "newState", parameters = listOf("L"), returnType = "V",
    custom = { method, _ -> method.implementation?.instructions?.any {
        it.getReference<MethodReference>()?.name == "setState"
    } == true },
)

internal object FollowingStoryPreview : Fingerprint(
    definingClass = FEED_STORY_LIST_MODEL, parameters = listOf(ITEMS), returnType = "V",
    custom = { method, _ ->
        val calls = method.implementation?.instructions?.mapNotNull { it.getReference<MethodReference>()?.name }.orEmpty()
        "setStateImmediate" in calls && "listSetItems" in calls
    },
)

/** The Inbox tray's own model publishes through the same call as Following's. */
internal object InboxStoryState : Fingerprint(
    definingClass = INBOX_STORY_LIST_MODEL, name = "newState", parameters = listOf("L"), returnType = "V",
    custom = { method, _ -> method.implementation?.instructions?.any {
        it.getReference<MethodReference>()?.name == "setState"
    } == true },
)

/** The mixed list the Inbox's widgets hand each other. The tray can show it, and its viewer reads it. */
internal object InboxSharedStories : Fingerprint(
    definingClass = INBOX_TOP_LIST_POD, name = "getCoordinatorDisplayItems", parameters = emptyList(), returnType = ITEMS,
)

/**
 * #738. The tray shows the disk cache immediately, then publishes the complete list through
 * newState for both refresh and load more. Sorting at the earlier LIVE filter loses a reorder
 * whenever the count hasn't changed. The viewer reads the same state through listGetAll.
 */
internal class FollowingStoryOrder(
    private val publish: MutableMethod,
    private val preview: MutableMethod,
    classOf: (String) -> ClassDef,
) {
    private val state = publish.parameterTypes.single().toString()
    private val scene = preview.implementation!!.instructions.first().let {
        check(it.opcode == Opcode.INVOKE_VIRTUAL)
        it.getReference<MethodReference>()!!.also { getter ->
            check(getter.definingClass == FEED_STORY_LIST_MODEL && getter.parameterTypes.isEmpty() && getter.returnType == "I")
        }
    }

    val bridge: MutableMethod

    init {
        for (method in listOf(publish, preview)) {
            check(!AccessFlags.STATIC.isSet(method.accessFlags) && method.implementation!!.registerCount in 3..16)
        }
        bridge = orderedState(FEED_STORY_LIST_MODEL, state, classOf)
    }

    fun install() {
        fun MutableMethod.sortWith(arguments: String, target: String) = addInstructions(0, """
            invoke-virtual {p0}, $FEED_STORY_LIST_MODEL->${scene.name}()I
            move-result v0
            invoke-static {$arguments}, $target
            move-result-object p1
        """.trimIndent())
        preview.sortWith("p1, v0", ORDER)
        publish.sortWith("p0, p1, v0", "$FEED_STORY_LIST_MODEL->$ORDER_STATE($FEED_STORY_LIST_MODEL${state}I)$state")
    }
}

/**
 * #738 for the Inbox. Its tray publishes the same kind of state from a model of its own, and can show
 * the list the Inbox's widgets share before that. The viewer reads one or the other.
 */
internal class InboxStoryOrder(
    private val publish: MutableMethod,
    private val shared: MutableMethod,
    classOf: (String) -> ClassDef,
) {
    private val state = publish.parameterTypes.single().toString()
    private val answer = shared.implementation!!.instructions.let { code ->
        code.indices.single { code[it].opcode == Opcode.RETURN_OBJECT }
    }
    val bridge = orderedState(INBOX_STORY_LIST_MODEL, state, classOf)

    init {
        check(!AccessFlags.STATIC.isSet(publish.accessFlags) && publish.implementation!!.registerCount in 3..16)
        check(shared.implementation!!.registerCount <= 16)
    }

    fun install() {
        val list = shared.implementation!!.instructions[answer].namedRegisters().single()
        shared.addInstructionsAtControlFlowLabel(answer, """
            invoke-static {v$list}, $INBOX_ORDER
            move-result-object v$list
        """.trimIndent())
        publish.addInstructions(0, """
            const/4 v0, $INBOX_SCENE
            invoke-static {p0, p1, v0}, $INBOX_STORY_LIST_MODEL->$ORDER_STATE($INBOX_STORY_LIST_MODEL${state}I)$state
            move-result-object p1
        """.trimIndent())
    }
}

/**
 * TikTok's own copy method, used just as AssemSingleListViewModel.modifyListState does. Mask 7 keeps
 * all three loading states, replacing only the list. No shared object is edited. The extension gets
 * the model and the state of its last refresh first, so it can ask for the pages after it.
 */
private fun orderedState(owner: String, state: String, classOf: (String) -> ClassDef): MutableMethod {
    check(classOf(owner).methods.none { it.name == ORDER_STATE })
    val model = classOf(state)
    val items = model.instanceFields.single { it.type == ITEMS && AccessFlags.PUBLIC.isSet(it.accessFlags) }
    val copy = model.methods.single {
        val args = it.parameterTypes.map(CharSequence::toString)
        AccessFlags.PUBLIC.isSet(it.accessFlags) && AccessFlags.STATIC.isSet(it.accessFlags) &&
            it.returnType == state && args.size == 6 && args[1].startsWith("L") &&
            args == listOf(state, args[1], args[1], args[1], ITEMS, "I")
    }
    val refresh = model.refreshState()
    val params = listOf(owner, state, "I").map { ImmutableMethodParameter(it, null, null) }
    return MutableMethod(ImmutableMethod(
        owner, ORDER_STATE, params, state,
        AccessFlags.PRIVATE.value or AccessFlags.STATIC.value or AccessFlags.SYNTHETIC.value, null, null,
        ImmutableMethodImplementation(8, emptyList(), null, null),
    )).apply {
        addInstructions(0, """
            iget-object v0, p1, $state->${refresh.name}:${refresh.type}
            invoke-static {p0, v0, p2}, $PAGES
            iget-object v0, p1, $state->${items.name}:$ITEMS
            invoke-static {v0, p2}, $ORDER
            move-result-object v4
            if-ne v0, v4, :copy
            return-object p1
            :copy
            move-object v0, p1
            const/4 v1, 0x0
            const/4 v2, 0x0
            const/4 v3, 0x0
            const/4 v5, 0x7
            invoke-static/range {v0 .. v5}, $state->${copy.name}(${copy.parameterTypes.joinToString("")})$state
            move-result-object v0
            return-object v0
        """.trimIndent())
    }
}

/** How the last refresh went, the first thing the state prints of itself. */
internal fun ClassDef.refreshState(): FieldReference {
    val code = methods.single { it.name == "toString" && it.parameterTypes.isEmpty() }.implementation!!.instructions.toList()
    val label = code.indices.single { code[it].getReference<StringReference>()?.string?.endsWith("refreshState=") == true }
    return code.drop(label).first { it.opcode == Opcode.IGET_OBJECT }.getReference<FieldReference>()!!
}

/*
 * Copyright 2026 Hushfeed contributors
 * https://github.com/SysAdminDoc/hushfeed
 */
package app.morphe.patches.tiktok.misc.inbox

import app.morphe.patcher.Fingerprint
import app.morphe.patcher.util.proxy.mutableTypes.MutableMethod
import app.morphe.util.addInstructions
import app.morphe.util.getReference
import com.android.tools.smali.dexlib2.AccessFlags
import com.android.tools.smali.dexlib2.Opcode
import com.android.tools.smali.dexlib2.iface.ClassDef
import com.android.tools.smali.dexlib2.iface.reference.MethodReference
import com.android.tools.smali.dexlib2.immutable.ImmutableMethod
import com.android.tools.smali.dexlib2.immutable.ImmutableMethodImplementation
import com.android.tools.smali.dexlib2.immutable.ImmutableMethodParameter

private const val ITEMS = "Ljava/util/List;"
private const val ORDER = "Lapp/morphe/extension/tiktok/inbox/StoryTray;->newestFirst(Ljava/util/List;I)Ljava/util/List;"
private const val ORDER_STATE = "hushFollowingStoryOrder"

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

    // Use TikTok's own copy method just as AssemSingleListViewModel.modifyListState does.
    // Mask 7 keeps all three loading states, replacing only the list. No shared object is edited.
    val bridge: MutableMethod

    init {
        for (method in listOf(publish, preview)) {
            check(!AccessFlags.STATIC.isSet(method.accessFlags) && method.implementation!!.registerCount in 3..16)
        }
        check(classOf(FEED_STORY_LIST_MODEL).methods.none { it.name == ORDER_STATE })
        val model = classOf(state)
        val items = model.instanceFields.single { it.type == ITEMS && AccessFlags.PUBLIC.isSet(it.accessFlags) }
        val copy = model.methods.single {
            val args = it.parameterTypes.map(CharSequence::toString)
            AccessFlags.PUBLIC.isSet(it.accessFlags) && AccessFlags.STATIC.isSet(it.accessFlags) &&
                it.returnType == state && args.size == 6 && args[1].startsWith("L") &&
                args == listOf(state, args[1], args[1], args[1], ITEMS, "I")
        }
        val params = listOf(state, "I").map { ImmutableMethodParameter(it, null, null) }
        bridge = MutableMethod(ImmutableMethod(
            FEED_STORY_LIST_MODEL, ORDER_STATE, params, state,
            AccessFlags.PRIVATE.value or AccessFlags.STATIC.value or AccessFlags.SYNTHETIC.value, null, null,
            ImmutableMethodImplementation(8, emptyList(), null, null),
        )).apply {
            addInstructions(0, """
                iget-object v0, p0, $state->${items.name}:$ITEMS
                invoke-static {v0, p1}, $ORDER
                move-result-object v4
                if-ne v0, v4, :copy
                return-object p0
                :copy
                move-object v0, p0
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

    fun install() {
        fun MutableMethod.sortWith(target: String) = addInstructions(0, """
            invoke-virtual {p0}, $FEED_STORY_LIST_MODEL->${scene.name}()I
            move-result v0
            invoke-static {p1, v0}, $target
            move-result-object p1
        """.trimIndent())
        preview.sortWith(ORDER)
        publish.sortWith("$FEED_STORY_LIST_MODEL->$ORDER_STATE(${state}I)$state")
    }
}

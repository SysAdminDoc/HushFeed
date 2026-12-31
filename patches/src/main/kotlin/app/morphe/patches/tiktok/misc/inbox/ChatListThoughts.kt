/*
 * Copyright 2026 Hushfeed contributors
 * https://github.com/SysAdminDoc/hushfeed
 */
package app.morphe.patches.tiktok.misc.inbox

import app.morphe.patcher.util.proxy.mutableTypes.MutableMethod
import app.morphe.patches.tiktok.shared.checkBooleanWhenOn
import app.morphe.patches.tiktok.shared.resolveLazyAbGate
import app.morphe.patches.tiktok.shared.returnBooleanWhenOn
import com.android.tools.smali.dexlib2.AccessFlags

internal const val CHAT_LIST_THOUGHTS_SWITCH =
    "Lapp/morphe/extension/tiktok/inbox/InboxFilter;->hidesChatListThoughts()Z"

/**
 * The AB key behind the Thoughts in the chat list (#758), the note bubbles over people's pictures.
 * The list's own fetch of them, the row data they ride in and the rows that draw them all ask the
 * one gate that reads it. The tray's Thoughts circles are cells of their own, see InboxTrayCells.
 */
internal const val CHAT_LIST_THOUGHTS_KEY = "im_thought_inbox_consumption"

private const val CHAT_LIST_THOUGHTS_WHAT = "Hide Thoughts in the chat list"

/** The gate, checked for the hook. Throws when it's missing or has another shape. */
internal fun resolveChatListThoughtsGate(): MutableMethod =
    resolveLazyAbGate(CHAT_LIST_THOUGHTS_WHAT, CHAT_LIST_THOUGHTS_KEY) { method, _ ->
        method.returnType == "Z" && method.parameterTypes.none() && AccessFlags.STATIC.isSet(method.accessFlags)
    }.also { it.checkBooleanWhenOn(CHAT_LIST_THOUGHTS_WHAT) }

/** With the switch on the gate answers no, and otherwise TikTok reads its own value. */
internal fun MutableMethod.hideChatListThoughts() =
    returnBooleanWhenOn(CHAT_LIST_THOUGHTS_WHAT, CHAT_LIST_THOUGHTS_SWITCH, false)

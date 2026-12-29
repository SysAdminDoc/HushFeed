/*
 * Copyright 2026 Hushfeed contributors
 * https://github.com/SysAdminDoc/hushfeed
 */
package app.morphe.patches.tiktok.misc.login.disablerequirement

import app.morphe.patcher.extensions.InstructionExtensions.getInstruction
import app.morphe.patcher.patch.PatchException
import app.morphe.patcher.patch.classDefForEach
import app.morphe.patcher.patch.mutableClassDefBy
import app.morphe.patcher.util.proxy.mutableTypes.MutableMethod
import app.morphe.patcher.util.smali.ExternalLabel
import app.morphe.patches.tiktok.misc.navigation.branchTargets
import app.morphe.util.addInstructions
import app.morphe.util.addInstructionsWithLabels
import app.morphe.util.findMutableMethodOf
import app.morphe.util.getReference
import com.android.tools.smali.dexlib2.AccessFlags
import com.android.tools.smali.dexlib2.Opcode
import com.android.tools.smali.dexlib2.iface.ClassDef
import com.android.tools.smali.dexlib2.iface.Method
import com.android.tools.smali.dexlib2.iface.instruction.OneRegisterInstruction
import com.android.tools.smali.dexlib2.iface.reference.MethodReference

internal const val LIVE_WEB_PAGE = "Lapp/morphe/extension/tiktok/live/LiveWebPage;"

internal const val LIVE_HOST_WATCH = "Lcom/ss/android/ugc/aweme/live/livehostimpl/LiveHostWatch;"
private const val CONTEXT = "Landroid/content/Context;"
private const val ENTER_ROOM_CONFIG = "Lcom/bytedance/android/livesdkapi/session/EnterRoomConfig;"

/** The outer LIVE service's watchLive(Context, EnterRoomConfig, String)Z, what names its class. */
private val OUTER_WATCH_LIVE = listOf(CONTEXT, ENTER_ROOM_CONFIG, "Ljava/lang/String;")

/** Search's static LIVE opener, (J, Context, EnterRoomConfig, String, ArrayList, List)V. */
private val SEARCH_OPEN_LIVE = listOf("J", CONTEXT, ENTER_ROOM_CONFIG, "Ljava/lang/String;", "Ljava/util/ArrayList;", "Ljava/util/List;")

private const val PROFILE_USER = "Lcom/ss/android/ugc/aweme/profile/model/User;"
private const val SEARCH_USER = "Lcom/ss/android/ugc/aweme/discover/model/SearchUser;"

/** LiveHostWatch's two entries a link reaches with the handle it named: (Context, EnterRoomConfig, String). */
private val NAMED_WATCH = listOf(CONTEXT, ENTER_ROOM_CONFIG, "Ljava/lang/String;")

/** The outer service's open of a person's LIVE from their profile or avatar, (Context, User, EnterRoomConfig)Z. */
private val PROFILE_OPEN_LIVE = listOf(CONTEXT, PROFILE_USER, ENTER_ROOM_CONFIG)

/** A search Users row's bind, (SearchUser, SearchResultParam, I)V. */
private val SEARCH_USER_BIND = listOf(SEARCH_USER, "Lcom/ss/android/ugc/aweme/search/model/SearchResultParam;", "I")

/** Which way into a LIVE an ask sits on, which decides what its hook hands the extension and returns. */
internal enum class LiveEntry {
    /** LiveHostWatch's two schema entries: links, notifications and the LIVE SDK's own router. */
    SCHEMA,

    /** The outer LIVE service (0cdT on 48.4.2): the For You preview tap, profiles and LIVE lists. */
    OUTER,

    /** jumpLiveSquareWithLogin, the way into the LIVE feed, which has no one room. */
    LIVE_FEED,

    /** Search's static LIVE opener, which search results and search's web pages call. */
    SEARCH,
}

/** One isLogin() answer on a way into a LIVE: the method and the index of its move-result. */
internal data class LiveSignInAsk(val classDef: ClassDef, val method: Method, val moveAt: Int, val entry: LiveEntry)

/** The indexes of the move-results of every isLogin()Z the method asks. */
internal fun Method.signInAnswers(): List<Int> {
    val code = implementation?.instructions?.toList() ?: return emptyList()
    return code.indices.filter { index ->
        code[index].getReference<MethodReference>()?.let {
            it.name == "isLogin" && it.returnType == "Z" && it.parameterTypes.isEmpty()
        } == true && code.getOrNull(index + 1)?.opcode == Opcode.MOVE_RESULT
    }.map { it + 1 }
}

private fun Method.params() = parameterTypes.map(CharSequence::toString)

private fun Method.isOuterWatchLive() =
    name == "watchLive" && returnType == "Z" && params() == OUTER_WATCH_LIVE && implementation != null

private fun Method.isSearchOpenLive() =
    returnType == "V" && AccessFlags.STATIC.isSet(accessFlags) && params() == SEARCH_OPEN_LIVE

/**
 * The asks on the ways into a LIVE room (#823). Each one, signed out, opens TikTok's sign-in
 * screen in place of the room. Search's LIVE cards also ask, but only to play a preview while
 * they scroll by, so they're left alone, and so is everything inside a room (the comment box,
 * gifts and Follow ask the LIVE SDK's own user).
 */
internal fun liveEntryAsks(classDef: ClassDef): List<LiveSignInAsk> {
    val outer = classDef.type != LIVE_HOST_WATCH && classDef.methods.any { it.isOuterWatchLive() }
    return classDef.methods.flatMap { method ->
        val entry = when {
            classDef.type == LIVE_HOST_WATCH ->
                if (method.name == "watchLiveFromSchema" || method.name == "watchLiveFromSchemaNoLogin") LiveEntry.SCHEMA else null
            method.name == "jumpLiveSquareWithLogin" -> LiveEntry.LIVE_FEED
            method.isSearchOpenLive() -> LiveEntry.SEARCH
            outer -> LiveEntry.OUTER
            else -> null
        }
        if (entry == null) emptyList() else method.signInAnswers().map { LiveSignInAsk(classDef, method, it, entry) }
    }
}

/**
 * What a signed-out tap the browser took returns, for a method that returns a boolean: what
 * TikTok's own branch returns once it has shown the sign-in screen. The schema entries say the
 * link was handled; the outer service says no room opened.
 */
internal fun LiveEntry.handledAnswer(): Int = if (this == LiveEntry.SCHEMA) 1 else 0

/** The register of parameter [index] as a p register number, counting `this` and wide pairs. */
private fun Method.parameterRegister(index: Int): Int {
    var register = if (AccessFlags.STATIC.isSet(accessFlags)) 0 else 1
    for (type in params().take(index)) register += if (type == "J" || type == "D") 2 else 1
    return register
}

/**
 * The entry call, first thing in the method: the extension is handed the method's context and
 * what follows it, the enter config and (when there is one) the object after that, read while
 * they're still in their parameter registers.
 */
internal fun Method.liveEntryCall(entry: LiveEntry): String {
    val types = params()
    val context = types.indexOf(CONTEXT)
    if (context < 0) throw PatchException("Watch LIVEs signed out: $definingClass->$name takes no Context.")
    val first = parameterRegister(context)
    if (entry == LiveEntry.LIVE_FEED) {
        return "invoke-static/range {p$first .. p$first}, $LIVE_WEB_PAGE->enterLiveFeed(Landroid/content/Context;)V"
    }
    if (types.getOrNull(context + 1) != ENTER_ROOM_CONFIG) {
        throw PatchException("Watch LIVEs signed out: $definingClass->$name has no enter config after its Context.")
    }
    val item = types.getOrNull(context + 2)
    return if (item != null && (item.startsWith("L") || item.startsWith("["))) {
        "invoke-static/range {p$first .. p${first + 2}}, $LIVE_WEB_PAGE->enterRoomWith(Landroid/content/Context;Ljava/lang/Object;Ljava/lang/Object;)V"
    } else {
        "invoke-static/range {p$first .. p${first + 1}}, $LIVE_WEB_PAGE->enterRoom(Landroid/content/Context;Ljava/lang/Object;)V"
    }
}

/**
 * Hooks one way into a LIVE. Right after TikTok's isLogin answer, a signed-out answer asks the
 * extension whether the room's web page opened in the browser; if it did, the method returns
 * the way TikTok's own sign-in branch does, without the sign-in screen. A signed-in answer, or
 * a page that didn't open, goes on to TikTok's own next instruction with the answer as it was.
 * Asks are hooked from the last one up, then the entry call goes in first.
 */
internal fun MutableMethod.openLiveWebPage(asks: List<LiveSignInAsk>) {
    val entry = asks.first().entry
    val targets = branchTargets()
    if (0 in targets) throw PatchException("Watch LIVEs signed out: a jump in $definingClass->$name lands on its first instruction.")
    asks.sortedByDescending { it.moveAt }.forEach { ask ->
        if (ask.moveAt + 1 in targets) {
            throw PatchException("Watch LIVEs signed out: a jump in $definingClass->$name lands after its sign-in answer.")
        }
        val answer = (implementation!!.instructions.elementAt(ask.moveAt) as OneRegisterInstruction).registerA
        val back = when (returnType) {
            "V" -> "return-void"
            "Z" -> if (entry.handledAnswer() == 1) "return v$answer" else "const/16 v$answer, 0x0\nreturn v$answer"
            else -> throw PatchException("Watch LIVEs signed out: $definingClass->$name returns $returnType.")
        }
        addInstructionsWithLabels(
            ask.moveAt + 1,
            """
                if-nez v$answer, :live_web_page_keep
                invoke-static {}, $LIVE_WEB_PAGE->signedOutTap()Z
                move-result v$answer
                if-eqz v$answer, :live_web_page_keep
                $back
            """,
            ExternalLabel("live_web_page_keep", getInstruction(ask.moveAt + 1)),
        )
    }
    addInstructions(0, liveEntryCall(entry))
}

/** What a host namer hands the extension (#823). */
internal enum class HostNamer {
    /** LiveHostWatch's watchLive and watchLiveFromSchemaNoLogin: the enter config and the link's handle. */
    LINK,

    /** The outer service's profile open: the person and the enter config. */
    PROFILE,

    /** A search Users row's bind: the row's SearchUser. */
    SEARCH_USER,
}

/** A method that knows a LIVE's host before its way in asks, where the enter config doesn't carry it. */
internal data class LiveHostNamer(val classDef: ClassDef, val method: Method, val kind: HostNamer)

/**
 * The methods that know the host where the enter config won't: a link's handle in LiveHostWatch,
 * the person a profile's LIVE ring opens from, and the person on a search Users row, whose LIVE
 * ring opens the room with only their id.
 */
internal fun liveHostNamers(classDef: ClassDef): List<LiveHostNamer> {
    val outer = classDef.type != LIVE_HOST_WATCH && classDef.methods.any { it.isOuterWatchLive() }
    val clickable = "Landroid/view/View\$OnClickListener;" in classDef.interfaces
    return classDef.methods.mapNotNull { method ->
        if (method.implementation == null) return@mapNotNull null
        val kind = when {
            classDef.type == LIVE_HOST_WATCH && method.params() == NAMED_WATCH &&
                (method.name == "watchLive" || method.name == "watchLiveFromSchemaNoLogin") -> HostNamer.LINK
            outer && method.returnType == "Z" && method.params() == PROFILE_OPEN_LIVE && method.readsRoomData() -> HostNamer.PROFILE
            clickable && method.returnType == "V" && method.params() == SEARCH_USER_BIND -> HostNamer.SEARCH_USER
            else -> null
        }
        kind?.let { LiveHostNamer(classDef, method, it) }
    }
}

/** True when the method reads the person's LIVE room data, which the stub TikTok ships without LIVE doesn't. */
private fun Method.readsRoomData() = implementation?.instructions?.any { instruction ->
    instruction.getReference<MethodReference>()?.let { it.definingClass == PROFILE_USER && it.name == "getRoomData" } == true
} == true

/** The namer's call, first thing in the method, reading its parameters while they're still there. */
internal fun Method.hostNamerCall(kind: HostNamer): String = when (kind) {
    HostNamer.LINK -> {
        val config = parameterRegister(params().indexOf(ENTER_ROOM_CONFIG))
        "invoke-static/range {p$config .. p${config + 1}}, $LIVE_WEB_PAGE->nameHost(Ljava/lang/Object;Ljava/lang/String;)V"
    }
    HostNamer.PROFILE -> {
        val user = parameterRegister(params().indexOf(PROFILE_USER))
        "invoke-static/range {p$user .. p${user + 1}}, $LIVE_WEB_PAGE->nameHostFrom(Ljava/lang/Object;Ljava/lang/Object;)V"
    }
    HostNamer.SEARCH_USER -> {
        val row = parameterRegister(params().indexOf(SEARCH_USER))
        "invoke-static/range {p$row .. p$row}, $LIVE_WEB_PAGE->noteSearchUser(Ljava/lang/Object;)V"
    }
}

/**
 * Finds every way into a LIVE and hooks it. Refused when the schema entries, the outer service
 * or a jump the hook needs to avoid don't fit, checked before any hook goes in, so the switch
 * goes in whole or not at all.
 */
internal fun hookLiveWebPage() {
    val asks = mutableListOf<LiveSignInAsk>()
    val namers = mutableListOf<LiveHostNamer>()
    classDefForEach { classDef ->
        asks += liveEntryAsks(classDef)
        namers += liveHostNamers(classDef)
    }
    for (wanted in LiveEntry.entries) {
        if (asks.none { it.entry == wanted }) throw PatchException("Watch LIVEs signed out: no ${wanted.name} way into a LIVE asks whether you're signed in.")
    }
    val counts = namers.groupingBy { it.kind }.eachCount()
    if (counts[HostNamer.LINK] != 2 || counts[HostNamer.PROFILE] != 1 || counts[HostNamer.SEARCH_USER] != 1) {
        throw PatchException("Watch LIVEs signed out: the host namers ($counts) aren't the ones the hook was read against.")
    }
    namers.forEach { namer ->
        if (0 in namer.method.branchTargets()) {
            throw PatchException("Watch LIVEs signed out: a jump in ${namer.classDef.type}->${namer.method.name} lands on its first instruction.")
        }
        namer.method.hostNamerCall(namer.kind)
    }
    val byMethod = asks.groupBy { it.classDef.type to it.method }
    byMethod.forEach { (key, group) ->
        val targets = key.second.branchTargets()
        if (0 in targets || group.any { it.moveAt + 1 in targets }) {
            throw PatchException("Watch LIVEs signed out: a jump in ${key.first}->${key.second.name} lands where a hook goes.")
        }
        key.second.liveEntryCall(group.first().entry)
    }
    byMethod.forEach { (key, group) ->
        mutableClassDefBy(key.first).findMutableMethodOf(key.second).openLiveWebPage(group)
    }
    namers.forEach { namer ->
        val method = mutableClassDefBy(namer.classDef.type).findMutableMethodOf(namer.method)
        method.addInstructions(0, namer.method.hostNamerCall(namer.kind))
    }
}

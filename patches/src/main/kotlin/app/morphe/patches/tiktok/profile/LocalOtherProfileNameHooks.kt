/*
 * Copyright 2026 Hushfeed contributors
 * https://github.com/SysAdminDoc/hushfeed
 */
package app.morphe.patches.tiktok.profile

import app.morphe.patcher.Fingerprint
import app.morphe.patcher.extensions.InstructionExtensions.getInstruction
import app.morphe.patcher.patch.PatchException
import app.morphe.patcher.patch.classDefBy
import app.morphe.patcher.patch.classDefByOrNull
import app.morphe.patcher.patch.mutableClassDefBy
import app.morphe.patcher.util.proxy.mutableTypes.MutableMethod
import app.morphe.patcher.util.smali.ExternalLabel
import app.morphe.patches.tiktok.misc.share.parameterRegister
import app.morphe.util.ControlFlow
import app.morphe.util.RegisterLiveness
import app.morphe.util.addInstructions
import app.morphe.util.addInstructionsAtControlFlowLabel
import app.morphe.util.addInstructionsWithLabels
import app.morphe.util.findMutableMethodOf
import app.morphe.util.getReference
import app.morphe.util.numberOfParameterRegisters
import app.morphe.util.readsAfter
import com.android.tools.smali.dexlib2.AccessFlags
import com.android.tools.smali.dexlib2.Opcode
import com.android.tools.smali.dexlib2.iface.ClassDef
import com.android.tools.smali.dexlib2.iface.Method
import com.android.tools.smali.dexlib2.iface.instruction.FiveRegisterInstruction
import com.android.tools.smali.dexlib2.iface.instruction.Instruction
import com.android.tools.smali.dexlib2.iface.instruction.OneRegisterInstruction
import com.android.tools.smali.dexlib2.iface.instruction.TwoRegisterInstruction
import com.android.tools.smali.dexlib2.iface.reference.FieldReference
import com.android.tools.smali.dexlib2.iface.reference.MethodReference
import com.android.tools.smali.dexlib2.iface.reference.TypeReference

private const val NAMES_EXTENSION = "Lapp/morphe/extension/tiktok/profile/LocalOtherProfileNames;"
private const val NAMES_FEATURE = "Local edits on other profiles"
internal const val ACCOUNT_USER_NAME_PROTOCOL = "Lcom/ss/android/ugc/profile/business/ur/platform/AccountUserNameProtocol;"
internal const val CHAT_LIST_ROW = "Lcom/ss/android/ugc/aweme/im/chatlist/impl/ui/viewholder/chatlistvo/ChatListIMBaseVH;"
internal const val CHAT_TITLE_BAR = "Lcom/ss/android/ugc/aweme/im/chatroom/common/titlebar/BaseSingleChatTitleBarCenterAssem;"
internal const val IM_USER = "Lcom/ss/android/ugc/aweme/im/contacts/api/model/IMUser;"
private const val NAME_STRING = "Ljava/lang/String;"
private const val NAME_VIEW = "Landroid/view/View;"
private const val NAME_HOOK_PARAMETERS = "Landroid/view/View;Ljava/lang/Object;Ljava/lang/String;"
private const val SET_TEXT = "Landroid/widget/TextView;->setText(Ljava/lang/CharSequence;)V"

private fun Instruction.callsName(descriptor: String) = getReference<MethodReference>()?.let {
    "${it.definingClass}->${it.name}(${it.parameterTypes.joinToString("")})${it.returnType}" == descriptor
} == true

private fun Instruction.argumentRegisters(): List<Int> = (this as? FiveRegisterInstruction)?.let {
    listOf(it.registerC, it.registerD, it.registerE, it.registerF, it.registerG).take(it.registerCount)
} ?: emptyList()

/** True when something other than the instruction before it can reach [index]: a branch, a goto or a switch arm. */
internal fun Method.jumpedTo(index: Int): Boolean {
    val flow = ControlFlow.of(this)
    return flow.normal.indices.any { from ->
        index in flow.normal[from] && (from != index - 1 || flow.instructions[from].opcode in
            setOf(Opcode.GOTO, Opcode.GOTO_16, Opcode.GOTO_32))
    }
}

/** Registers below v16 that are locals, hold nothing read later at [index], and aren't in [taken]. */
internal fun Method.freeLocalsAt(index: Int, taken: Set<Int>): List<Int> {
    val live = RegisterLiveness.of(this).liveInto(index)
    val locals = implementation!!.registerCount - numberOfParameterRegisters
    return (0 until minOf(16, locals)).filter { it !in live && it !in taken }
}

// ---- the @username under a profile's name ----

/** AccountUserNameProtocol's bind (48.4.2 [PROTOCOL_BIND]): takes nothing, answers whether it drew, and sets the @username. */
internal fun ClassDef.profileUsernameBind(): Method? = methods.singleOrNull {
    it.name == PROTOCOL_BIND && it.parameterTypes.isEmpty() && it.returnType == "Z" && it.implementation != null
}

/** Where the @username is final: [index] is the first instruction after its last write, [text] its register. */
internal class ProfileUsernameSite(val index: Int, val setText: Int, val text: Int, val scratch: List<Int>)

/**
 * The bind reads the @username from the server's text, the profile's username or the account's
 * unique ID, and all three meet at one instruction before TikTok compares it with the view's text
 * and sets it. The hook goes there, so the compare and the set both see what the hook hands back.
 */
internal fun Method.profileUsernameSite(): ProfileUsernameSite? {
    val code = implementation?.instructions?.toList() ?: return null
    val setText = code.indices.singleOrNull { code[it].callsName(SET_TEXT) } ?: return null
    val text = code[setText].argumentRegisters().getOrNull(1) ?: return null
    if (text > 15) return null
    fun writes(at: Int) = code[at].opcode.setsRegister() && (code[at] as? OneRegisterInstruction)?.registerA == text
    val lastWrite = (setText - 1 downTo 0).firstOrNull(::writes) ?: return null
    val index = lastWrite + 1
    if (index >= setText) return null
    // Every way to the set passes through the site: nothing before it jumps past it.
    val flow = ControlFlow.of(this)
    if (flow.normal.indices.any { from -> from < index && flow.normal[from].any { it in index + 1..setText } }) return null
    val scratch = freeLocalsAt(index, setOf(text)).take(2)
    if (scratch.size < 2) return null
    return ProfileUsernameSite(index, setText, text, scratch)
}

internal fun MutableMethod.addProfileUsernameHook(site: ProfileUsernameSite, commonInfo: Method) {
    val (self, root) = site.scratch
    val self16 = implementation!!.registerCount - numberOfParameterRegisters
    addInstructionsAtControlFlowLabel(
        site.index,
        """
            move-object/from16 v$self, v$self16
            iget-object v$root, v$self, $PROFILE_PROTOCOL->$PROTOCOL_ROOT:$NAME_VIEW
            invoke-virtual { v$self }, $PROFILE_PROTOCOL->${commonInfo.name}()$PROFILE_COMMON_INFO
            move-result-object v$self
            invoke-static { v$root, v$self, v${site.text} }, $NAMES_EXTENSION->profileUsername($NAME_HOOK_PARAMETERS)$NAME_STRING
            move-result-object v${site.text}
        """,
    )
}

// ---- the name at the top of a profile and in its top bar ----

/** The renderers TikTok draws a profile's name with: the header's, its measured layout and the top bar's. */
internal fun profileNameRenderers(nickname: ClassDef, navbar: ClassDef): List<Method>? {
    fun ClassDef.named(name: String, parameters: List<String>) = methods.singleOrNull {
        it.name == name && it.returnType == "V" && !AccessFlags.STATIC.isSet(it.accessFlags) &&
            it.parameterTypes.map(CharSequence::toString) == parameters && it.implementation != null
    }
    val header = nickname.named(NICKNAME_RENDER, listOf("I", "I", NAME_STRING)) ?: return null
    // The measured layout the header hands its name to; Local profile appearance adds a bridge of the same shape.
    val measured = nickname.methods.singleOrNull {
        !it.name.startsWith("hushfeed") && it.returnType == "V" && !AccessFlags.STATIC.isSet(it.accessFlags) &&
            it.parameterTypes.map(CharSequence::toString) == listOf("Ljava/lang/Integer;", NAME_STRING, "I", "Z") &&
            it.implementation != null
    } ?: return null
    val top = navbar.named(NAVBAR_RENDER, listOf("I", "I", NAME_STRING, NAME_STRING, "Z")) ?: return null
    return listOf(header, measured, top)
}

/** The renderer's name: its first String parameter. */
internal fun Method.renderedNameIndex(): Int = parameterTypes.map(CharSequence::toString).indexOf(NAME_STRING)

/** At the renderer's top, where nothing jumps: swaps the name it was handed for the one to show. */
internal fun MutableMethod.addProfileNameHook(commonInfo: Method) {
    if (implementation!!.registerCount - numberOfParameterRegisters < 3) {
        throw PatchException("$NAMES_FEATURE: $definingClass->$name has no three free registers.")
    }
    val self = implementation!!.registerCount - numberOfParameterRegisters
    val name = parameterRegister(renderedNameIndex())
    addInstructions(
        0,
        """
            move-object/from16 v0, v$self
            iget-object v1, v0, $PROFILE_PROTOCOL->$PROTOCOL_ROOT:$NAME_VIEW
            invoke-virtual { v0 }, $PROFILE_PROTOCOL->${commonInfo.name}()$PROFILE_COMMON_INFO
            move-result-object v0
            move-object/from16 v2, v$name
            invoke-static { v1, v0, v2 }, $NAMES_EXTENSION->profileName($NAME_HOOK_PARAMETERS)$NAME_STRING
            move-result-object v2
            move-object/from16 v$name, v2
        """,
    )
}

/**
 * Whether the signed-in account ever set a name (48.4.2 `LX/0MKS`). The header and the top bar,
 * [owners], ask it first, and without one they draw "+ Add name" and never reach the renderers
 * above. The "complete your profile" prompts keep a copy of it (`LX/0Epd`), so it's found by who
 * asks.
 */
internal fun ownNameCheck(owners: List<ClassDef>, classOf: (String) -> ClassDef?): Method? = owners.map { owner ->
    owner.methods.flatMap { it.calls() }.filter { it.returnType == "Z" && it.parameterTypes.isEmpty() }
        .map { it.definingClass to it.name }.toSet()
}.reduce { all, asked -> all intersect asked }.mapNotNull { (type, name) ->
    classOf(type)?.methods?.singleOrNull { it.name == name && it.returnType == "Z" && it.parameterTypes.isEmpty() }
}.singleOrNull { check ->
    val calls = check.calls().map { it.name }
    AccessFlags.STATIC.isSet(check.accessFlags) && "getNickNameModifyTs" in calls && "getBoldFields" in calls
}

private fun Method.calls(): List<MethodReference> =
    implementation?.instructions?.mapNotNull { it.getReference<MethodReference>() }.orEmpty()

/** An account with a name kept on this phone has one. Any other gets TikTok's own answer. */
internal fun MutableMethod.addOwnNameHook() {
    if (implementation!!.registerCount - numberOfParameterRegisters < 1) {
        throw PatchException("$NAMES_FEATURE: $definingClass->$name has no free register.")
    }
    addInstructionsWithLabels(
        0,
        """
            invoke-static { }, $NAMES_EXTENSION->hasMyName()Z
            move-result v0
            if-eqz v0, :tiktok
            return v0
        """,
        ExternalLabel("tiktok", getInstruction(0)),
    )
}

// ---- the name at the top of someone else's profile and in its top bar ----

/** The 48.4.2 header protocol that draws someone else's name; the renderers above draw only your own. */
internal const val OTHER_NICKNAME_OWNER = "Lcom/ss/android/ugc/profile/business/ur/nickname/ProfileInfoOtherNicknameProtocol;"
/** Its top bar twin, which draws that name once the header scrolls away. */
internal const val NAVBAR_OTHER_NICKNAME_OWNER = "Lcom/ss/android/ugc/profile/business/ur/ProfileNavbarOtherNicknameProtocol;"
internal const val PLATFORM_USER_PROFILE_INFO = "Lcom/ss/android/ugc/profile/platform/base/data/UserProfileInfo;"

/** The other-profile name bind ([PROTOCOL_BIND]): takes nothing and answers whether it drew. */
internal fun ClassDef.otherProfileNameBind(): Method? = methods.singleOrNull {
    it.name == PROTOCOL_BIND && it.parameterTypes.isEmpty() && it.returnType == "Z" && it.implementation != null
}

/** Where the name is final: [index] is the join, [name] the name's register, [self] the protocol's. */
internal class OtherProfileNameSite(val index: Int, val name: Int, val self: Int, val scratch: List<Int>)

/**
 * The bind takes the server's describe text, or the profile's nickname when there's none, or
 * nothing, and the three meet at the instruction right after the nickname read, where TikTok
 * reads its NickNameData for the badge. The hook goes there, so the layout TikTok measures and
 * the text it sets both get what the hook hands back (#599: on 48.0.4 the big name on someone
 * else's profile comes only from here, never from the renderers above).
 */
internal fun Method.otherProfileNameSite(): OtherProfileNameSite? {
    val code = implementation?.instructions?.toList() ?: return null
    val read = code.indices.singleOrNull { at ->
        code[at].getReference<MethodReference>()?.let {
            it.definingClass == PLATFORM_USER_PROFILE_INFO && it.name == "getNickname" && it.parameterTypes.isEmpty()
        } == true
    } ?: return null
    val result = code.getOrNull(read + 1)?.takeIf { it.opcode == Opcode.MOVE_RESULT_OBJECT } as? OneRegisterInstruction
        ?: return null
    val index = read + 2
    val join = code.getOrNull(index)?.takeIf { it.opcode == Opcode.IGET_OBJECT } ?: return null
    val data = join.getReference<FieldReference>() ?: return null
    if (data.definingClass != PROFILE_PROTOCOL || data.name != PROTOCOL_DATA) return null
    val name = result.registerA
    val self = (join as TwoRegisterInstruction).registerB
    if (name > 15) return null
    val scratch = freeLocalsAt(index, setOf(name, self)).take(2)
    if (scratch.size < 2) return null
    return OtherProfileNameSite(index, name, self, scratch)
}

/** At the join, so every way through it passes the hook: swaps the name for the one to show. */
internal fun MutableMethod.addOtherProfileNameHook(site: OtherProfileNameSite, commonInfo: Method) {
    val (self, root) = site.scratch
    addInstructionsAtControlFlowLabel(
        site.index,
        """
            move-object/from16 v$self, v${site.self}
            iget-object v$root, v$self, $PROFILE_PROTOCOL->$PROTOCOL_ROOT:$NAME_VIEW
            invoke-virtual { v$self }, $PROFILE_PROTOCOL->${commonInfo.name}()$PROFILE_COMMON_INFO
            move-result-object v$self
            invoke-static { v$root, v$self, v${site.name} }, $NAMES_EXTENSION->otherProfileName($NAME_HOOK_PARAMETERS)$NAME_STRING
            move-result-object v${site.name}
        """,
    )
}

// ---- the Inbox row ----

/** Where an Inbox row reads its item's name and hands it to the row's name view. */
internal class InboxNameSite(val method: Method, val index: Int, val item: Int, val view: Int, val name: Int)

/**
 * ChatListIMBaseVH's name bind (48.3.3 `c7`): the one method that asks its item for getName,
 * takes the answer and sets it on the row's name view with one static call.
 */
internal fun ClassDef.inboxNameSite(): InboxNameSite? = methods.mapNotNull { method ->
    if (method.parameterTypes.size != 1 || AccessFlags.STATIC.isSet(method.accessFlags)) return@mapNotNull null
    val code = method.implementation?.instructions?.toList() ?: return@mapNotNull null
    val item = method.implementation!!.registerCount - method.numberOfParameterRegisters + 1
    val reads = code.indices.filter { at ->
        code[at].opcode == Opcode.INVOKE_INTERFACE && code[at].getReference<MethodReference>()?.let {
            it.name == "getName" && it.parameterTypes.isEmpty() && it.returnType == NAME_STRING &&
                it.definingClass == method.parameterTypes.single().toString()
        } == true && code[at].argumentRegisters() == listOf(item)
    }
    val read = reads.singleOrNull() ?: return@mapNotNull null
    val result = code.getOrNull(read + 1)?.takeIf { it.opcode == Opcode.MOVE_RESULT_OBJECT } as? OneRegisterInstruction
        ?: return@mapNotNull null
    val set = code.getOrNull(read + 2)?.takeIf { it.opcode == Opcode.INVOKE_STATIC } ?: return@mapNotNull null
    val target = set.getReference<MethodReference>() ?: return@mapNotNull null
    if (target.returnType != "V" || target.parameterTypes.map(CharSequence::toString) !=
        listOf("Landroid/widget/TextView;", "Ljava/lang/CharSequence;")) return@mapNotNull null
    val (view, name) = set.argumentRegisters().takeIf { it.size == 2 } ?: return@mapNotNull null
    if (name != result.registerA || listOf(view, item, name).any { it > 15 } || method.jumpedTo(read + 2)) {
        return@mapNotNull null
    }
    InboxNameSite(method, read + 2, item, view, name)
}.singleOrNull()

internal fun MutableMethod.addInboxNameHook(site: InboxNameSite) {
    addInstructions(
        site.index,
        """
            invoke-static { v${site.view}, v${site.item}, v${site.name} }, $NAMES_EXTENSION->inboxName($NAME_HOOK_PARAMETERS)$NAME_STRING
            move-result-object v${site.name}
        """,
    )
}

// ---- the card above the first message and the blocked-account notice ----

private const val CONTACT = "Lcom/ss/android/ugc/aweme/im/common/model/BaseContact;"
private const val CARD = "Lcom/ss/android/ugc/aweme/im/sdk/chat/ui/viewholder/template/profileitem/ProfileReusedUISlot;"

internal class ChatNameSite(val index: Int, val view: Int, val user: Int, val text: Int, val notice: Boolean)

/** The text the notice formats with the Report link, before TikTok constructs its spans. */
internal fun Method.noticeNameSite(): ChatNameSite? {
    val code = implementation?.instructions?.toList() ?: return null
    val get = code.indices.singleOrNull { code[it].callsName("$CONTACT->getNickName()$NAME_STRING") } ?: return null
    val user = code[get].argumentRegisters().singleOrNull() ?: return null
    val moved = code.getOrNull(get + 1) ?: return null
    if (moved.opcode != Opcode.MOVE_RESULT_OBJECT || get + 2 >= code.size || jumpedTo(get + 2)) return null
    val text = (moved as OneRegisterInstruction).registerA
    if (text > 15 || text == user || code.none {
            it.callsName("Landroid/content/Context;->getString(I[Ljava/lang/Object;)$NAME_STRING")
        }) return null
    val temp = freeLocalsAt(get + 2, setOf(user, text)).firstOrNull() ?: return null
    return ChatNameSite(get + 2, temp, user, text, true)
}

private object BlockedNotice : Fingerprint(
    parameters = listOf("Landroid/app/Activity;", IM_USER, "Lcom/ss/android/ugc/aweme/im/chatroom/api/model/SessionInfo;"),
    returnType = "Ljava/lang/CharSequence;",
    custom = { method, _ -> method.noticeNameSite() != null },
)

/** Both the initial card and its observer merge a friend name and a fallback at the title. */
internal fun Method.cardNameSite(): ChatNameSite? {
    val code = implementation?.instructions?.toList() ?: return null
    if (code.none { it.opcode == Opcode.CHECK_CAST && it.getReference<TypeReference>()?.type == CARD }) return null
    val get = code.indices.singleOrNull { code[it].callsName("$CONTACT->getDisplayName()$NAME_STRING") } ?: return null
    val user = code[get].argumentRegisters().singleOrNull() ?: return null
    val set = (get + 1 until code.size).firstOrNull { code[it].callsName(SET_TEXT) } ?: return null
    val (view, text) = code[set].argumentRegisters().takeIf { it.size == 2 } ?: return null
    if (user == view || user == text) return null
    val bind = (0 until get).lastOrNull {
        val insn = code[it]
        insn is OneRegisterInstruction && insn.registerA == user && (
            insn.opcode == Opcode.IGET_OBJECT && insn.getReference<FieldReference>()?.type == IM_USER ||
                insn.opcode == Opcode.CHECK_CAST && insn.getReference<TypeReference>()?.type == IM_USER
            )
    } ?: return null
    // The title can also come from a friend-name update that skipped the getter.
    // Require the same user on every route to setText, and never change a later read.
    if (readsAfter(set, text).isNotEmpty()) return null
    val flow = ControlFlow.of(this)
    val pending = ArrayDeque<Pair<Int, Boolean>>()
    val seen = mutableSetOf<Pair<Int, Boolean>>()
    pending += 0 to false
    while (pending.isNotEmpty()) {
        val step = pending.removeFirst()
        if (!seen.add(step)) continue
        val (at, bound) = step
        if (at == set && !bound) return null
        val insn = code[at]
        val overwritten = insn is OneRegisterInstruction && insn.opcode.setsRegister() &&
            (insn.registerA == user || insn.opcode.setsWideRegister() && insn.registerA + 1 == user)
        flow.normal[at].forEach { pending += it to (at == bind || bound && !overwritten) }
        flow.exceptional[at].forEach { pending += it to bound }
    }
    return ChatNameSite(set, view, user, text, false)
}

private class ChatCardBinding(prefix: String, count: Int, result: String) : Fingerprint(
    parameters = listOf("L") + List(count - 1) { "Ljava/lang/Object;" },
    returnType = result,
    custom = { method, _ -> method.name.startsWith(prefix) && method.cardNameSite() != null },
)

internal fun MutableMethod.addChatNameHook(site: ChatNameSite) {
    val before = if (site.notice) "const/4 v${site.view}, 0x0" else ""
    addInstructionsAtControlFlowLabel(
        site.index,
        """
            $before
            invoke-static { v${site.view}, v${site.user}, v${site.text} }, $NAMES_EXTENSION->chatTitle($NAME_HOOK_PARAMETERS)$NAME_STRING
            move-result-object v${site.text}
        """,
    )
}

/** 48.4.2 reads both ints together before formatting the compact numbers and their plural labels. */
internal class CardCountsSite(val index: Int, val user: Int, val following: Int, val followers: Int)

internal fun Method.cardCountsSite(): CardCountsSite? {
    if (!name.startsWith("invoke$") || parameterTypes.size != 4 || returnType != "Ljava/lang/Object;") return null
    val code = implementation?.instructions?.toList() ?: return null
    if (code.none { it.opcode == Opcode.CHECK_CAST && it.getReference<TypeReference>()?.type == CARD }) return null
    val read = code.indices.singleOrNull { code[it].callsName("$IM_USER->getFollowingCount()I") } ?: return null
    val user = code[read].argumentRegisters().singleOrNull() ?: return null
    if (read + 4 >= code.size || !code[read + 2].callsName("$IM_USER->getFollowerCount()I") ||
        code[read + 2].argumentRegisters().singleOrNull() != user || code[read + 1].opcode != Opcode.MOVE_RESULT ||
        code[read + 3].opcode != Opcode.MOVE_RESULT || jumpedTo(read + 2)) return null
    val following = (code[read + 1] as OneRegisterInstruction).registerA
    val followers = (code[read + 3] as OneRegisterInstruction).registerA
    if (maxOf(user, following, followers) > 15 || setOf(user, following, followers).size != 3) return null
    return CardCountsSite(read + 4, user, following, followers)
}

private object CardCounts : Fingerprint(
    parameters = listOf("L", "Ljava/lang/Object;", "Ljava/lang/Object;", "Ljava/lang/Object;"),
    returnType = "Ljava/lang/Object;",
    custom = { method, _ -> method.cardCountsSite() != null },
)

internal fun MutableMethod.addCardCountsHook(site: CardCountsSite) {
    addInstructions(site.index, """
        invoke-static { v${site.user}, v${site.following} }, $NAMES_EXTENSION->chatFollowing(Ljava/lang/Object;I)I
        move-result v${site.following}
        invoke-static { v${site.user}, v${site.followers} }, $NAMES_EXTENSION->chatFollowers(Ljava/lang/Object;I)I
        move-result v${site.followers}
    """)
}

// ---- the sender on an opened greeting card ----

internal const val GREETING_VM = "Lcom/ss/android/ugc/aweme/viewmodel/GreetingCardViewModel;"
private const val GREETING_CARD = "Lcom/ss/android/ugc/aweme/im/message/template/component/GreetingCardInfoComponent;"
internal class GreetingSite(val index: Int, val viewer: Int, val card: Int, val value: Int)

/** The viewer takes a message and looks up its greeting. Later the view only gets the card. */
internal fun Method.greetingOpenSite(): GreetingSite? {
    if (parameterTypes.size != 2 || parameterTypes.last().toString() != "Z" ||
        returnType != "V" || AccessFlags.STATIC.isSet(accessFlags)) return null
    val code = implementation?.instructions?.toList() ?: return null
    val messageType = parameterTypes.first().toString()
    val message = parameterRegister(0)
    if (message > 15 || code.none { it.callsName("$messageType->getSender()J") }) return null
    val read = code.indices.singleOrNull {
        code[it].opcode == Opcode.INVOKE_STATIC && code[it].getReference<MethodReference>()?.returnType == GREETING_CARD &&
            code[it].argumentRegisters().singleOrNull() == message
    } ?: return null
    if (code.getOrNull(read + 1)?.opcode != Opcode.MOVE_RESULT_OBJECT) return null
    val card = (code[read + 1] as OneRegisterInstruction).registerA
    val viewer = message - 1
    if (card > 15 || card == viewer || card == message) return null
    return GreetingSite(read + 2, viewer, card, message)
}

internal fun MutableMethod.addGreetingOpenHook(site: GreetingSite) {
    addInstructions(site.index, """
        invoke-static { v${site.viewer}, v${site.card}, v${site.value} }, $NAMES_EXTENSION->openGreeting(Ljava/lang/Object;Ljava/lang/Object;Ljava/lang/Object;)V
    """)
}

internal fun Method.greetingSenderSite(): GreetingSite? {
    if (parameterTypes.size != 3 || parameterTypes[0].toString() != GREETING_VM ||
        parameterTypes[1].toString() != GREETING_CARD || parameterTypes[2].toString() != "Z" ||
        returnType != "V" || AccessFlags.STATIC.isSet(accessFlags)) return null
    val code = implementation?.instructions?.toList() ?: return null
    val read = code.indices.singleOrNull {
        code[it].opcode == Opcode.IGET_OBJECT && code[it].getReference<FieldReference>()?.let { field ->
            field.definingClass == GREETING_CARD && field.name == "senderText" && field.type == NAME_STRING
        } == true
    } ?: return null
    val sender = code[read] as TwoRegisterInstruction
    val viewer = parameterRegister(0)
    val card = parameterRegister(1)
    val text = sender.registerA
    val init = code.getOrNull(read + 1) ?: return null
    if (sender.registerB != card || text == viewer || text == card ||
        !init.callsName("Landroid/text/SpannableStringBuilder;-><init>(Ljava/lang/CharSequence;)V") ||
        init.argumentRegisters().getOrNull(1) != text || code.getOrNull(read + 2)?.callsName(SET_TEXT) != true) return null
    return GreetingSite(read + 1, viewer, card, text)
}

private object GreetingSender : Fingerprint(
    parameters = listOf(GREETING_VM, GREETING_CARD, "Z"),
    returnType = "V",
    custom = { method, _ -> method.greetingSenderSite() != null },
)

internal fun MutableMethod.addGreetingSenderHook(site: GreetingSite) {
    addInstructions(site.index, """
        invoke-static { v${site.viewer}, v${site.card}, v${site.value} }, $NAMES_EXTENSION->greetingSender(Ljava/lang/Object;Ljava/lang/Object;$NAME_STRING)$NAME_STRING
        move-result-object v${site.value}
    """)
}

// ---- the chat's title ----

/** The chat title bar's bind of the other person (48.3.3 `Ku`): its one method handed an IMUser. */
internal fun ClassDef.chatTitleBind(): Method? = methods.singleOrNull {
    !AccessFlags.STATIC.isSet(it.accessFlags) && it.returnType == "V" && it.implementation != null &&
        it.parameterTypes.map(CharSequence::toString) == listOf(IM_USER)
}

/** The bind's one setText: the title view, the text, and a register free just before it. */
internal class ChatTitleSite(val index: Int, val view: Int, val text: Int, val scratch: Int)

internal fun Method.chatTitleSite(): ChatTitleSite? {
    val code = implementation?.instructions?.toList() ?: return null
    val set = code.indices.singleOrNull { code[it].callsName(SET_TEXT) } ?: return null
    val (view, text) = code[set].argumentRegisters().takeIf { it.size == 2 } ?: return null
    if (view > 15 || text > 15 || jumpedTo(set)) return null
    val scratch = freeLocalsAt(set, setOf(view, text)).firstOrNull() ?: return null
    return ChatTitleSite(set, view, text, scratch)
}

internal fun MutableMethod.addChatTitleHook(site: ChatTitleSite) {
    val user = implementation!!.registerCount - numberOfParameterRegisters + 1
    addInstructions(
        site.index,
        """
            move-object/from16 v${site.scratch}, v$user
            invoke-static { v${site.view}, v${site.scratch}, v${site.text} }, $NAMES_EXTENSION->chatTitle($NAME_HOOK_PARAMETERS)$NAME_STRING
            move-result-object v${site.text}
        """,
    )
}

/**
 * Local edits on other profiles, names (#599): hands the extension the @username and the name a
 * profile shows, the name on its Inbox row and the one over its chat, each just before TikTok
 * puts it on screen, and shows what the extension hands back. TikTok's models aren't touched, so
 * what TikTok sends (a mention, a share, a copied link, a search) still carries the real ones.
 */
internal fun hookLocalOtherProfileNames() {
    val protocolInfo = classDefBy(PROFILE_PROTOCOL).commonInfoGetter()
        ?: throw PatchException("$NAMES_FEATURE: ProfilePlatformProtocol has no single profile info getter.")

    val username = classDefBy(ACCOUNT_USER_NAME_PROTOCOL)
    val usernameBind = username.profileUsernameBind()
        ?: throw PatchException("$NAMES_FEATURE: AccountUserNameProtocol has no bind.")
    val usernameSite = usernameBind.profileUsernameSite()
        ?: throw PatchException("$NAMES_FEATURE: the @username bind no longer sets one final text.")
    mutableClassDefBy(ACCOUNT_USER_NAME_PROTOCOL).findMutableMethodOf(usernameBind).addProfileUsernameHook(usernameSite, protocolInfo)

    val renderers = profileNameRenderers(classDefBy(NICKNAME_OWNER), classDefBy(NAVBAR_NICKNAME_OWNER))
        ?: throw PatchException("$NAMES_FEATURE: missing a profile name renderer.")
    for (renderer in renderers) {
        mutableClassDefBy(renderer.definingClass).findMutableMethodOf(renderer).addProfileNameHook(protocolInfo)
    }
    val nameCheck = ownNameCheck(listOf(classDefBy(NICKNAME_OWNER), classDefBy(NAVBAR_NICKNAME_OWNER))) { classDefByOrNull(it) }
        ?: throw PatchException("$NAMES_FEATURE: the header and its top bar no longer ask one name check.")
    mutableClassDefBy(nameCheck.definingClass).findMutableMethodOf(nameCheck).addOwnNameHook()

    for (owner in listOf(OTHER_NICKNAME_OWNER, NAVBAR_OTHER_NICKNAME_OWNER)) {
        val bind = classDefBy(owner).otherProfileNameBind()
            ?: throw PatchException("$NAMES_FEATURE: $owner has no name bind.")
        val site = bind.otherProfileNameSite()
            ?: throw PatchException("$NAMES_FEATURE: $owner's name no longer meets at one place before it's drawn.")
        mutableClassDefBy(owner).findMutableMethodOf(bind).addOtherProfileNameHook(site, protocolInfo)
    }

    val inbox = classDefBy(CHAT_LIST_ROW).inboxNameSite()
        ?: throw PatchException("$NAMES_FEATURE: the Inbox row no longer sets its item's name in one place.")
    mutableClassDefBy(CHAT_LIST_ROW).findMutableMethodOf(inbox.method).addInboxNameHook(inbox)

    val notice = BlockedNotice.matchAllOrNull().orEmpty().singleOrNull()?.originalMethod
        ?: throw PatchException("$NAMES_FEATURE: missing a unique blocked notice formatter.")
    mutableClassDefBy(notice.definingClass).findMutableMethodOf(notice).addChatNameHook(notice.noticeNameSite()!!)
    for (binding in listOf(ChatCardBinding("onChanged$", 2, "V"), ChatCardBinding("invoke$", 3, "Ljava/lang/Object;"))) {
        val bind = binding.matchAllOrNull().orEmpty().singleOrNull()?.originalMethod
            ?: throw PatchException("$NAMES_FEATURE: missing a unique chat profile card name.")
        mutableClassDefBy(bind.definingClass).findMutableMethodOf(bind).addChatNameHook(bind.cardNameSite()!!)
    }

    val counts = CardCounts.matchAllOrNull().orEmpty().singleOrNull()?.originalMethod
        ?: throw PatchException("$NAMES_FEATURE: missing a unique chat card count formatter.")
    mutableClassDefBy(counts.definingClass).findMutableMethodOf(counts).addCardCountsHook(counts.cardCountsSite()!!)

    val open = classDefBy(GREETING_VM).methods.singleOrNull { it.greetingOpenSite() != null }
        ?: throw PatchException("$NAMES_FEATURE: missing a unique greeting message reader.")
    mutableClassDefBy(GREETING_VM).findMutableMethodOf(open).addGreetingOpenHook(open.greetingOpenSite()!!)
    val sender = GreetingSender.matchAllOrNull().orEmpty().singleOrNull()?.originalMethod
        ?: throw PatchException("$NAMES_FEATURE: missing a unique greeting sender view.")
    mutableClassDefBy(sender.definingClass).findMutableMethodOf(sender).addGreetingSenderHook(sender.greetingSenderSite()!!)

    val titleBind = classDefBy(CHAT_TITLE_BAR).chatTitleBind()
        ?: throw PatchException("$NAMES_FEATURE: the chat title bar has no single IMUser bind.")
    val titleSite = titleBind.chatTitleSite()
        ?: throw PatchException("$NAMES_FEATURE: the chat title bar no longer sets one title.")
    // The same bind puts TikTok's "Account not found" picture up for an account that blocked you,
    // with no avatar loader to hook, so the kept picture goes over it there too.
    val blockedAvatar = titleBind.blockedChatAvatarSite()
        ?: throw PatchException("$NAMES_FEATURE: the chat title bar no longer reads its avatar view for a blocked account.")
    val title = mutableClassDefBy(CHAT_TITLE_BAR).findMutableMethodOf(titleBind)
    // Both sites come from the stock bind, so the later one goes in first.
    if (blockedAvatar.index < titleSite.index) {
        title.addChatTitleHook(titleSite)
        title.addBlockedChatAvatarHook(blockedAvatar)
    } else {
        title.addBlockedChatAvatarHook(blockedAvatar)
        title.addChatTitleHook(titleSite)
    }
}

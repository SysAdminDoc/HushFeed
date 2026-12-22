/*
 * Copyright 2026 Hushfeed contributors
 * https://github.com/SysAdminDoc/hushfeed
 */
package app.morphe.patches.tiktok.profile

import app.morphe.patcher.patch.PatchException
import app.morphe.patcher.patch.classDefBy
import app.morphe.patcher.patch.classDefByOrNull
import app.morphe.patcher.patch.mutableClassDefBy
import app.morphe.patcher.util.proxy.mutableTypes.MutableMethod
import app.morphe.patches.tiktok.misc.share.parameterRegister
import app.morphe.util.addInstructions
import app.morphe.util.addInstructionsWithLabels
import app.morphe.util.findMutableMethodOf
import app.morphe.util.getReference
import app.morphe.util.numberOfParameterRegisters
import com.android.tools.smali.dexlib2.AccessFlags
import com.android.tools.smali.dexlib2.Opcode
import com.android.tools.smali.dexlib2.iface.ClassDef
import com.android.tools.smali.dexlib2.iface.Field
import com.android.tools.smali.dexlib2.iface.Method
import com.android.tools.smali.dexlib2.iface.instruction.FiveRegisterInstruction
import com.android.tools.smali.dexlib2.iface.instruction.Instruction
import com.android.tools.smali.dexlib2.iface.instruction.OneRegisterInstruction
import com.android.tools.smali.dexlib2.iface.instruction.RegisterRangeInstruction
import com.android.tools.smali.dexlib2.iface.instruction.TwoRegisterInstruction
import com.android.tools.smali.dexlib2.iface.reference.FieldReference
import com.android.tools.smali.dexlib2.iface.reference.MethodReference
import com.android.tools.smali.dexlib2.iface.reference.StringReference
import com.android.tools.smali.dexlib2.iface.reference.TypeReference

private const val MESSAGE_EXTENSION = "Lapp/morphe/extension/tiktok/profile/LocalOtherProfiles;"
private const val SHARER_NAMES_EXTENSION = "Lapp/morphe/extension/tiktok/profile/LocalOtherProfileNames;"
private const val MESSAGE_FEATURE = "Local edits on other profiles"
internal const val MESSAGE_AVATAR_LOADER = "Lcom/ss/android/ugc/aweme/im/avatarloader/api/IDMAvatarLoader;"
internal const val MESSAGE_AVATAR_FACTORY = "Lcom/ss/android/ugc/aweme/im/avatarloader/impl/IMAvatarLoaderImpl;"
internal const val URL_MODEL = "Lcom/ss/android/ugc/aweme/base/model/UrlModel;"
/** What the load's account info prints before its account ID, in its toString. */
internal const val MESSAGE_AVATAR_UID_LABEL = ", uid="

/**
 * One kind of message avatar loader: the class IMAvatarLoaderImpl makes for a view, the field it
 * keeps that view in, and its loads. Every Inbox row, chat top bar and message picture is loaded
 * by one (ChatListIMBaseVH, the chat title bar, AvatarPowerCell and the rest).
 */
internal class MessageAvatarLoader(val type: ClassDef, val view: Field, val loads: List<MessageAvatarLoad>)

/** A load the loader's base leaves to it. [request] is set for the one-account load, whose request names that account. */
internal class MessageAvatarLoad(val method: Method, val request: Int?)

/**
 * The loaders IMAvatarLoaderImpl makes: each factory method that returns an IDMAvatarLoader takes
 * the view first and makes one class extending a base that implements IDMAvatarLoader.
 */
internal fun messageAvatarLoaders(classOf: (String) -> ClassDef?): List<MessageAvatarLoader>? {
    val factory = classOf(MESSAGE_AVATAR_FACTORY) ?: return null
    val makers = factory.methods.filter {
        it.returnType == MESSAGE_AVATAR_LOADER && it.parameterTypes.isNotEmpty() && it.implementation != null
    }
    if (makers.isEmpty()) return null
    return makers.map { maker ->
        val made = maker.implementation!!.instructions.filter { it.opcode == Opcode.NEW_INSTANCE }
            .mapNotNull { it.getReference<TypeReference>()?.type }.distinct()
            .mapNotNull(classOf)
            .singleOrNull { loader -> classOf(loader.superclass ?: "")?.interfaces?.contains(MESSAGE_AVATAR_LOADER) == true }
            ?: return null
        val viewType = maker.parameterTypes.first().toString()
        val view = made.fields.singleOrNull { !AccessFlags.STATIC.isSet(it.accessFlags) && it.type == viewType }
            ?: return null
        val base = classOf(made.superclass!!)!!
        val loads = base.methods.filter { AccessFlags.ABSTRACT.isSet(it.accessFlags) && it.returnType == "V" &&
            it.parameterTypes.any { type -> type.toString() == URL_MODEL } }.map { abstract ->
            val parameters = abstract.parameterTypes.map(CharSequence::toString)
            val own = made.methods.singleOrNull { it.name == abstract.name &&
                it.parameterTypes.map(CharSequence::toString) == parameters && it.implementation != null } ?: return null
            // The one-account load starts with the picture and ends with the request naming the account.
            val oneAccount = parameters.size >= 2 && parameters.first() == URL_MODEL && parameters.last().startsWith("L") &&
                parameters.last() != "Ljava/lang/String;" && parameters.dropLast(1).none { it == parameters.last() }
            MessageAvatarLoad(own, if (oneAccount) parameters.size - 1 else null)
        }
        if (loads.count { it.request != null } != 1) return null
        MessageAvatarLoader(made, view, loads)
    }
}

/**
 * The String field of the one-account load's request that holds the account ID: the request is
 * made from the loader's base and the account info, and copies the info's ID, which the info's
 * toString prints after [MESSAGE_AVATAR_UID_LABEL].
 */
internal fun messageAvatarRequestUid(request: ClassDef, classOf: (String) -> ClassDef?): FieldReference? {
    val made = request.methods.singleOrNull { it.name == "<init>" && it.parameterTypes.size == 2 } ?: return null
    val info = classOf(made.parameterTypes[1].toString()) ?: return null
    val printed = info.methods.singleOrNull { it.name == "toString" && it.parameterTypes.isEmpty() } ?: return null
    val code = printed.implementation!!.instructions.toList()
    val label = code.indexOfFirst { it.getReference<StringReference>()?.string == MESSAGE_AVATAR_UID_LABEL }
    if (label < 0) return null
    val infoUid = code.drop(label + 1).firstOrNull { it.opcode == Opcode.IGET_OBJECT }?.getReference<FieldReference>()
        ?.takeIf { it.definingClass == info.type && it.type == "Ljava/lang/String;" } ?: return null
    val copies = made.implementation!!.instructions.toList()
    val read = copies.indexOfFirst { it.opcode == Opcode.IGET_OBJECT && it.getReference<FieldReference>()?.let { field ->
        field.definingClass == infoUid.definingClass && field.name == infoUid.name } == true }
    if (read < 0) return null
    return copies.drop(read + 1).firstOrNull { it.opcode == Opcode.IPUT_OBJECT }?.getReference<FieldReference>()
        ?.takeIf { it.definingClass == request.type && it.type == "Ljava/lang/String;" }
}

/**
 * Local edits on other profiles, message avatars (#599): at the top of each load of every
 * message avatar loader, hands the extension the view it loads into and the account, so the kept
 * picture goes over the Inbox row, the chat's top bar and the chat's messages. A group's loads,
 * and the loads by a picture's address alone, hand no account and take ours off a reused view.
 */
internal fun hookMessageAvatars() {
    val loaders = messageAvatarLoaders { classDefByOrNull(it) }
        ?: throw PatchException("$MESSAGE_FEATURE: IMAvatarLoaderImpl no longer makes the message avatar loaders it did.")
    for (loader in loaders) {
        val mutable = mutableClassDefBy(loader.type.type)
        for (load in loader.loads) {
            val uid = load.request?.let { index ->
                val request = load.method.parameterTypes[index].toString()
                messageAvatarRequestUid(classDefBy(request)) { classDefByOrNull(it) }
                    ?: throw PatchException("$MESSAGE_FEATURE: $request no longer copies its account ID.")
            }
            mutable.findMutableMethodOf(load.method).addMessageAvatarHook(loader.view, load.request, uid)
        }
    }
}

/** The free locals a load's hook needs at entry: the view, and the account when the load has one. */
internal fun messageAvatarHookRegisters(request: Int?, uid: FieldReference?) = if (request == null || uid == null) 1 else 2

/**
 * At the top of a load, where nothing jumps: the loader's view, and the request's account or null.
 * A load with no account hands only the view, so it needs one free register (48.3.3's string
 * load in the second loader has just the one).
 */
internal fun MutableMethod.addMessageAvatarHook(view: Field, request: Int?, uid: FieldReference?) {
    val needed = messageAvatarHookRegisters(request, uid)
    if (implementation!!.registerCount - numberOfParameterRegisters < needed) {
        throw PatchException("$MESSAGE_FEATURE: $definingClass->$name has no $needed free registers.")
    }
    val view = """
        move-object/from16 v0, p0
        iget-object v0, v0, ${view.definingClass}->${view.name}:${view.type}
    """
    if (request == null || uid == null) {
        addInstructions(0, "$view\ninvoke-static { v0 }, $MESSAGE_EXTENSION->onAccountlessAvatar(Ljava/lang/Object;)V")
        return
    }
    addInstructionsWithLabels(
        0,
        """
            move-object/from16 v0, v${parameterRegister(request)}
            const/4 v1, 0x0
            if-eqz v0, :hushfeed_message_avatar_no_request
            iget-object v1, v0, ${uid.definingClass}->${uid.name}:Ljava/lang/String;
            :hushfeed_message_avatar_no_request
            $view
            invoke-static { v0, v1 }, $MESSAGE_EXTENSION->onMessageAvatar(Ljava/lang/Object;Ljava/lang/String;)V
        """,
    )
}

/** True when [this] puts a value in [register], the second half of a wide one included. */
private fun Instruction.writesTo(register: Int): Boolean {
    if (!opcode.setsRegister()) return false
    val target = (this as? OneRegisterInstruction)?.registerA ?: return false
    return target == register || (opcode.setsWideRegister() && target + 1 == register)
}

// ---- the chat's top bar when the other account blocked you ----

/** Where the chat title bar's bind has just read its avatar view for an account that blocked you. */
internal class BlockedChatAvatarSite(val index: Int, val view: Int, val scratch: Int)

/**
 * The chat title bar's IMUser bind ([chatTitleBind]) asks the account isBlocked and, when it is,
 * reads its AvatarComponentView and sets TikTok's "Account not found" picture on it, so no message
 * avatar loader runs and [hookMessageAvatars] never sees that chat (#599). The site is right after
 * that read, on the blocked branch only, where nothing jumps.
 */
internal fun Method.blockedChatAvatarSite(): BlockedChatAvatarSite? {
    val code = implementation?.instructions?.toList() ?: return null
    val asks = code.indices.singleOrNull { at ->
        code[at].getReference<MethodReference>()?.let {
            it.definingClass == IM_USER && it.name == "isBlocked" && it.parameterTypes.isEmpty() && it.returnType == "Z"
        } == true
    } ?: return null
    val answer = code.getOrNull(asks + 1)?.takeIf { it.opcode == Opcode.MOVE_RESULT } as? OneRegisterInstruction
        ?: return null
    val branch = code.getOrNull(asks + 2)?.takeIf { it.opcode == Opcode.IF_EQZ } as? OneRegisterInstruction
        ?: return null
    if (branch.registerA != answer.registerA) return null
    val read = code.getOrNull(asks + 3)?.takeIf { it.opcode == Opcode.IGET_OBJECT } ?: return null
    val field = read.getReference<FieldReference>() ?: return null
    if (field.type != AVATAR_COMPONENT_VIEW || field.definingClass != definingClass) return null
    val index = asks + 4
    val view = (read as TwoRegisterInstruction).registerA
    val user = implementation!!.registerCount - numberOfParameterRegisters + 1
    if (view > 15 || index >= code.size || jumpedTo(index) || code.any { it.writesTo(user) }) return null
    val scratch = freeLocalsAt(index, setOf(view)).firstOrNull() ?: return null
    return BlockedChatAvatarSite(index, view, scratch)
}

/** Hands the extension the avatar view and the IMUser before TikTok puts its "Account not found" picture up. */
internal fun MutableMethod.addBlockedChatAvatarHook(site: BlockedChatAvatarSite) {
    val user = implementation!!.registerCount - numberOfParameterRegisters + 1
    addInstructions(
        site.index,
        """
            move-object/from16 v${site.scratch}, v$user
            invoke-static { v${site.view}, v${site.scratch} }, $MESSAGE_EXTENSION->onBlockedChatAvatar(Ljava/lang/Object;Ljava/lang/Object;)V
        """,
    )
}

// ---- the bar over a video someone sent you in a chat ----

/** The view model of the bar over a video someone sent in a chat: the sharer's picture, name and a "Message" reply. */
internal const val SHARER_VIEW_MODEL = "Lcom/ss/android/ugc/aweme/feed/assem/sharer/VideoExposeSharerInformationVM;"
private const val SHARER_LOOKUP = "Lcom/ss/android/ugc/aweme/feed/model/AwemeBizExtKt;"

/** The view model's state maker: it builds the bar's state from the video's sharer. */
internal fun ClassDef.sharerStateMaker(): Method? = methods.singleOrNull {
    it.name == "paramSync2StateAccept" && !AccessFlags.STATIC.isSet(it.accessFlags) && it.implementation != null
}

/** The view model's sharer getter (48.3.3 `Qb3`): takes nothing and answers its video's sharer through AwemeBizExtKt.getSharer. */
internal fun ClassDef.sharerGetter(): Method? = methods.singleOrNull { method ->
    !AccessFlags.STATIC.isSet(method.accessFlags) && method.parameterTypes.isEmpty() && method.returnType == PROFILE_USER &&
        method.implementation?.instructions?.any { instruction ->
            instruction.getReference<MethodReference>()?.let { it.definingClass == SHARER_LOOKUP && it.name == "getSharer" } == true
        } == true
}

/** The state copy's call: the sharer's name and avatar registers it takes, a free local, and the view model's own register. */
internal class SharerStateSite(val index: Int, val name: Int, val avatar: Int, val scratch: Int, val self: Int)

/** The register a static call hands its [parameter]th argument in. */
private fun Instruction.staticArgument(call: MethodReference, parameter: Int): Int? {
    val slot = call.parameterTypes.take(parameter).sumOf { if (it.toString() == "J" || it.toString() == "D") 2 else 1 }
    return when (this) {
        is RegisterRangeInstruction -> startRegister + slot
        is FiveRegisterInstruction -> listOf(registerC, registerD, registerE, registerF, registerG).take(registerCount).getOrNull(slot)
        else -> null
    }
}

/**
 * The state maker reads the sharer's nickname and avatar thumb into two registers and hands them,
 * with the state, to the state class's copy: one static call whose first parameter and answer are
 * the state class, a String second and a UrlModel fourth. The bar's name, its "Message" reply
 * hint and its picture all come from that state. The site is the call itself, where nothing jumps.
 */
internal fun Method.sharerStateSite(): SharerStateSite? {
    val code = implementation?.instructions?.toList() ?: return null
    val copies = code.indices.filter { at ->
        code[at].opcode in setOf(Opcode.INVOKE_STATIC, Opcode.INVOKE_STATIC_RANGE) &&
            code[at].getReference<MethodReference>()?.let { call ->
                val parameters = call.parameterTypes.map(CharSequence::toString)
                parameters.size > 3 && parameters[0] == call.returnType && call.definingClass == call.returnType &&
                    parameters[1] == "Ljava/lang/String;" && parameters[3] == URL_MODEL
            } == true
    }
    val index = copies.singleOrNull() ?: return null
    val call = code[index].getReference<MethodReference>()!!
    val name = code[index].staticArgument(call, 1) ?: return null
    val avatar = code[index].staticArgument(call, 3) ?: return null
    // Each was last put there by the sharer's own getter.
    fun readFrom(register: Int, getter: String): Boolean {
        val write = (index - 1 downTo 1).firstOrNull { code[it].writesTo(register) } ?: return false
        return code[write].opcode == Opcode.MOVE_RESULT_OBJECT && code[write - 1].getReference<MethodReference>()?.let {
            it.definingClass == PROFILE_USER && it.name == getter && it.parameterTypes.isEmpty()
        } == true
    }
    if (!readFrom(name, "getNickname") || !readFrom(avatar, "getAvatarThumb")) return null
    val self = implementation!!.registerCount - numberOfParameterRegisters
    if (name > 15 || avatar > 15 || jumpedTo(index) || code.any { it.writesTo(self) }) return null
    val scratch = freeLocalsAt(index, setOf(name, avatar)).firstOrNull() ?: return null
    return SharerStateSite(index, name, avatar, scratch, self)
}

/**
 * Right before the copy: asks the view model for its sharer, then hands the extension the sharer
 * with the avatar and then with the name, and passes on what comes back. Only the state's copy
 * changes; the sharer's own model keeps the real name and picture.
 */
internal fun MutableMethod.addSharerStateHook(site: SharerStateSite, getter: Method) {
    val sharer = site.scratch
    addInstructions(
        site.index,
        """
            move-object/from16 v$sharer, v${site.self}
            invoke-virtual { v$sharer }, ${getter.definingClass}->${getter.name}()$PROFILE_USER
            move-result-object v$sharer
            invoke-static { v$sharer, v${site.name}, v${site.avatar} }, $MESSAGE_EXTENSION->sharerAvatar(Ljava/lang/Object;Ljava/lang/String;Ljava/lang/Object;)Ljava/lang/Object;
            move-result-object v${site.avatar}
            check-cast v${site.avatar}, $URL_MODEL
            invoke-static { v$sharer, v${site.name} }, $SHARER_NAMES_EXTENSION->sharerName(Ljava/lang/Object;Ljava/lang/String;)Ljava/lang/String;
            move-result-object v${site.name}
        """,
    )
}

/**
 * Local edits on other profiles, a video someone sent you in a chat (#599): the bar over it shows
 * the sharer's picture and name, and its reply box says "Message" and that name. All three come
 * from the state the view model builds, so the kept name and picture go in there.
 */
internal fun hookSharerBar() {
    val owner = classDefBy(SHARER_VIEW_MODEL)
    val maker = owner.sharerStateMaker()
        ?: throw PatchException("$MESSAGE_FEATURE: the shared video bar has no single state maker.")
    val getter = owner.sharerGetter()
        ?: throw PatchException("$MESSAGE_FEATURE: the shared video bar has no single sharer getter.")
    val site = maker.sharerStateSite()
        ?: throw PatchException("$MESSAGE_FEATURE: the shared video bar no longer hands its sharer's name and picture to one state copy.")
    mutableClassDefBy(SHARER_VIEW_MODEL).findMutableMethodOf(maker).addSharerStateHook(site, getter)
}

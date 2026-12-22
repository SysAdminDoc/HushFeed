/*
 * Copyright 2026 Hushfeed contributors
 * https://github.com/SysAdminDoc/hushfeed
 */
package app.morphe.patches.tiktok.misc.inbox

import app.morphe.patcher.Fingerprint
import app.morphe.patcher.patch.PatchException
import app.morphe.patcher.patch.mutableClassDefBy
import app.morphe.patcher.util.proxy.mutableTypes.MutableMethod
import app.morphe.util.addInstruction
import app.morphe.util.getReference
import com.android.tools.smali.dexlib2.AccessFlags
import com.android.tools.smali.dexlib2.iface.ClassDef
import com.android.tools.smali.dexlib2.iface.Method
import com.android.tools.smali.dexlib2.iface.reference.FieldReference
import com.android.tools.smali.dexlib2.iface.reference.MethodReference

internal const val BLOCK_NOTICES = "Lapp/morphe/extension/tiktok/inbox/BlockNotices;"

/** One contact as TikTok's server answers it, and the part of it that says who blocked whom. */
internal const val CONTACT_INFO = "Lcom/ss/android/ugc/aweme/im/contacts/api/model/IMUserBaseInfo;"
internal const val CONTACT_BLOCKS = "Lcom/ss/android/ugc/aweme/im/contacts/api/model/BlockInfo;"

/** The profile page's view model, and the answer it draws the page from. */
internal const val PROFILE_VIEW_MODEL = "Lcom/ss/android/ugc/profile/platform/base/viewmodel/ProfilePlatformViewModel;"
internal const val PROFILE_ANSWER = "Lcom/ss/android/ugc/profile/platform/base/data/ProfileUser;"
private const val PROFILE_MODEL = "Lcom/ss/android/ugc/aweme/profile/model/User;"

/**
 * TikTok's writer of one contact into its contacts file: it turns the contact into a row, which is
 * the only place both the block and the sorting letter are read together. Every answer that reaches
 * the file goes through it, one at a time.
 */
internal object ContactWriterFingerprint : Fingerprint(
    returnType = "Ljava/lang/Object;",
    parameters = listOf(CONTACT_INFO, "L"),
    custom = { method, _ ->
        val references = method.implementation?.instructions?.toList().orEmpty()
        !AccessFlags.STATIC.isSet(method.accessFlags) &&
            references.any { it.getReference<FieldReference>()?.let { field -> field.definingClass == CONTACT_BLOCKS && field.name == "blockedBy" } == true } &&
            references.any { it.getReference<MethodReference>()?.let { call -> call.definingClass == CONTACT_INFO && call.name == "getSortWeight" } == true }
    },
)

/** Where the profile page takes in its answer: why it was loaded, the answer, how, the account and where from. */
internal fun profileAnswerIn(viewModel: ClassDef): Method? = viewModel.methods.singleOrNull {
    !AccessFlags.STATIC.isSet(it.accessFlags) && it.returnType == "V" && it.implementation != null &&
        it.parameterTypes.map(CharSequence::toString).let { types ->
            types.size == 5 && types[0] == "Ljava/lang/String;" && types[1] == PROFILE_ANSWER &&
                types[3] == PROFILE_MODEL && types[4] == "Ljava/lang/String;"
        }
}

/** Hands [BLOCK_NOTICES] the contact before it's written over what the file said until now. */
internal fun MutableMethod.noteContactAnswer() {
    val contact = implementation!!.registerCount - 2
    addInstruction(0, "invoke-static/range { v$contact .. v$contact }, $BLOCK_NOTICES->contactAnswered(Ljava/lang/Object;)V")
}

/** Hands [BLOCK_NOTICES] the profile's answer as it arrives. */
internal fun MutableMethod.noteProfileAnswer() {
    val answer = implementation!!.registerCount - 4
    addInstruction(0, "invoke-static/range { v$answer .. v$answer }, $BLOCK_NOTICES->profileAnswered(Ljava/lang/Object;)V")
}

/** Both methods, found before anything is written. */
internal class BlockNoticeHooks(val contact: MutableMethod, val profile: MutableMethod)

internal fun blockNoticeHooks(patch: String): BlockNoticeHooks {
    val viewModel = mutableClassDefBy(PROFILE_VIEW_MODEL)
    val profile = profileAnswerIn(viewModel)?.let { found ->
        viewModel.methods.single { it.name == found.name && it.parameterTypes == found.parameterTypes }
    } ?: throw PatchException("$patch: the profile page takes in its answer another way.")
    return BlockNoticeHooks(ContactWriterFingerprint.method, profile)
}

internal fun BlockNoticeHooks.install() {
    contact.noteContactAnswer()
    profile.noteProfileAnswer()
}

/*
 * Copyright 2026 Hushfeed contributors
 * https://github.com/SysAdminDoc/hushfeed
 */
package app.morphe.patches.tiktok.interaction.feedtext

import app.morphe.patcher.patch.PatchException
import app.morphe.patcher.util.proxy.mutableTypes.MutableMethod
import app.morphe.patches.tiktok.misc.optimizer.isBranchTarget
import app.morphe.util.addInstruction
import app.morphe.util.getReference
import com.android.tools.smali.dexlib2.Opcode
import com.android.tools.smali.dexlib2.iface.ClassDef
import com.android.tools.smali.dexlib2.iface.Method
import com.android.tools.smali.dexlib2.iface.instruction.FiveRegisterInstruction
import com.android.tools.smali.dexlib2.iface.reference.FieldReference
import com.android.tools.smali.dexlib2.iface.reference.MethodReference
import com.android.tools.smali.dexlib2.iface.reference.TypeReference

internal const val LANDSCAPE_DESCRIPTION = "Lapp/morphe/extension/tiktok/feed/LandscapeDescription;"
internal const val LANDSCAPE_DESC_ASSEM = "Lcom/ss/android/ugc/aweme/feed/assem/desc/LandscapeDescAssem;"
internal const val LANDSCAPE_AVATAR_ASSEM =
    "Lcom/ss/android/ugc/aweme/feed/landscape/cell/assem/avatar/LandscapeAvatarAssem;"
private const val VIDEO_ITEM_PARAMS = "Lcom/ss/android/ugc/aweme/feed/model/VideoItemParams;"
private const val TEXT_VIEW = "Landroid/widget/TextView;"

/** The call that puts a set of lines in the full screen player's description, and its registers. */
internal data class LandscapeLines(val method: Method, val index: Int, val view: Int, val lines: Int)

/**
 * The player's description part makes one helper that keeps the folded and the full text. Its
 * `(folded)` method is the only one that hands either to the view.
 */
internal fun resolveLandscapeLines(classOf: (String) -> ClassDef?): LandscapeLines {
    fun fail(what: String): Nothing = throw PatchException("Feed text sizes: $what in the full screen player")
    val part = classOf(LANDSCAPE_DESC_ASSEM) ?: fail("no description part")
    val helper = part.methods.single { it.name == "onViewCreated" }.implementation!!.instructions
        .filter { it.opcode == Opcode.NEW_INSTANCE }
        .mapNotNull { classOf(it.getReference<TypeReference>()!!.type) }
        .singleOrNull { made -> made.fields.count { it.type == LAYOUT } == 2 } ?: fail("no description text")
    val found = helper.methods.filter { it.returnType == "V" && it.parameterTypes.map(CharSequence::toString) == listOf("Z") }
        .flatMap { method ->
            method.implementation?.instructions?.toList().orEmpty().mapIndexedNotNull { index, instruction ->
                val call = instruction.getReference<MethodReference>()
                if (instruction.opcode != Opcode.INVOKE_VIRTUAL || call?.returnType != "V" ||
                    call.parameterTypes.map(CharSequence::toString) != listOf(LAYOUT)) return@mapIndexedNotNull null
                val registers = instruction as FiveRegisterInstruction
                LandscapeLines(method, index, registers.registerC, registers.registerD)
            }
        }.singleOrNull() ?: fail("the description isn't written in one place")
    if (found.method.isBranchTarget(found.index + 1)) fail("something jumps past the description's text")
    return found
}

/** The video text color and backdrop go on once the view has the lines. */
internal fun MutableMethod.styleLandscapeLines(lines: LandscapeLines) {
    addInstruction(lines.index + 1, "invoke-static { v${lines.view}, v${lines.lines} }, " +
        "$LANDSCAPE_DESCRIPTION->lines(Landroid/view/View;Landroid/text/Layout;)V")
}

/** The call that writes the creator's name beside the full screen player's avatar. */
internal data class LandscapeName(val method: Method, val index: Int, val view: Int)

/** The avatar part binds a video in one method, which writes the name into its one text view. */
internal fun resolveLandscapeName(classOf: (String) -> ClassDef?): LandscapeName {
    fun fail(what: String): Nothing = throw PatchException("Feed text sizes: $what in the full screen player")
    val part = classOf(LANDSCAPE_AVATAR_ASSEM) ?: fail("no avatar part")
    val field = part.fields.singleOrNull { it.type == TEXT_VIEW } ?: fail("no name beside the avatar")
    val found = part.methods.filter {
        it.returnType == "V" && it.parameterTypes.map(CharSequence::toString) == listOf(VIDEO_ITEM_PARAMS)
    }.flatMap { method ->
        val code = method.implementation?.instructions?.toList().orEmpty()
        if (code.none { it.getReference<FieldReference>()?.let { read -> read.name == field.name && read.type == TEXT_VIEW } == true }) {
            return@flatMap emptyList()
        }
        code.mapIndexedNotNull { index, instruction ->
            val call = instruction.getReference<MethodReference>()
            if (instruction.opcode != Opcode.INVOKE_VIRTUAL || call?.definingClass != TEXT_VIEW || call.name != "setText") null
            else LandscapeName(method, index, (instruction as FiveRegisterInstruction).registerC)
        }
    }.singleOrNull() ?: fail("the creator's name isn't written in one place")
    if (found.method.isBranchTarget(found.index)) fail("something jumps to the creator's name")
    return found
}

/** Styled right before the text goes in: what follows is where a missing view jumps to. */
internal fun MutableMethod.styleLandscapeName(name: LandscapeName) {
    addInstruction(name.index, "invoke-static { v${name.view} }, $LANDSCAPE_DESCRIPTION->name($TEXT_VIEW)V")
}

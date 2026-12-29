/*
 * Copyright 2026 Hushfeed contributors
 * https://github.com/SysAdminDoc/hushfeed
 */
package app.morphe.patches.tiktok.misc.navigation

import app.morphe.util.getReference
import com.android.tools.smali.dexlib2.Opcode
import com.android.tools.smali.dexlib2.iface.ClassDef
import com.android.tools.smali.dexlib2.iface.Method
import com.android.tools.smali.dexlib2.iface.instruction.FiveRegisterInstruction
import com.android.tools.smali.dexlib2.iface.instruction.Instruction
import com.android.tools.smali.dexlib2.iface.instruction.NarrowLiteralInstruction
import com.android.tools.smali.dexlib2.iface.instruction.OffsetInstruction
import com.android.tools.smali.dexlib2.iface.instruction.OneRegisterInstruction
import com.android.tools.smali.dexlib2.iface.instruction.RegisterRangeInstruction
import com.android.tools.smali.dexlib2.iface.reference.FieldReference
import com.android.tools.smali.dexlib2.iface.reference.MethodReference

internal const val BOTTOM_TAB_PICTURES_EXTENSION = "Lapp/morphe/extension/tiktok/navigation/BottomTabPictures;"
internal const val HOME_TAB = "Lcom/ss/android/ugc/aweme/homepage/ui/view/tab/bottom/hometab/HomeTabProtocol;"
internal const val PICTURE_LOADER = "Lcom/ss/android/ugc/aweme/homepage/ui/inflate/PreDrawableInflate;"

private fun MethodReference.smali() = "$definingClass->$name(${parameterTypes.joinToString("")})$returnType"

private fun Method.code() = implementation?.instructions?.toList().orEmpty()

private fun Instruction.resource() = (this as? NarrowLiteralInstruction)?.narrowLiteral?.takeIf { it ushr 24 == 0x7f }

/** Two pictures of a tab, and every resource loaded in the same method, some of which have readable names. */
internal class TabPictures(val first: Int, val second: Int, private val loaded: List<Int>) {
    override fun toString() = (listOf(first, second) + loaded).joinToString(",")
}

/** A constructor TikTok gives a tab's icon in four states: open and closed, each light and dark. It has more than one. */
private fun MethodReference.takesFourIcons() = name == "<init>" && parameterTypes.size > 4 &&
    parameterTypes.take(4).distinct().size == 1 && parameterTypes[4].toString() == "Ljava/lang/Integer;"

/** The closed and the open picture for light screens in each set of icons, then Create's light and dark ones. */
internal fun tabPictures(classBy: (String) -> ClassDef?, callers: (String) -> List<ClassDef>): List<TabPictures> {
    val fourIcons = classBy(HOME_TAB)?.methods?.toList().orEmpty().flatMap { it.code() }
        .mapNotNull { it.getReference<MethodReference>() }.firstOrNull { it.takesFourIcons() } ?: return emptyList()
    val loaders = classBy(PICTURE_LOADER)?.methods?.toList().orEmpty().filter {
        it.returnType == DRAWABLE && it.parameterTypes.map(CharSequence::toString) == listOf("I", "Landroid/content/Context;")
    }.map { it.smali() }
    return callers(fourIcons.smali()).flatMap { it.methods }.flatMap { it.iconSets(fourIcons) } +
        loaders.flatMap(callers).distinctBy { it.type }.flatMap { it.methods }.flatMap { it.createPictures(loaders) }
}

private const val DRAWABLE = "Landroid/graphics/drawable/Drawable;"

private fun Method.iconSets(fourIcons: MethodReference): List<TabPictures> {
    val code = code()
    val loaded = code.mapNotNull { it.resource() }
    return code.indices.filter { index ->
        code[index].getReference<MethodReference>()?.let { it.definingClass == fourIcons.definingClass && it.takesFourIcons() } == true
    }.mapNotNull { call ->
        // Only what runs straight into the call: past a branch, a register may hold another set's icon.
        val start = (call - 1 downTo 0).firstOrNull { code[it] is OffsetInstruction || !code[it].opcode.canContinue() } ?: -1
        val block = code.subList(start + 1, call)
        val icons = code[call].arguments().drop(1)
        val open = block.iconIn(icons[0]) ?: return@mapNotNull null
        val closed = block.iconIn(icons[2]) ?: return@mapNotNull null
        TabPictures(closed, open, loaded)
    }
}

/** The picture the icon in [register] was made with. */
private fun List<Instruction>.iconIn(register: Int): Int? {
    val made = indexOfLast {
        it.getReference<MethodReference>()?.name == "<init>" && it.arguments().firstOrNull() == register
    }
    if (made < 0) return null
    val picture = this[made].arguments().getOrNull(1) ?: return null
    return subList(0, made).lastOrNull {
        it.opcode.setsRegister() && (it as? OneRegisterInstruction)?.registerA == picture
    }?.resource()
}

private fun Instruction.arguments(): List<Int> = when (this) {
    is RegisterRangeInstruction -> List(registerCount) { startRegister + it }
    is FiveRegisterInstruction -> listOf(registerC, registerD, registerE, registerF, registerG).take(registerCount)
    else -> emptyList()
}

/** Create has one picture for each theme, picked by comparing the theme with LIGHT. */
private fun Method.createPictures(loaders: List<String>): List<TabPictures> {
    val code = code()
    if (returnType != DRAWABLE || code.none { it.getReference<MethodReference>()?.smali() in loaders }) return emptyList()
    val at = code.runningFold(0) { address, instruction -> address + instruction.codeUnits }
    val loaded = code.mapNotNull { it.resource() }
    return (1 until code.lastIndex).mapNotNull { index ->
        val compare = code[index]
        if (compare.opcode != Opcode.IF_NE || code[index - 1].getReference<FieldReference>()?.name != "LIGHT") return@mapNotNull null
        val light = code[index + 1].resource() ?: return@mapNotNull null
        val dark = code.getOrNull(at.indexOf(at[index] + (compare as OffsetInstruction).codeOffset))?.resource()
            ?: return@mapNotNull null
        TabPictures(light, dark, loaded)
    }
}

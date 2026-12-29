/*
 * Copyright 2026 Hushfeed contributors
 * https://github.com/SysAdminDoc/hushfeed
 */
package app.morphe.patches.tiktok.misc.commenttools

import app.morphe.patcher.patch.PatchException
import app.morphe.patcher.patch.classDefByOrNull
import app.morphe.patcher.patch.mutableClassDefBy
import app.morphe.patcher.util.proxy.mutableTypes.MutableMethod
import app.morphe.patches.tiktok.misc.comment.COMMENT_CELL
import app.morphe.patches.tiktok.misc.optimizer.isBranchTarget
import app.morphe.patches.tiktok.shared.callThroughLocals
import app.morphe.patches.tiktok.shared.objectIn
import app.morphe.patches.tiktok.shared.valueIn
import app.morphe.util.addInstructions
import app.morphe.util.getReference
import com.android.tools.smali.dexlib2.Opcode
import com.android.tools.smali.dexlib2.iface.ClassDef
import com.android.tools.smali.dexlib2.iface.Method
import com.android.tools.smali.dexlib2.iface.instruction.FiveRegisterInstruction
import com.android.tools.smali.dexlib2.iface.instruction.RegisterRangeInstruction
import com.android.tools.smali.dexlib2.iface.instruction.TwoRegisterInstruction
import com.android.tools.smali.dexlib2.iface.reference.FieldReference
import com.android.tools.smali.dexlib2.iface.reference.MethodReference

internal const val PLAIN_MENTIONS_CLASS_DESCRIPTOR = "Lapp/morphe/extension/tiktok/comment/PlainMentions;"

private const val MENTION_COLOR_SETTER = "setMentionSpanColor"

/**
 * The comment text view the comment row hands its mention color to. TikTok Now has a text view
 * with a setter of the same name, so the class comes from the row's own call, never the name.
 */
internal fun ClassDef.mentionColorTextView(): String {
    val owners = methods.flatMap { method ->
        method.implementation?.instructions?.toList().orEmpty().mapNotNull {
            val call = it.getReference<MethodReference>() ?: return@mapNotNull null
            call.definingClass.takeIf {
                call.name == MENTION_COLOR_SETTER && call.returnType == "V" &&
                    call.parameterTypes.map { type -> type.toString() } == listOf("I")
            }
        }
    }.toSet()
    return owners.singleOrNull()
        ?: throw PatchException("Comment tools: the comment row hands its mention color to $owners, not one text view")
}

/** The field the text view keeps its mention color in, the one its setter writes. */
internal fun ClassDef.mentionColorField(): FieldReference {
    val setter = methods.singleOrNull {
        it.name == MENTION_COLOR_SETTER && it.parameterTypes.map { type -> type.toString() } == listOf("I")
    } ?: throw PatchException("Comment tools: $type has no one mention color setter")
    return setter.implementation?.instructions?.toList().orEmpty()
        .filter { it.opcode == Opcode.IPUT }
        .mapNotNull { it.getReference<FieldReference>() }
        .singleOrNull { it.definingClass == type && it.type == "I" }
        ?: throw PatchException("Comment tools: $type's mention color setter no longer keeps the color in one field")
}

/**
 * The spans an @name is drawn with: every class the text view builds with its mention color as
 * the last argument, read from the field on the instruction just before.
 */
internal fun ClassDef.mentionSpanClasses(color: FieldReference): Set<String> = methods.flatMap { method ->
    val body = method.implementation?.instructions?.toList().orEmpty()
    body.indices.drop(1).mapNotNull { index ->
        val read = body[index - 1]
        val call = body[index].getReference<MethodReference>() ?: return@mapNotNull null
        val field = read.getReference<FieldReference>()
        if (read.opcode != Opcode.IGET || field != color || call.name != "<init>" ||
            body[index].opcode !in setOf(Opcode.INVOKE_DIRECT, Opcode.INVOKE_DIRECT_RANGE)
        ) return@mapNotNull null
        val last = when (val invoke = body[index]) {
            is FiveRegisterInstruction -> listOf(invoke.registerC, invoke.registerD, invoke.registerE,
                invoke.registerF, invoke.registerG).take(invoke.registerCount).last()
            is RegisterRangeInstruction -> invoke.startRegister + invoke.registerCount - 1
            else -> -1
        }
        call.definingClass.takeIf {
            last == (read as TwoRegisterInstruction).registerA && call.parameterTypes.lastOrNull()?.toString() == "I"
        }
    }
}.toSet()

/** The field a span keeps the color it was built with in: where its constructor stores its last argument. */
internal fun ClassDef.spanColorField(): FieldReference {
    val constructor = methods.singleOrNull {
        it.name == "<init>" && it.parameterTypes.lastOrNull()?.toString() == "I"
    } ?: throw PatchException("Comment tools: the mention span $type has no one constructor taking its color")
    val body = constructor.implementation!!
    val colorRegister = body.registerCount - 1
    return body.instructions.toList()
        .filter { it.opcode == Opcode.IPUT && (it as TwoRegisterInstruction).registerA == colorRegister }
        .mapNotNull { it.getReference<FieldReference>() }
        .singleOrNull { it.definingClass == type }
        ?: throw PatchException("Comment tools: the mention span $type no longer keeps its color in one field")
}

/** Where the span's paint step reads its color, and the register the color lands in. */
internal fun Method.spanColorRead(color: FieldReference): Pair<Int, Int> {
    val body = implementation?.instructions?.toList().orEmpty()
    val reads = body.indices.filter {
        body[it].opcode == Opcode.IGET && body[it].getReference<FieldReference>() == color
    }
    val read = reads.singleOrNull()
        ?: throw PatchException("Comment tools: $definingClass->$name reads its color ${reads.size} times")
    return read to (body[read] as TwoRegisterInstruction).registerA
}

/**
 * Plain names in comments (#777): the @name span's paint step asks the switch for its color right
 * after reading the one it was built with. The span still darkens it while pressed, as before.
 */
internal fun MutableMethod.resolvePlainMentions(color: FieldReference): CommentToolsWrite {
    val (read, register) = spanColorRead(color)
    if (isBranchTarget(read + 1)) {
        throw PatchException("Comment tools: something in $definingClass->$name jumps past its color read")
    }
    val call = callThroughLocals(
        "Comment tools",
        "invoke-static",
        "$PLAIN_MENTIONS_CLASS_DESCRIPTOR->color(Landroid/text/TextPaint;I)I",
        false,
        objectIn("p1"),
        valueIn("v$register"),
    )
    return {
        addInstructions(
            read + 1,
            """
                $call
                move-result v$register
            """,
        )
    }
}

/** Every mention span the comment text view builds, each one's paint step resolved. */
internal fun resolvePlainMentions(): CommentToolsWrite {
    val row = classDefByOrNull(COMMENT_CELL) ?: throw PatchException("Comment tools: missing the comment row")
    val view = classDefByOrNull(row.mentionColorTextView())
        ?: throw PatchException("Comment tools: missing the comment text view")
    val spans = view.mentionSpanClasses(view.mentionColorField())
    if (spans.isEmpty()) throw PatchException("Comment tools: the comment text view builds no mention span")
    val writes = spans.map { span ->
        val owner = mutableClassDefBy(span)
        val paint = owner.methods.singleOrNull {
            it.name == "updateDrawState" && it.parameterTypes.map { type -> type.toString() } == listOf("Landroid/text/TextPaint;")
        } ?: throw PatchException("Comment tools: the mention span $span has no paint step")
        paint.resolvePlainMentions(owner.spanColorField())
    }
    return { writes.forEach { it() } }
}

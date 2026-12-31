/*
 * Copyright 2026 Hushfeed contributors
 * https://github.com/SysAdminDoc/hushfeed
 */
package app.morphe.patches.tiktok.interaction.resume

import app.morphe.patcher.Fingerprint
import app.morphe.patcher.patch.PatchException
import app.morphe.patcher.patch.classDefByOrNull
import app.morphe.patcher.util.proxy.mutableTypes.MutableMethod
import app.morphe.patches.tiktok.shared.requireLocals
import app.morphe.util.addInstructions
import app.morphe.util.getReference
import com.android.tools.smali.dexlib2.AccessFlags
import com.android.tools.smali.dexlib2.Opcode
import com.android.tools.smali.dexlib2.iface.ClassDef
import com.android.tools.smali.dexlib2.iface.Method
import com.android.tools.smali.dexlib2.iface.instruction.FiveRegisterInstruction
import com.android.tools.smali.dexlib2.iface.instruction.Instruction
import com.android.tools.smali.dexlib2.iface.instruction.NarrowLiteralInstruction
import com.android.tools.smali.dexlib2.iface.instruction.OneRegisterInstruction
import com.android.tools.smali.dexlib2.iface.instruction.TwoRegisterInstruction
import com.android.tools.smali.dexlib2.iface.reference.FieldReference
import com.android.tools.smali.dexlib2.iface.reference.MethodReference
import com.android.tools.smali.dexlib2.iface.reference.StringReference

private const val LITE_RESUME_PATCH = "Resume videos after scrolling"
private const val LITE_RESUME_EXTENSION = "Lapp/morphe/extension/tiktok/interaction/ResumeVideoAfterScrollPatch;"
private const val LITE_START_LABEL = "init_start_time_ms"

/**
 * TikTok Lite's player session pausing (`LX/28a;->pause()V`, "SimplifyPlayerImpl", on 47.8.2),
 * #860. Its stop, release and sleep all pause first, so this is the last look at where a video
 * was before a scroll, a stop or a release takes the session away.
 */
internal object LitePlayerPauseFingerprint : Fingerprint(
    name = "pause",
    returnType = "V",
    parameters = emptyList(),
    strings = listOf("SimplifyPlayerImpl, pause()"),
)

/**
 * The same session's prepare (`LILIILZ` on 47.8.2), handed the video's id. It keeps the id, resets
 * the count of times the video played to the end, and starts the engine at the position Lite's
 * own start map holds for that id, emptying the map as it goes.
 */
internal object LitePlayerPrepareFingerprint : Fingerprint(
    returnType = "V",
    parameters = listOf("L", "Ljava/lang/String;", "Z", "J", "Z"),
    strings = listOf("SimplifyPlayerImpl, prepareInternal, id = ", LITE_START_LABEL),
)

/** The session's end-of-video callback (`LX/28Y;->L()V` on 47.8.2), which counts each finish. */
internal object LitePlayerCompletionFingerprint : Fingerprint(
    returnType = "V",
    parameters = emptyList(),
    strings = listOf("VIDEO@", "PlayerCallback_COMPLETE"),
)

/**
 * Resume videos after scrolling on TikTok Lite (#860). Lite has no FeedPlayProgressContinueConfig
 * and no feed PlayerController, so neither of TikTok's hooks has anywhere to go. Its player
 * session has a start map of its own instead, which it fills when it puts a session to sleep: a
 * pause hands the extension the video's id, position, length and finish count, and a prepare lets
 * the extension put the kept position in that map before Lite reads it. Says whether both went
 * in; on a build that moved them, videos start over as Lite has them and the row stays hidden.
 */
internal fun hookLiteResume(): Boolean {
    val pause = LitePlayerPauseFingerprint.methodOrNull
    val prepare = LitePlayerPrepareFingerprint.methodOrNull
    val completion = LitePlayerCompletionFingerprint.methodOrNull
    if (pause == null || prepare == null || completion == null) {
        println("[$LITE_RESUME_PATCH] Left out TikTok Lite: no player pause, prepare or end-of-video callback found.")
        return false
    }
    val site = try {
        planLiteResume(pause, prepare, completion, classDefByOrNull(pause.definingClass))
    } catch (ex: PatchException) {
        println("[$LITE_RESUME_PATCH] ${ex.message?.removePrefix("$LITE_RESUME_PATCH: ")} Videos on TikTok Lite start over.")
        return false
    }
    site.hook()
    return true
}

/**
 * Where the Lite hooks go and what they read. [id] is the session's video id, [starts] Lite's
 * start map, [finishes] how many times the session's video has played to the end since its
 * prepare.
 */
internal class LiteResumeSite(
    val pause: MutableMethod,
    val prepare: MutableMethod,
    val id: FieldReference,
    val starts: FieldReference,
    val finishes: FieldReference,
)

/**
 * Reads the three fields off Lite's own code and checks everything the hooks lean on before
 * anything is written: the prepare and the pause belong to one session class, which answers
 * `getCurrentPosition()` and `getDuration()`; the prepare reads its start out of a static map by
 * the id field it writes; the end-of-video callback adds one to an int field of that class and
 * the prepare puts it back; and both methods have the locals the hooks write.
 */
internal fun planLiteResume(
    pause: MutableMethod,
    prepare: MutableMethod,
    completion: Method,
    player: ClassDef?,
): LiteResumeSite {
    fun fail(why: String): Nothing = throw PatchException("$LITE_RESUME_PATCH: $why")

    val session = pause.definingClass
    if (prepare.definingClass != session) fail("TikTok Lite's player prepare isn't on the class that pauses.")
    if (AccessFlags.STATIC.isSet(pause.accessFlags) || AccessFlags.STATIC.isSet(prepare.accessFlags)) {
        fail("TikTok Lite's player pause or prepare is static.")
    }
    if (player == null || player.type != session) fail("TikTok Lite's player class $session isn't in the app.")
    for (getter in listOf("getCurrentPosition", "getDuration")) {
        if (player.methods.none {
                it.name == getter && it.parameterTypes.isEmpty() && it.returnType == "J" &&
                    !AccessFlags.STATIC.isSet(it.accessFlags)
            }
        ) {
            fail("TikTok Lite's player has no $getter().")
        }
    }

    // The start map: the first HashMap.get after the start label, its key the session's id field.
    val code = prepare.implementation?.instructions?.toList() ?: fail("TikTok Lite's player prepare has no body.")
    val label = code.indexOfFirst { it.getReference<StringReference>()?.string == LITE_START_LABEL }
    val get = (label + 1 until code.size).firstOrNull { index ->
        code[index].getReference<MethodReference>()?.let {
            it.definingClass == "Ljava/util/HashMap;" && it.name == "get" && it.parameterTypes.size == 1
        } == true
    } ?: fail("TikTok Lite's player prepare doesn't read its start out of a map.")
    val call = code[get] as FiveRegisterInstruction
    val starts = code.getOrNull(code.liteWriterOf(call.registerC, get))
        ?.takeIf { it.opcode == Opcode.SGET_OBJECT }
        ?.getReference<FieldReference>()
        ?.takeIf { it.type == "Ljava/util/HashMap;" }
        ?: fail("TikTok Lite's start map isn't a static HashMap.")
    val id = code.getOrNull(code.liteWriterOf(call.registerD, get))
        ?.takeIf { it.opcode == Opcode.IGET_OBJECT }
        ?.getReference<FieldReference>()
        ?.takeIf { it.definingClass == session && it.type == "Ljava/lang/String;" }
        ?: fail("TikTok Lite's start map isn't read by the session's id.")
    if (code.none { it.opcode == Opcode.IPUT_OBJECT && it.getReference<FieldReference>() == id }) {
        fail("TikTok Lite's player prepare doesn't keep the id it reads the start by.")
    }

    // The finish count: the one int field of the session the end-of-video callback adds one to.
    val done = completion.implementation?.instructions?.toList()
        ?: fail("TikTok Lite's end-of-video callback has no body.")
    val counted = done.indices.mapNotNull { index ->
        val add = done[index]
        if (add.opcode != Opcode.ADD_INT_LIT8 || (add as NarrowLiteralInstruction).narrowLiteral != 1) {
            return@mapNotNull null
        }
        val read = done.getOrNull(index - 1)?.takeIf { it.opcode == Opcode.IGET }?.getReference<FieldReference>()
        val write = done.getOrNull(index + 1)?.takeIf { it.opcode == Opcode.IPUT }?.getReference<FieldReference>()
        read?.takeIf { it == write && it.definingClass == session && it.type == "I" }
    }.distinct()
    val finishes = counted.singleOrNull()
        ?: fail("expected TikTok Lite's end-of-video callback to count finishes in one field of $session, found ${counted.size}.")
    if (code.none { it.opcode == Opcode.IPUT && it.getReference<FieldReference>() == finishes }) {
        fail("TikTok Lite's player prepare doesn't reset the finish count.")
    }

    // The pause names p0 in four-bit forms and writes v0 to v5; the prepare writes v0 and v1.
    pause.requireLocals(LITE_RESUME_PATCH, 6)
    prepare.requireLocals(LITE_RESUME_PATCH, 2)
    if (pause.implementation!!.registerCount - 1 > 15) {
        fail("TikTok Lite's player pause keeps this above v15, where the hook's reads can't name it.")
    }

    return LiteResumeSite(pause, prepare, id, starts, finishes)
}

/** Writes the two Lite hooks, both at their method's first instruction. */
internal fun LiteResumeSite.hook() {
    val session = pause.definingClass
    pause.addInstructions(
        0,
        """
            iget-object v0, p0, ${id.smali()}
            invoke-virtual {p0}, $session->getCurrentPosition()J
            move-result-wide v1
            invoke-virtual {p0}, $session->getDuration()J
            move-result-wide v3
            iget v5, p0, ${finishes.smali()}
            invoke-static/range {v0 .. v5}, $LITE_RESUME_EXTENSION->recordLitePosition(Ljava/lang/String;JJI)V
        """,
    )
    // p2 is the id: p0 is the session and p1 the player options. It sits above v15, so it's moved.
    prepare.addInstructions(
        0,
        """
            sget-object v0, ${starts.smali()}
            move-object/from16 v1, p2
            invoke-static {v0, v1}, $LITE_RESUME_EXTENSION->queueLiteStart(Ljava/util/Map;Ljava/lang/String;)V
        """,
    )
}

/** The nearest instruction above [index] that writes [register] as its first register, or -1. */
private fun List<Instruction>.liteWriterOf(register: Int, index: Int): Int {
    for (i in index - 1 downTo 0) {
        val instruction = this[i]
        val written = when (instruction) {
            is OneRegisterInstruction -> instruction.registerA
            is TwoRegisterInstruction -> instruction.registerA
            else -> continue
        }
        if (written == register && instruction.opcode.setsRegister()) return i
    }
    return -1
}

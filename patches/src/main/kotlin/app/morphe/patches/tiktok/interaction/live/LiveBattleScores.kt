/*
 * Copyright 2026 Hushfeed contributors
 * https://github.com/SysAdminDoc/hushfeed
 */
package app.morphe.patches.tiktok.interaction.live

import app.morphe.patcher.Fingerprint
import app.morphe.patcher.patch.PatchException
import app.morphe.patcher.patch.classDefByOrNull
import app.morphe.patcher.patch.mutableClassDefBy
import app.morphe.patcher.util.proxy.mutableTypes.MutableMethod
import app.morphe.patches.tiktok.misc.optimizer.isBranchTarget
import app.morphe.util.addInstructions
import app.morphe.util.findMutableMethodOf
import com.android.tools.smali.dexlib2.AccessFlags
import com.android.tools.smali.dexlib2.Opcode
import com.android.tools.smali.dexlib2.iface.ClassDef
import com.android.tools.smali.dexlib2.iface.Method
import com.android.tools.smali.dexlib2.iface.instruction.FiveRegisterInstruction
import com.android.tools.smali.dexlib2.iface.instruction.OneRegisterInstruction
import com.android.tools.smali.dexlib2.iface.instruction.ReferenceInstruction
import com.android.tools.smali.dexlib2.iface.instruction.TwoRegisterInstruction
import com.android.tools.smali.dexlib2.iface.reference.FieldReference
import com.android.tools.smali.dexlib2.iface.reference.MethodReference

private const val BATTLE_SCORE_EXTENSION = "Lapp/morphe/extension/tiktok/live/LiveControls;"
private const val BATTLE_SCORE_VIEW = "Lcom/bytedance/tux/input/TuxTextView;"

/**
 * A LIVE battle's high score rule as the server sends it (BattleInfoResponse.fuzzyDisplayConfigV2),
 * real-named on 47.9.3: whether viewers see big scores capped (normalControlApplied), from which
 * score (threshold) and who still sees them whole (originDisplayToUserList).
 */
internal const val HIGH_SCORE_CONTROL_CFG =
    "Lcom/bytedance/android/livesdkapi/depend/model/live/match/HighScoreControlCfg;"

/** The rule's wire decoder, real-named on every build like the rule itself. */
internal const val HIGH_SCORE_CONTROL_CFG_DECODER =
    "Lcom/bytedance/android/livesdkapi/depend/model/live/match/_HighScoreControlCfg_ProtoDecoder;"

/**
 * Where the high score rule is read off the wire (_HighScoreControlCfg_ProtoDecoder.LIZLLL on
 * 48.2.3), for every battle message and response that carries one: the battle info, the battle
 * message and the supporters' (LinkMicBattleArmiesMessage). The supporters list is a Lynx page
 * handed those decoded messages whole, and it reads normal_control_applied itself, so the rule is
 * cleared here, before anything reads it (#552). The only writer of the field in the app.
 */
internal object HighScoreRuleDecodeFingerprint : Fingerprint(
    definingClass = HIGH_SCORE_CONTROL_CFG_DECODER,
    returnType = HIGH_SCORE_CONTROL_CFG,
    accessFlags = listOf(AccessFlags.PUBLIC, AccessFlags.STATIC),
    custom = { method, _ -> method.parameterTypes.size == 1 },
)

/**
 * Where a battle's score bar takes the server's high score rule (X.18G8.LJIILL on 48.0.2). It
 * builds the small (capped, threshold) class every battle score view reads from it, the one that
 * turns a score past the threshold into "1M+" style text, and hands it to the co-host windows.
 */
internal object BattleHighScoreRuleFingerprint : Fingerprint(
    returnType = "V",
    parameters = listOf(HIGH_SCORE_CONTROL_CFG),
    strings = listOf("hit_high_score_modifications"),
)

/**
 * The notice a battle posts when a score gets very high (X.18Kk.LJIIIIZZ on 48.0.2). With the rule
 * applied it picks the notice text written for viewers, which leaves the number out, over the one
 * with it.
 */
internal object BattleHighScoreNoticeFingerprint : Fingerprint(
    returnType = "V",
    strings = listOf("handleBattleExtremeHighScoreNoticeMessage"),
    custom = { method, _ -> highScoreRuleRead(method) != null },
)

/**
 * The battle bar's score writer (X.18Kk.LIZ on 48.0.2): a score of a million or more is written
 * as "1M+" unless its last parameter says to show it whole, which TikTok sets for the host.
 */
internal object BattleScoreTextFingerprint : Fingerprint(
    returnType = "V",
    parameters = listOf("J", "Landroid/widget/TextView;", "Z"),
    strings = listOf("1M+"),
)

/**
 * A co-host window's score writer (X.1869.z0 on 48.0.2): the same "1M+" from a million on,
 * unless the window's own flag, read first thing, says to show it whole.
 */
internal object CoHostScoreTextFingerprint : Fingerprint(
    returnType = "V",
    strings = listOf("1M+"),
    // 48.3.2 puts the view first. The flag is still read from the receiver.
    custom = { method, _ ->
        val params = method.parameterTypes.map(CharSequence::toString)
        params == listOf("J", BATTLE_SCORE_VIEW) || params == listOf(BATTLE_SCORE_VIEW, "J")
    },
)

/** A boolean a hook rewrites: the register holding it at [index], where the hook goes in. */
internal data class BattleFlag(val index: Int, val register: Int)

private fun Method.code() = implementation?.instructions?.toList() ?: emptyList()

/**
 * The type of the (capped, threshold) class the rule method builds with a (ZJ)V constructor. 48.2.1
 * builds it in a static helper the rule hands the rule to (X.1ADx.LJIIJ), so when the rule builds
 * none itself, the static calls it makes with the rule as their first argument are read instead.
 */
internal fun battleScoreCapType(rule: Method, resolve: (MethodReference) -> Method? = { null }): String {
    fun built(method: Method) = method.code().mapNotNull { instruction ->
        if (instruction.opcode != Opcode.INVOKE_DIRECT) return@mapNotNull null
        val call = (instruction as ReferenceInstruction).reference as MethodReference
        call.definingClass.takeIf {
            call.name == "<init>" && call.returnType == "V" &&
                call.parameterTypes.map(CharSequence::toString) == listOf("Z", "J")
        }
    }.distinct()
    val types = built(rule).ifEmpty {
        rule.code().mapNotNull { instruction ->
            if (instruction.opcode != Opcode.INVOKE_STATIC) return@mapNotNull null
            ((instruction as ReferenceInstruction).reference as MethodReference)
                .takeIf { it.parameterTypes.firstOrNull()?.toString() == HIGH_SCORE_CONTROL_CFG }
        }.distinct().mapNotNull(resolve).flatMap(::built).distinct()
    }
    return types.singleOrNull()
        ?: throw PatchException("LIVE controls: expected one battle score cap in the high score rule, found ${types.size}")
}

/** The cap's (ZJ)V constructor in [cap]. */
internal fun battleScoreCapInit(cap: ClassDef): Method =
    cap.methods.singleOrNull {
        it.name == "<init>" && it.parameterTypes.map(CharSequence::toString) == listOf("Z", "J")
    } ?: throw PatchException("LIVE controls: the battle score cap's constructor wasn't found in ${cap.type}")

/** The constructor's store of its capped flag: the hook goes right before it, on its register. */
internal fun battleScoreCapStore(init: Method): BattleFlag {
    val code = init.code()
    val stores = code.indices.filter { index ->
        code[index].opcode == Opcode.IPUT_BOOLEAN &&
            ((code[index] as ReferenceInstruction).reference as FieldReference).definingClass == init.definingClass
    }
    val at = stores.singleOrNull()
        ?: throw PatchException("LIVE controls: expected one flag store in the battle score cap, found ${stores.size}")
    val register = (code[at] as TwoRegisterInstruction).registerA
    // The flag is the first parameter: p1, right after this.
    val first = init.implementation!!.registerCount - 4 + 1
    if (register != first) throw PatchException("LIVE controls: the battle score cap stores v$register, not its parameter")
    return checked(init, BattleFlag(at, register))
}

/** The notice's read of the rule's normalControlApplied: the hook goes right after it. */
internal fun highScoreRuleRead(method: Method): BattleFlag? {
    val code = method.code()
    val reads = code.indices.filter { index ->
        code[index].opcode == Opcode.IGET_BOOLEAN &&
            ((code[index] as ReferenceInstruction).reference as FieldReference).let {
                it.definingClass == HIGH_SCORE_CONTROL_CFG && it.name == "normalControlApplied"
            }
    }
    val at = reads.singleOrNull() ?: return null
    return BattleFlag(at + 1, (code[at] as TwoRegisterInstruction).registerA)
}

/** The decoder's store of normalControlApplied: the hook goes right before it, on its register. */
internal fun highScoreRuleWrite(decoder: Method): BattleFlag {
    val code = decoder.code()
    val writes = code.indices.filter { index ->
        code[index].opcode == Opcode.IPUT_BOOLEAN &&
            ((code[index] as ReferenceInstruction).reference as FieldReference).let {
                it.definingClass == HIGH_SCORE_CONTROL_CFG && it.name == "normalControlApplied"
            }
    }
    val at = writes.singleOrNull()
        ?: throw PatchException("LIVE controls: expected one high score rule store in its decoder, found ${writes.size}")
    return checked(decoder, BattleFlag(at, (code[at] as TwoRegisterInstruction).registerA))
}

/** The bar writer's "show it whole" parameter, its last: the hook goes first thing. */
internal fun battleScoreWholeParameter(writer: Method): BattleFlag {
    if (writer.parameterTypes.lastOrNull()?.toString() != "Z") {
        throw PatchException("LIVE controls: the battle score writer has no trailing flag")
    }
    return checked(writer, BattleFlag(0, writer.implementation!!.registerCount - 1))
}

/** The co-host writer's first instruction, its read of its own "show it whole" flag. */
internal fun coHostScoreWholeRead(writer: Method): BattleFlag {
    val first = writer.code().firstOrNull()
    val field = (first as? ReferenceInstruction)?.reference as? FieldReference
    if (first?.opcode != Opcode.IGET_BOOLEAN || field?.definingClass != writer.definingClass) {
        throw PatchException("LIVE controls: the co-host score writer doesn't start with its flag")
    }
    return checked(writer, BattleFlag(1, (first as TwoRegisterInstruction).registerA))
}

private fun checked(method: Method, flag: BattleFlag): BattleFlag {
    if (method.isBranchTarget(flag.index)) {
        throw PatchException("LIVE controls: a branch lands where the battle score hook goes in ${method.name}")
    }
    return flag
}

/**
 * Hands the boolean in [flag]'s register to the extension's [call], which answers the value the
 * method goes on with. The range form takes any register; the result goes back in the same one.
 */
internal fun MutableMethod.hookBattleFlag(flag: BattleFlag, call: String) {
    addInstructions(
        flag.index,
        """
            invoke-static/range {v${flag.register} .. v${flag.register}}, $BATTLE_SCORE_EXTENSION->$call(I)Z
            move-result v${flag.register}
        """,
    )
}

/**
 * Show exact battle scores (#495). A LIVE battle's server rule caps big scores for viewers: the
 * bar, the co-host windows and the supporter chips show "1M+" (or the threshold with a "+") while
 * the host sees the number. Each of TikTok's own answers is handed to the extension before it's
 * used: whether the cap applies (the cap class's constructor and the high score notice), and
 * whether a writer shows the score whole. The rule itself is handed over as it's decoded too,
 * since the supporters list reads it from the decoded messages (#552). Off, every answer comes
 * back as TikTok gave it. Everything is found and checked before anything is written.
 */
internal fun installBattleScoreHooks() {
    val decoder = HighScoreRuleDecodeFingerprint.originalMethod
    val decodedRule = highScoreRuleWrite(decoder)
    val rule = BattleHighScoreRuleFingerprint.originalMethod
    val capType = battleScoreCapType(rule) { call ->
        classDefByOrNull(call.definingClass)?.methods?.firstOrNull { it.name == call.name &&
            it.parameterTypes.map(CharSequence::toString) == call.parameterTypes.map(CharSequence::toString) && it.returnType == call.returnType }
    }
    val cap = mutableClassDefBy(capType)
    val capInit = battleScoreCapInit(cap)
    val capStore = battleScoreCapStore(capInit)
    val notice = BattleHighScoreNoticeFingerprint.originalMethod
    val noticeRead = highScoreRuleRead(notice)
        ?: throw PatchException("LIVE controls: the high score notice's rule read wasn't found")
    checked(notice, noticeRead)
    val barWriter = BattleScoreTextFingerprint.originalMethod
    val barWhole = battleScoreWholeParameter(barWriter)
    val coHostWriter = CoHostScoreTextFingerprint.originalMethod
    val coHostWhole = coHostScoreWholeRead(coHostWriter)

    HighScoreRuleDecodeFingerprint.method.hookBattleFlag(decodedRule, "battleScoreCap")
    cap.findMutableMethodOf(capInit).hookBattleFlag(capStore, "battleScoreCap")
    BattleHighScoreNoticeFingerprint.method.hookBattleFlag(noticeRead, "battleScoreCap")
    BattleScoreTextFingerprint.method.hookBattleFlag(barWhole, "battleScoreWhole")
    CoHostScoreTextFingerprint.method.hookBattleFlag(coHostWhole, "battleScoreWhole")
}

/** One host's side of a battle as the wire sends it, with its hidden Enigma scores (#509). */
internal const val BATTLE_USER_ARMIES = "Lcom/bytedance/android/livesdk/model/message/battle/BattleUserArmies;"

/** One team's side of a team battle as the wire sends it, with its hidden Enigma total (#509). */
internal const val BATTLE_TEAM_USER_ARMIES =
    "Lcom/bytedance/android/livesdkapi/depend/model/live/match/BattleTeamUserArmies;"

/** The start of the line a co-host window builds for TikTok's own log on each score update. */
internal const val ENIGMA_REVEAL_LINE = "updateScoreTextViewValue overall: isValidToRevealEnigmaScore="

/**
 * The wire decoder of one host's side of a battle (_BattleUserArmies_ProtoDecoder.LIZLLL on
 * 48.2.3), real-named like the side itself. Every battle message that carries supporters' scores
 * decodes them through it, a team's side included.
 */
internal object BattleUserArmiesDecodeFingerprint : Fingerprint(
    definingClass = "Lcom/bytedance/android/livesdk/model/message/battle/_BattleUserArmies_ProtoDecoder;",
    returnType = BATTLE_USER_ARMIES,
    accessFlags = listOf(AccessFlags.PUBLIC, AccessFlags.STATIC),
    custom = { method, _ -> method.parameterTypes.size == 1 },
)

/** The wire decoder of one team's side of a team battle (_BattleTeamUserArmies_ProtoDecoder.LIZLLL on 48.2.3). */
internal object BattleTeamUserArmiesDecodeFingerprint : Fingerprint(
    definingClass = "Lcom/bytedance/android/livesdkapi/depend/model/live/match/_BattleTeamUserArmies_ProtoDecoder;",
    returnType = BATTLE_TEAM_USER_ARMIES,
    accessFlags = listOf(AccessFlags.PUBLIC, AccessFlags.STATIC),
    custom = { method, _ -> method.parameterTypes.size == 1 },
)

/**
 * A co-host window's score update (X.0o0k.r2 on 48.3.2), given the score and the hidden Enigma
 * score. It writes TikTok's own log a line saying whether the hidden score may be revealed, whether
 * a periodic reveal runs and whether the viewer is an Enigma themselves.
 */
internal object CoHostEnigmaScoreFingerprint : Fingerprint(
    returnType = "V",
    parameters = listOf("J", "J"),
    strings = listOf(ENIGMA_REVEAL_LINE),
)

/** The decoder's one return: the hook goes right before it, on the decoded side's register. */
internal fun decodedBattleSide(decoder: Method): BattleFlag {
    if (decoder.implementation?.tryBlocks?.isNotEmpty() == true) {
        throw PatchException("LIVE controls: ${decoder.definingClass} decodes inside a try block")
    }
    val code = decoder.code()
    val returns = code.indices.filter { code[it].opcode == Opcode.RETURN_OBJECT }
    val at = returns.singleOrNull()
        ?: throw PatchException("LIVE controls: expected one return in ${decoder.definingClass}, found ${returns.size}")
    return checked(decoder, BattleFlag(at, (code[at] as OneRegisterInstruction).registerA))
}

/**
 * The co-host window's call that hands TikTok's log the reveal line: the hook goes right before
 * it, on the line's register.
 */
internal fun enigmaRevealLog(update: Method): BattleFlag {
    val code = update.code()
    val line = code.indexOfFirst {
        (it.opcode == Opcode.CONST_STRING || it.opcode == Opcode.CONST_STRING_JUMBO) &&
            (it as ReferenceInstruction).reference.toString() == ENIGMA_REVEAL_LINE
    }
    if (line < 0) throw PatchException("LIVE controls: the co-host window builds no reveal line")
    val log = (line + 1 until code.size).firstOrNull { index ->
        code[index].opcode == Opcode.INVOKE_STATIC &&
            ((code[index] as ReferenceInstruction).reference as MethodReference).let {
                it.returnType == "V" &&
                    it.parameterTypes.map(CharSequence::toString) == listOf("Ljava/lang/String;", "Ljava/lang/String;")
            }
    } ?: throw PatchException("LIVE controls: the co-host window never logs its reveal line")
    return checked(update, BattleFlag(log, (code[log] as FiveRegisterInstruction).registerD))
}

/** The co-host window's update is an instance method taking (long, long) whose first instruction no branch lands on. */
internal fun coHostEnigmaScoreEntry(update: Method): BattleFlag {
    if (AccessFlags.STATIC.isSet(update.accessFlags)) {
        throw PatchException("LIVE controls: the co-host window's score update is static")
    }
    // this is p0, the score p1 and p2, the hidden score p3 and p4.
    return checked(update, BattleFlag(0, update.implementation!!.registerCount - 5 + 1))
}

/** Hands the value in [at]'s register, of [type], to the extension's [call], which only reads it. */
internal fun MutableMethod.hookBattleLog(at: BattleFlag, call: String, type: String) {
    addInstructions(
        at.index,
        "invoke-static/range {v${at.register} .. v${at.register}}, $BATTLE_SCORE_EXTENSION->$call($type)V",
    )
}

/**
 * What a LIVE battle says about its hidden Enigma scores, written only while Log diagnostics is on
 * and changing nothing on screen (#509). Each host's and team's side is handed to the extension as
 * it comes off the wire, and each co-host window's score update with its score, its hidden score
 * and TikTok's own line on whether that may be revealed, so a capture can show whether TikTok has
 * a hidden score before the battle reveals it. Everything is found and checked before anything is
 * written.
 */
internal fun installBattleEnigmaLog() {
    val side = decodedBattleSide(BattleUserArmiesDecodeFingerprint.originalMethod)
    val team = decodedBattleSide(BattleTeamUserArmiesDecodeFingerprint.originalMethod)
    val update = CoHostEnigmaScoreFingerprint.originalMethod
    val entry = coHostEnigmaScoreEntry(update)
    val reveal = enigmaRevealLog(update)

    BattleUserArmiesDecodeFingerprint.method.hookBattleLog(side, "battleSideDecoded", "Ljava/lang/Object;")
    BattleTeamUserArmiesDecodeFingerprint.method.hookBattleLog(team, "battleTeamDecoded", "Ljava/lang/Object;")
    CoHostEnigmaScoreFingerprint.method.hookCoHostEnigmaScore(entry, reveal)
}

/**
 * The co-host window's two log hooks: its reveal line before TikTok logs it, then its score and
 * hidden score (the four registers from [entry]'s) first thing. The later site goes in first, so
 * the entry's insert doesn't move it.
 */
internal fun MutableMethod.hookCoHostEnigmaScore(entry: BattleFlag, reveal: BattleFlag) {
    hookBattleLog(reveal, "battleRevealLine", "Ljava/lang/String;")
    addInstructions(
        entry.index,
        "invoke-static/range {v${entry.register} .. v${entry.register + 3}}, " +
            "$BATTLE_SCORE_EXTENSION->battleWindowScore(JJ)V",
    )
}

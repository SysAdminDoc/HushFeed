/*
 * Copyright 2027 Hushfeed contributors
 * https://github.com/SysAdminDoc/hushfeed
 */
package app.morphe.patches.tiktok.interaction.downloads

import app.morphe.patcher.Fingerprint
import app.morphe.patcher.patch.PatchException
import app.morphe.patcher.util.proxy.mutableTypes.MutableMethod
import app.morphe.util.addInstructionsAtControlFlowLabel
import app.morphe.util.getReference
import com.android.tools.smali.dexlib2.Opcode
import com.android.tools.smali.dexlib2.iface.ClassDef
import com.android.tools.smali.dexlib2.iface.Method
import com.android.tools.smali.dexlib2.iface.reference.FieldReference
import com.android.tools.smali.dexlib2.iface.reference.MethodReference

private const val EPISODE_SQUARES = "Lapp/morphe/extension/tiktok/download/EpisodeSquares;"
private const val EPISODE_SQUARE =
    "Lcom/ss/android/ugc/aweme/minidrama/common/component/innerfeed/playlist/cell/SeriesPanelSquareItemCell;"
internal const val PAID_EPISODE = "Lcom/ss/android/ugc/aweme/model/PaidCollectionEpisode;"
private const val ANDROID_VIEW = "Landroid/view/View;"
private const val SQUARE_SIGNATURE =
    "${ANDROID_VIEW}${ANDROID_VIEW}Ljava/lang/Object;Ljava/lang/Object;Ljava/lang/String;"

/** What the hook at the end of the bind uses: two views, the episode and a name. */
private const val SQUARE_REGISTERS = 4

/**
 * The bind of one numbered square in TikTok's own episode list, the panel a mini drama's player
 * opens. Both onBindItemView overloads only cast their item and call it. It asks the episode
 * whether it's paid to decide on the lock.
 */
internal object EpisodeSquareBindFingerprint : Fingerprint(
    definingClass = EPISODE_SQUARE,
    returnType = "V",
    parameters = listOf("L"),
    custom = { method, _ -> method.asksWhetherPaid() },
)

private fun Method.asksWhetherPaid() = implementation?.instructions?.any {
    it.getReference<MethodReference>()?.let { call -> call.definingClass == PAID_EPISODE && call.name == "isPaid" } == true
} == true

/** What the bind already reads, which the hook reads again once it's done. */
internal class EpisodeSquareParts(
    /** The lock drawn over a square, showing exactly while TikTok won't play that episode yet. */
    val lock: FieldReference,
    /** The item's episode, with its video id and number. */
    val episode: FieldReference,
    /** The cell's getter for the drama the list belongs to. */
    val drama: MethodReference,
    /** The bind's one return. */
    val end: Int,
)

/**
 * Finds those four, or says what moved. The lock is the view field the bind reads right before it
 * first asks whether the episode is paid, and the drama's data must hold a single long, its id,
 * since the extension reads it by type.
 */
internal fun Method.episodeSquareParts(classOf: (String) -> ClassDef?): EpisodeSquareParts {
    fun moved(what: String): Nothing = throw PatchException("Advanced downloads: the episode square's $what moved.")
    val body = implementation?.instructions?.toList() ?: moved("bind")
    val item = parameterTypes.single().toString()
    val paid = body.indexOfFirst {
        it.getReference<MethodReference>()?.let { call -> call.definingClass == PAID_EPISODE && call.name == "isPaid" } == true
    }
    val lock = body.take(paid.coerceAtLeast(0)).lastOrNull {
        it.opcode == Opcode.IGET_OBJECT && it.getReference<FieldReference>()?.type == ANDROID_VIEW
    }?.getReference<FieldReference>()?.takeIf { it.definingClass == definingClass } ?: moved("lock")
    val episode = body.mapNotNull { it.getReference<FieldReference>() }
        .filter { it.definingClass == item && it.type == PAID_EPISODE }.distinctBy { it.name }
        .singleOrNull() ?: moved("episode")
    val drama = body.mapNotNull { it.getReference<MethodReference>() }
        .filter { it.definingClass == definingClass && it.parameterTypes.isEmpty() && it.returnType.startsWith("L") }
        .distinctBy { it.name }.singleOrNull() ?: moved("drama")
    if (classOf(drama.returnType)?.instanceFields?.count { it.type == "J" } != 1) moved("drama id")
    val end = body.indices.filter { body[it].opcode == Opcode.RETURN_VOID }.singleOrNull() ?: moved("end")
    // Nothing is live at the return, so the locals there are free.
    if (implementation!!.registerCount - 2 < SQUARE_REGISTERS) moved("registers")
    return EpisodeSquareParts(lock, episode, drama, end)
}

/**
 * Hands each square to the extension once TikTok has drawn it, its lock included (#463). Holding
 * a square there starts picking episodes to save. TikTok's own tap on a square is never replaced.
 * The drama goes over as the cell and its getter's name, asked only once picking starts, so a
 * getter that throws can't take the list down.
 */
internal fun MutableMethod.hookEpisodeSquare(superclassOf: (String) -> String?, classOf: (String) -> ClassDef?) {
    gridHolderProblem(superclassOf)?.let { throw PatchException("Advanced downloads: $it.") }
    val parts = episodeSquareParts(classOf)
    addInstructionsAtControlFlowLabel(
        parts.end,
        """
            iget-object v0, p0, $VIEW_HOLDER->itemView:$ANDROID_VIEW
            iget-object v1, p0, ${parts.lock.definingClass}->${parts.lock.name}:$ANDROID_VIEW
            iget-object v2, p1, ${parts.episode.definingClass}->${parts.episode.name}:$PAID_EPISODE
            const-string v3, "${parts.drama.name}"
            invoke-static { v0, v1, v2, p0, v3 }, $EPISODE_SQUARES->bound($SQUARE_SIGNATURE)V
        """,
    )
}

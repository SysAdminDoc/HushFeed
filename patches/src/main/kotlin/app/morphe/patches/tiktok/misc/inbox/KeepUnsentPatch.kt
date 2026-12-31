/*
 * Copyright 2026 Hushfeed contributors
 * https://github.com/SysAdminDoc/hushfeed
 *
 * Built on icysymmetra/tiktok-patches-for-morphe (GPL-3.0).
 */
package app.morphe.patches.tiktok.misc.inbox

import app.morphe.patcher.patch.classDefByOrNull
import app.morphe.patcher.patch.classDefForEach
import app.morphe.patcher.patch.mutableClassDefBy
import app.morphe.patcher.Fingerprint
import app.morphe.patcher.patch.PatchException
import app.morphe.patcher.patch.packageMetadata
import app.morphe.patcher.util.proxy.mutableTypes.MutableMethod
import app.morphe.patches.shared.compat.AppCompatibilities
import app.morphe.patches.tiktok.interaction.downloads.DmMediaActions
import app.morphe.patches.tiktok.interaction.downloads.DmStickerMenuRowsFingerprint
import app.morphe.patches.tiktok.interaction.downloads.dmStickerMenu
import app.morphe.patches.tiktok.interaction.downloads.swapDmStickerMenuStubs
import app.morphe.patches.tiktok.misc.extension.sharedExtensionPatch
import app.morphe.patches.tiktok.misc.settings.SettingsStatusLoadFingerprint
import app.morphe.patches.tiktok.misc.settings.configurableBytecodePatch as bytecodePatch
import app.morphe.patches.tiktok.misc.settings.settingsPatch
import app.morphe.patches.tiktok.misc.theme.declaredVersions
import app.morphe.patches.tiktok.shared.callThroughLocals
import app.morphe.patches.tiktok.shared.guardAtEntry
import app.morphe.patches.tiktok.shared.objectIn
import app.morphe.patches.tiktok.shared.requireLocals
import app.morphe.patches.tiktok.shared.valueIn
import app.morphe.util.addInstruction
import app.morphe.util.addInstructions
import app.morphe.util.addInstructionsAtControlFlowLabel
import app.morphe.util.getReference
import app.morphe.util.numberOfParameterRegisters
import com.android.tools.smali.dexlib2.AccessFlags
import com.android.tools.smali.dexlib2.Opcode
import com.android.tools.smali.dexlib2.iface.ClassDef
import com.android.tools.smali.dexlib2.iface.Method
import com.android.tools.smali.dexlib2.iface.instruction.FiveRegisterInstruction
import com.android.tools.smali.dexlib2.iface.instruction.OneRegisterInstruction
import com.android.tools.smali.dexlib2.iface.reference.MethodReference
import com.android.tools.smali.dexlib2.iface.reference.TypeReference

private const val KEEP_UNSENT = "Lapp/morphe/extension/tiktok/inbox/KeepUnsent;"
private const val KEEP_UNSENT_PATCH = "Keep unsent messages"

/**
 * The method on TikTok's recall updater that turns a message into an unsent one. Both ways a
 * recall reaches the chat, the message's own extension map and a status message, end here with
 * the id of the message to recall, the id of whoever recalled it, the message body and its
 * type. The class and method names are obfuscated, so the method is found by its parameters
 * and the three log lines only this method writes.
 */
internal object RecallApplyFingerprint : Fingerprint(
    parameters = listOf("Ljava/lang/String;", "Ljava/lang/String;", "Lcom/bytedance/im/core/proto/MessageBody;", "I"),
    strings = listOf("RecallMessageUpdater", "No server message id is found.", "msg to recalled is not found: "),
)

/**
 * The method on TikTok's ext updater that gives a stored message the server's newer extensions,
 * reached from an UpdateMessageExt status message or an ext update message. A message reads as
 * unsent from its extensions alone, and after the phone has been offline an unsend can arrive
 * this way and never reach the recall updater (#568). Found by its parameters, the two unsent
 * keys it reads and its log line.
 */
internal object MessageExtUpdateFingerprint : Fingerprint(
    parameters = listOf("Ljava/util/Map;", "L", "J", "Lcom/bytedance/im/core/proto/MessageBody;"),
    strings = listOf("s:is_recalled", "s:recalled", "handle update"),
)

/**
 * The callback a refresh command saves through once the server has sent the message again: the
 * server's copy goes over the stored one, which after an unsend is the unsent copy (#568). The
 * callback holds the stored message. Found by its name and the log lines only it writes.
 */
internal object RefreshedMessageSaveFingerprint : Fingerprint(
    name = "onSuccess",
    parameters = listOf("Ljava/lang/Object;"),
    strings = listOf("Msg successfully refreshed", "RefreshMessageUpdaterhandleMsgRefresh"),
)

/**
 * The converter that builds TikTok's message from the server's copy, or writes that copy over the
 * stored message when there is one, before it is saved. Every message the server sends comes
 * through it, so one that was sent and unsent while TikTok wasn't syncing does too: it reaches the
 * phone already unsent and never passes the recall, ext or refresh steps (#568). It is static and
 * hands back the stored message's type, and only it reads the sender's basic ext info.
 */
internal object ServerMessageConvertFingerprint : Fingerprint(
    accessFlags = listOf(AccessFlags.PUBLIC, AccessFlags.STATIC),
    returnType = "L",
    parameters = listOf("L", "Ljava/lang/String;", "L", "Lcom/bytedance/im/core/proto/MessageBody;", "I", "I"),
    strings = listOf("s:message_index_is_local", "s:basic_ext_info"),
    custom = { method, _ -> method.returnType == method.parameterTypes[2].toString() },
)

/**
 * The getter the chat reads a message's content from, a JSON string that holds the text of a
 * text message. The IM SDK's message class keeps the names of its public methods, though not
 * its own name, so the class is told apart by the getters it has next to this one.
 */
internal object MessageContentFingerprint : Fingerprint(
    name = "getContent",
    returnType = "Ljava/lang/String;",
    parameters = emptyList(),
    custom = { _, classDef ->
        classDef.methods.any { it.name == "getContentPB" } &&
            classDef.methods.any { it.name == "getLocalExtValue" } &&
            classDef.methods.any { it.name == "getMsgId" && it.returnType == "J" }
    },
)

/**
 * The result type the method hands back when it has applied a recall. The method builds two
 * result objects from a null Integer: the one for a recall with no server message id, which
 * comes first, and the one for a recall it applied, which comes last, just before the method
 * returns. The names are obfuscated, so the type is read out of the method.
 */
internal fun appliedResultTypeIn(method: Method): String {
    val instructions = method.implementation?.instructions?.toList()
        ?: throw PatchException("$KEEP_UNSENT_PATCH: the recall method has no body")
    val built = instructions.withIndex().mapNotNull { (index, instruction) ->
        if (instruction.opcode != Opcode.NEW_INSTANCE) return@mapNotNull null
        val type = instruction.getReference<TypeReference>()?.type ?: return@mapNotNull null
        val constructedFromNull = instructions.drop(index + 1).take(4).any { next ->
            next.opcode == Opcode.INVOKE_DIRECT && next.getReference<MethodReference>()?.let {
                it.name == "<init>" && it.definingClass == type && it.parameterTypes == listOf("Ljava/lang/Integer;")
            } == true
        }
        type.takeIf { constructedFromNull }
    }.toList()
    if (built.size != 2 || built[0] == built[1]) {
        throw PatchException(
            "$KEEP_UNSENT_PATCH: expected two result types built from a null Integer, found " +
                "${built.size} (${built.joinToString()}).",
        )
    }
    return built.last()
}

/**
 * The registers the ext update holds its new extensions, its stored message and its MessageBody
 * in, as `pN` names. They come from the method's own parameters: the long between the message
 * and the body takes two registers, so the body sits one further up than its place in the list
 * says. Naming the long's upper half instead made ART reject the updater's whole
 * class (0.86.0's release walk).
 */
internal fun extUpdateArguments(method: Method): Triple<String, String, String> {
    val types = method.parameterTypes.map { it.toString() }
    val body = types.indexOf("Lcom/bytedance/im/core/proto/MessageBody;")
    if (types.size < 2 || types[0] != "Ljava/util/Map;" || body < 2) {
        throw PatchException("$KEEP_UNSENT_PATCH: the ext update no longer takes (Map, message, ..., MessageBody): $types")
    }
    val receiver = if (AccessFlags.STATIC.isSet(method.accessFlags)) 0 else 1
    fun register(index: Int) = "p" + (receiver + types.take(index).sumOf { if (it == "J" || it == "D") 2 else 1 })
    return Triple(register(0), register(1), register(body))
}

private const val LOCAL_EDITS = "Lapp/morphe/extension/tiktok/inbox/LocalMessageEdits;"
private const val STICKER_SAVER = "Lapp/morphe/extension/tiktok/download/StickerGallerySaver;"

/**
 * One half of the chat list's choice of which side a message goes on (#833): an abstract cell
 * maker that starts by asking a static check whether the message is the signed-in account's,
 * branches on the answer and builds its cell only for its own side. TikTok has two, one for each
 * side, asking the same check. [insertAt] is right after the answer is read, before the branch.
 */
internal data class MessageSidePick(val insertAt: Int, val message: Int, val answer: Int, val check: MethodReference, val opcode: Opcode)

/** The side pick in [method] of [classDef], when it is one, for messages of [messageType]. */
internal fun messageSidePick(classDef: ClassDef, method: Method, messageType: String): MessageSidePick? {
    if (!AccessFlags.ABSTRACT.isSet(classDef.accessFlags) || classDef.interfaces.size != 1) return null
    if (AccessFlags.STATIC.isSet(method.accessFlags) || AccessFlags.ABSTRACT.isSet(method.accessFlags)) return null
    if (method.parameterTypes.map { it.toString() } != listOf("Ljava/util/List;", messageType, "I", "Ljava/lang/String;")) return null
    val body = method.implementation ?: return null
    val code = body.instructions.toList()
    if (code.size < 3 || code[0].opcode != Opcode.INVOKE_STATIC) return null
    val check = code[0].getReference<MethodReference>() ?: return null
    if (check.returnType != "Z" || check.parameterTypes.map { it.toString() } != listOf(messageType)) return null
    // The message is p2: this and the list come before it.
    val message = body.registerCount - method.parameterRegisterCount + 2
    if ((code[0] as FiveRegisterInstruction).registerC != message) return null
    if (code[1].opcode != Opcode.MOVE_RESULT) return null
    val answer = (code[1] as OneRegisterInstruction).registerA
    if (code[2].opcode != Opcode.IF_EQZ && code[2].opcode != Opcode.IF_NEZ) return null
    if ((code[2] as OneRegisterInstruction).registerA != answer || message > 15 || answer > 15) return null
    return MessageSidePick(2, message, answer, check, code[2].opcode)
}

/** The parameter registers a method takes, this included. */
private val Method.parameterRegisterCount: Int
    get() = (if (AccessFlags.STATIC.isSet(accessFlags)) 0 else 1) +
        parameterTypes.sumOf { if (it.toString() == "J" || it.toString() == "D") 2 else 1 }

/**
 * Hands a message's long-press rows, its message and its menu to the local edits right before
 * the ordinary message actions return them (#833). The Downloads patch adds its Save media row
 * at the same return; either order leaves both in, since each goes in at the return's label.
 */
internal fun MutableMethod.addLocalEditRowsHook() {
    val body = implementation ?: throw PatchException("$KEEP_UNSENT_PATCH: the chat actions have no body")
    val message = body.registerCount - 2
    val rows = body.instructions.withIndex().single { it.value.opcode == Opcode.RETURN_OBJECT }
    val result = (rows.value as OneRegisterInstruction).registerA
    if (message !in 1..15 || result >= message - 1 || AccessFlags.STATIC.isSet(accessFlags)) {
        throw PatchException("$KEEP_UNSENT_PATCH: the chat actions no longer return a separate list")
    }
    addInstructionsAtControlFlowLabel(
        rows.index,
        "invoke-static {v$result, p1, p0}, $LOCAL_EDITS->addRows(Ljava/util/List;Ljava/lang/Object;Ljava/lang/Object;)V",
    )
}

/**
 * The menu row bridges StickerGallerySaver's stubs get from the sticker menu, written here too so
 * the local edit rows don't need the Downloads patch. When Downloads has written them already the
 * stubs are left as they are, since its own hook has changed the rows lambda they're read from.
 */
private fun ensureDmMenuBridges() {
    val saver = mutableClassDefBy(STICKER_SAVER)
    val done = saver.methods.singleOrNull { it.name == "dmStickerMenuDone" && it.parameterTypes.isEmpty() }
        ?: throw PatchException("$KEEP_UNSENT_PATCH: StickerGallerySaver has no dmStickerMenuDone stub")
    val bridged = done.implementation?.instructions?.any { it.opcode == Opcode.SGET_OBJECT } == true
    if (bridged) return
    val rows = DmStickerMenuRowsFingerprint.method
    saver.swapDmStickerMenuStubs(dmStickerMenu(rows, DmStickerMenuRowsFingerprint.classDef) { classDefByOrNull(it) })
}

@Suppress("unused")
val keepUnsentMessagesPatch = bytecodePatch(
    name = "Keep unsent messages",
    description = "Keeps a message in your chat when the other person unsends it, instead of " +
        "removing it, and can mark it as unsent. A button removes the kept messages. Messages you " +
        "unsend yourself are still removed. It can also change a message's text, or show one of " +
        "yours as theirs, on this phone only. Starts off. Turn it on in Hushfeed settings > Inbox.",
) {
    category("Inbox")
    dependsOn(settingsPatch, sharedExtensionPatch)

    compatibleWith(*AppCompatibilities.tiktok())

    execute {
        // The chat's message rows, for the bin under a kept message (#833), held to each declared
        // build by MessageTimesAnchorsTest. Without them the mark stays the word in the text.
        val messageRows = try {
            messageTimeHooks(KEEP_UNSENT_PATCH)
        } catch (problem: Exception) {
            if (packageMetadata.versionName in declaredVersions()) throw problem
            println("[$KEEP_UNSENT_PATCH] Left out the bin under a kept message on ${packageMetadata.versionName}: ${problem.message}")
            null
        }

        // 1. The recall itself: ask before it is applied, and leave as if it had been.
        RecallApplyFingerprint.method.apply {
            // The question writes v0 for its answer, and bringing p3 and p4 within reach takes two more locals.
            requireLocals(KEEP_UNSENT_PATCH, 2)
            val applied = appliedResultTypeIn(this)
            guardAtEntry(
                KEEP_UNSENT_PATCH,
                callThroughLocals(
                    KEEP_UNSENT_PATCH,
                    "invoke-static",
                    "$KEEP_UNSENT->shouldKeep(Ljava/lang/Object;Ljava/lang/String;Ljava/lang/String;Ljava/lang/Object;I)Z",
                    objectIn("p0"),
                    objectIn("p1"),
                    objectIn("p2"),
                    objectIn("p3"),
                    valueIn("p4"),
                ),
                """
                    new-instance v0, $applied
                    const/4 v1, 0x0
                    invoke-direct {v0, v1}, $applied-><init>(Ljava/lang/Integer;)V
                    return-object v0
                """,
            )
        }

        // 2. The updater itself, so a clear later has one to hand the recalls back to.
        val updaterType = RecallApplyFingerprint.originalClassDef.type
        val constructors = mutableClassDefBy(updaterType).methods.filter { it.name == "<init>" && it.implementation != null }
        if (constructors.size != 1) {
            throw PatchException("$KEEP_UNSENT_PATCH: expected one constructor on $updaterType, found ${constructors.size}.")
        }
        constructors.single().apply {
            val first = implementation!!.instructions.first()
            check(first.opcode == Opcode.INVOKE_DIRECT && first.getReference<MethodReference>()?.name == "<init>") {
                "$KEEP_UNSENT_PATCH: the constructor of $updaterType no longer starts with its super call."
            }
            addInstruction(1, "invoke-static {p0}, $KEEP_UNSENT->updaterCreated(Ljava/lang/Object;)V")
        }

        // 2b. The IM SDK's core object the updater works through, so a clear can make an updater
        // after TikTok has restarted, when none has been made yet. Its type is the updater's
        // fourth constructor parameter.
        val coreType = constructors.single().parameterTypes.getOrNull(3)?.toString()
            ?: throw PatchException("$KEEP_UNSENT_PATCH: the constructor of $updaterType has no fourth parameter.")
        val coreConstructors = mutableClassDefBy(coreType).methods.filter { it.name == "<init>" && it.implementation != null }
        if (coreConstructors.size != 1) {
            throw PatchException("$KEEP_UNSENT_PATCH: expected one constructor on $coreType, found ${coreConstructors.size}.")
        }
        coreConstructors.single().apply {
            val first = implementation!!.instructions.first()
            check(first.opcode == Opcode.INVOKE_DIRECT && first.getReference<MethodReference>()?.name == "<init>") {
                "$KEEP_UNSENT_PATCH: the constructor of $coreType no longer starts with its super call."
            }
            addInstruction(1, "invoke-static {p0}, $KEEP_UNSENT->imCreated(Ljava/lang/Object;)V")
        }

        // 2c. An unsend that comes as the message's newer extensions: the updater gets them
        // without the unsent keys when the message is kept. Its own first read of the map is
        // the one replaced, so nothing it does afterwards sees the old one.
        MessageExtUpdateFingerprint.method.apply {
            val (ext, message, body) = extUpdateArguments(this)
            addInstructions(
                0,
                callThroughLocals(
                    KEEP_UNSENT_PATCH,
                    "invoke-static",
                    "$KEEP_UNSENT->keepExtUpdate(Ljava/util/Map;Ljava/lang/Object;Ljava/lang/Object;)Ljava/util/Map;",
                    objectIn(ext),
                    objectIn(message),
                    objectIn(body),
                ) + "\nmove-result-object $ext",
            )
        }

        // 2d. An unsend that comes as a refresh: the save step gets the stored message back in
        // place of the server's unsent copy when the message is kept.
        RefreshedMessageSaveFingerprint.method.apply {
            addInstructions(
                0,
                callThroughLocals(
                    KEEP_UNSENT_PATCH,
                    "invoke-static",
                    "$KEEP_UNSENT->keepRefreshed(Ljava/lang/Object;Ljava/lang/Object;)Ljava/lang/Object;",
                    objectIn("p0"),
                    objectIn("p1"),
                ) + "\nmove-result-object p1",
            )
        }

        // 2e. A message that reaches the phone already unsent: the converter is told at its start
        // what the stored copy was, since it writes the server's copy into that same object, and
        // hands what it built to the keep step just before it returns. The return goes in first,
        // so the index read for it still holds.
        ServerMessageConvertFingerprint.method.apply {
            val returns = implementation!!.instructions.withIndex().filter { it.value.opcode == Opcode.RETURN_OBJECT }.toList()
            check(returns.size == 1) { "$KEEP_UNSENT_PATCH: the message converter has ${returns.size} returns, expected one." }
            val (index, returned) = returns.single()
            val register = (returned as OneRegisterInstruction).registerA
            check(register <= 15) {
                "$KEEP_UNSENT_PATCH: the message converter returns from v$register, out of reach of a plain call."
            }
            addInstruction(index, "invoke-static {v$register}, $KEEP_UNSENT->keepArrived(Ljava/lang/Object;)V")
            // The stored message and the server's copy are the third and fourth parameters, next to each other.
            addInstruction(0, "invoke-static/range {p2 .. p3}, $KEEP_UNSENT->arriving(Ljava/lang/Object;Ljava/lang/Object;)V")
        }

        // 3. The content getter, so a kept message can say it was unsent.
        MessageContentFingerprint.method.apply {
            val instructions = implementation!!.instructions.toList()
            val returns = instructions.withIndex().filter { it.value.opcode == Opcode.RETURN_OBJECT }
            check(returns.size == 1) { "$KEEP_UNSENT_PATCH: the content getter has ${returns.size} returns, expected one." }
            val (index, returned) = returns.single()
            val register = (returned as OneRegisterInstruction).registerA
            val locals = implementation!!.registerCount - numberOfParameterRegisters
            check(register < locals && register <= 15) {
                "$KEEP_UNSENT_PATCH: the content getter returns from v$register, which is not a local it can rewrite."
            }
            addInstructions(
                index,
                """
                    invoke-static {p0, v$register}, $KEEP_UNSENT->markContent(Ljava/lang/Object;Ljava/lang/String;)Ljava/lang/String;
                    move-result-object v$register
                """,
            )
        }

        // 4. Changes only this phone shows (#833): rows in the message's long-press menu, and the
        // chat list's side pick asking which side one of your messages goes on. The text change
        // goes through the content getter above.
        ensureDmMenuBridges()
        DmMediaActions.method.addLocalEditRowsHook()
        val messageType = MessageContentFingerprint.originalClassDef.type
        val picks = ArrayList<Pair<String, MessageSidePick>>()
        classDefForEach { classDef ->
            if (!AccessFlags.ABSTRACT.isSet(classDef.accessFlags) || classDef.interfaces.size != 1) return@classDefForEach
            for (method in classDef.methods) {
                val pick = messageSidePick(classDef, method, messageType) ?: continue
                picks += classDef.type to pick
            }
        }
        if (picks.size != 2 || picks.map { it.second.opcode }.toSet().size != 2 || picks.map { it.second.check }.toSet().size != 1) {
            throw PatchException("$KEEP_UNSENT_PATCH: expected the chat list's two side picks, found ${picks.size}")
        }
        for ((owner, pick) in picks) {
            val method = mutableClassDefBy(owner).methods.single { messageSidePick(mutableClassDefBy(owner), it, messageType) != null }
            method.addInstructions(
                pick.insertAt,
                """
                    invoke-static {v${pick.message}, v${pick.answer}}, $LOCAL_EDITS->sideOf(Ljava/lang/Object;I)Z
                    move-result v${pick.answer}
                """,
            )
        }

        SettingsStatusLoadFingerprint.method.addInstruction(
            0,
            "invoke-static {}, " +
                "Lapp/morphe/extension/tiktok/settings/SettingsStatus;->enableKeepUnsent()V",
        )
        if (messageRows != null) {
            messageRows.install(KEEP_UNSENT_PATCH)
            SettingsStatusLoadFingerprint.method.addInstruction(
                0,
                "invoke-static {}, " +
                    "Lapp/morphe/extension/tiktok/settings/SettingsStatus;->enableKeptBin()V",
            )
        }
    }
}

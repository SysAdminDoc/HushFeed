/*
 * Copyright 2026 Hushfeed contributors
 * https://github.com/SysAdminDoc/hushfeed
 */
package app.morphe.patches.tiktok.profile

import app.morphe.patcher.Fingerprint
import app.morphe.patcher.methodCall
import app.morphe.patcher.patch.PatchException
import app.morphe.patcher.patch.classDefByOrNull
import app.morphe.patcher.patch.mutableClassDefBy
import app.morphe.patcher.util.proxy.mutableTypes.MutableMethod
import app.morphe.patches.tiktok.misc.settings.SettingsStatusLoadFingerprint
import app.morphe.util.addInstruction
import app.morphe.util.addInstructions
import app.morphe.util.getFreeRegisterProvider
import app.morphe.util.getReference
import app.morphe.util.returnEarly
import com.android.tools.smali.dexlib2.AccessFlags
import com.android.tools.smali.dexlib2.Opcode
import com.android.tools.smali.dexlib2.iface.ClassDef
import com.android.tools.smali.dexlib2.iface.Method
import com.android.tools.smali.dexlib2.iface.instruction.FiveRegisterInstruction
import com.android.tools.smali.dexlib2.iface.instruction.NarrowLiteralInstruction
import com.android.tools.smali.dexlib2.iface.instruction.OneRegisterInstruction
import com.android.tools.smali.dexlib2.iface.instruction.TwoRegisterInstruction
import com.android.tools.smali.dexlib2.iface.reference.FieldReference
import com.android.tools.smali.dexlib2.iface.reference.MethodReference
import com.android.tools.smali.dexlib2.iface.reference.TypeReference

internal const val DEFAULT_PHOTO_EXTENSION = "Lapp/morphe/extension/tiktok/download/DefaultProfilePhoto;"
internal const val DEFAULT_PHOTO_FEATURE = "Use default photo in TikTok's Change photo sheet"
private const val CHANGE_PHOTO_SHEET_TAG = "Click Social Avatar Edit Action Sheet"
private const val TUX_ACTION_SHEET = "Lcom/bytedance/tux/sheet/actionsheet/TuxActionSheet;"
private const val VIEW_CLICK_LISTENER = "Landroid/view/View\$OnClickListener;"
private const val STRING = "Ljava/lang/String;"
private val CROP_PARAMETERS = listOf("Landroid/net/Uri;", "Z", "I", "Landroid/content/Intent;", "Z", STRING)

/**
 * TikTok's profile photo upload helper (HeadUploadHelper in its own log) and its step after a
 * gallery or camera pick: it crops the picked picture square and, once the crop comes back,
 * uploads it as the photo through TikTok's own code (#815). On 48.4.2 it's `1NE4.LJIILIIL`, taking
 * the picture's Uri, whether the camera took it, the pick's request code, the pick's result, an AI
 * flow flag and a path mode, and it's the one method that writes the crop screen's
 * "is_from_camera" and "avatar_upload_scene" extras.
 */
internal object AvatarPickedFingerprint : Fingerprint(
    accessFlags = listOf(AccessFlags.PUBLIC, AccessFlags.FINAL),
    returnType = "V",
    parameters = CROP_PARAMETERS,
    strings = listOf("is_from_camera", "avatar_upload_scene"),
)

/**
 * The places TikTok builds the Change photo sheet in Edit profile: Take photo, Upload photo and
 * View photo, after a view or create avatar row when the account can have one. On 48.4.2 that's
 * `ProfileEditFragment.lU` and the coroutine `11TP.invokeSuspend` it opens through. Both show the
 * sheet under one tag. The profile banner's sheet shares the tag but has no photo upload helper,
 * so its plan comes back empty.
 */
internal object ChangePhotoSheetFingerprint : Fingerprint(
    strings = listOf(CHANGE_PHOTO_SHEET_TAG),
    filters = listOf(methodCall(returnType = TUX_ACTION_SHEET, parameters = emptyList())),
)

/**
 * Where the Use default photo row goes in one Change photo sheet. [helperRead] reads the sheet's
 * upload helper into [helperRegister]; the extension is handed it on the next line. The row goes
 * in right before [rowsCall], which hands the builder the rows array in [rowsRegister]. The row
 * is built like the sheet's own: its class and constructor, its icon setter with a stock row's
 * icon as the fallback, and the title and click listener fields TuxActionSheet reads.
 */
internal class ChangePhotoSheetSite(
    val helperRead: Int,
    val helperRegister: Int,
    val rowsCall: Int,
    val rowsRegister: Int,
    val rowType: String,
    val rowConstructor: MethodReference,
    val iconSetter: MethodReference,
    val fallbackIcon: Int,
    val titleField: FieldReference,
    val tapField: FieldReference,
)

private val LITERAL_LOADS = setOf(Opcode.CONST, Opcode.CONST_HIGH16, Opcode.CONST_16, Opcode.CONST_4)

private fun Method.code() = implementation?.instructions?.toList()
    ?: throw PatchException("$DEFAULT_PHOTO_FEATURE: ${definingClass}->$name has no code.")

/**
 * Reads one Change photo sheet. Returns null for a sheet with no read of [helperType], the photo
 * upload helper, and throws before anything is written when the sheet changed shape: no single
 * builder or rows call, no row built with an empty constructor, no single icon setter, title or
 * click listener on the row, or something jumping to where the row or the helper hand-off go in.
 * [classDefOf] finds a class by type, for the row's superclasses.
 */
internal fun planChangePhotoSheet(
    method: MutableMethod,
    helperType: String,
    classDefOf: (String) -> ClassDef?,
): ChangePhotoSheetSite? {
    val code = method.code()
    fun called(index: Int) = code[index].getReference<MethodReference>()
    fun at(index: Int) = "${method.definingClass}->${method.name} [$index]"

    val helperReads = code.indices.filter {
        code[it].opcode == Opcode.IGET_OBJECT && code[it].getReference<FieldReference>()?.type == helperType
    }
    if (helperReads.isEmpty()) return null
    val helperRead = helperReads.singleOrNull()
        ?: throw PatchException("$DEFAULT_PHOTO_FEATURE: ${at(helperReads.first())} reads the upload helper ${helperReads.size} times.")
    val helperRegister = (code[helperRead] as TwoRegisterInstruction).registerA

    val sheets = code.indices.filter { index ->
        code[index].opcode == Opcode.INVOKE_VIRTUAL && called(index)?.let {
            it.returnType == TUX_ACTION_SHEET && it.parameterTypes.isEmpty()
        } == true
    }
    val sheet = sheets.singleOrNull()
        ?: throw PatchException("$DEFAULT_PHOTO_FEATURE: expected one sheet made in ${at(0)}, found ${sheets.size}.")
    val builder = called(sheet)!!.definingClass
    val builderRegister = (code[sheet] as FiveRegisterInstruction).registerC

    val rowsCall = (sheet - 1 downTo helperRead + 1).firstOrNull { index ->
        code[index].opcode == Opcode.INVOKE_VIRTUAL && (code[index] as FiveRegisterInstruction).let {
            it.registerCount == 2 && it.registerC == builderRegister
        } && called(index)?.let {
            it.definingClass == builder && it.returnType == "V" && it.parameterTypes.size == 1 &&
                it.parameterTypes.single().toString().startsWith("[L")
        } == true
    } ?: throw PatchException("$DEFAULT_PHOTO_FEATURE: the sheet in ${at(sheet)} gets no rows array after the helper is read.")
    val rowsRegister = (code[rowsCall] as FiveRegisterInstruction).registerD
    val rowType = called(rowsCall)!!.parameterTypes.single().toString().drop(1)

    val rowMade = code.indices.firstOrNull {
        code[it].opcode == Opcode.NEW_INSTANCE && code[it].getReference<TypeReference>()?.type == rowType
    } ?: throw PatchException("$DEFAULT_PHOTO_FEATURE: no $rowType row is made in ${at(0)}.")
    val constructor = called(rowMade + 1)
    if (code[rowMade + 1].opcode != Opcode.INVOKE_DIRECT || constructor?.definingClass != rowType ||
        constructor.name != "<init>" || constructor.parameterTypes.isNotEmpty()
    ) {
        throw PatchException("$DEFAULT_PHOTO_FEATURE: the sheet's rows aren't made with an empty constructor in ${at(rowMade)}.")
    }

    val iconSets = code.indices.filter { index ->
        index > 0 && code[index].opcode == Opcode.INVOKE_VIRTUAL && called(index)?.let {
            it.definingClass == rowType && it.returnType == "V" &&
                it.parameterTypes.map(CharSequence::toString) == listOf("I")
        } == true && code[index - 1].let { load ->
            load.opcode in LITERAL_LOADS &&
                (load as OneRegisterInstruction).registerA == (code[index] as FiveRegisterInstruction).registerD
        }
    }
    val iconSetter = iconSets.map { called(it)!! }.distinct().singleOrNull()
        ?: throw PatchException("$DEFAULT_PHOTO_FEATURE: expected one icon setter on $rowType, found ${iconSets.size} calls.")
    val fallbackIcon = (code[iconSets.first() - 1] as NarrowLiteralInstruction).narrowLiteral

    val titles = mutableListOf<FieldReference>()
    val listeners = mutableListOf<FieldReference>()
    var type: String? = rowType
    while (type != null && type != "Ljava/lang/Object;") {
        val classDef = classDefOf(type)
            ?: throw PatchException("$DEFAULT_PHOTO_FEATURE: the row class $type wasn't found.")
        for (field in classDef.instanceFields) {
            if (!AccessFlags.PUBLIC.isSet(field.accessFlags)) continue
            if (field.type == STRING) titles += field
            if (field.type == VIEW_CLICK_LISTENER) listeners += field
        }
        type = classDef.superclass
    }
    val titleField = titles.singleOrNull()
        ?: throw PatchException("$DEFAULT_PHOTO_FEATURE: expected one title field on $rowType, found ${titles.size}.")
    val tapField = listeners.singleOrNull()
        ?: throw PatchException("$DEFAULT_PHOTO_FEATURE: expected one click listener on $rowType, found ${listeners.size}.")

    val instructions = method.implementation!!.instructions
    if (instructions[rowsCall].location.labels.isNotEmpty()) {
        throw PatchException("$DEFAULT_PHOTO_FEATURE: something jumps to where the row goes in, ${at(rowsCall)}.")
    }
    if (instructions[helperRead + 1].location.labels.isNotEmpty()) {
        throw PatchException("$DEFAULT_PHOTO_FEATURE: something jumps past the helper read, ${at(helperRead + 1)}.")
    }
    if (rowsRegister > 15) throw PatchException("$DEFAULT_PHOTO_FEATURE: the rows array is out of a plain invoke's reach.")
    return ChangePhotoSheetSite(
        helperRead, helperRegister, rowsCall, rowsRegister, rowType, constructor, iconSetter, fallbackIcon,
        titleField, tapField,
    )
}

/**
 * Builds the Use default photo row like the sheet's own, with TikTok's person icon (a stock row's
 * icon when that's missing), the extension's title and the extension's tap, and hands it with the
 * rows to the extension, which puts it last unless its switch is off. The sheet's upload helper is
 * handed over right after the sheet reads it, so the tap made a few lines later carries it. The
 * smali stays straight-line (#264): the choice is the extension's.
 */
internal fun MutableMethod.addDefaultPhotoRow(site: ChangePhotoSheetSite) {
    val registers = getFreeRegisterProvider(site.rowsCall, 2, site.rowsRegister)
    val row = registers.getFreeRegister4Bit()
    val value = registers.getFreeRegister4Bit()
    val rows = site.rowsRegister
    // The later insert first, so the helper read's index still holds.
    addInstructions(
        site.rowsCall,
        """
            new-instance v$row, ${site.rowType}
            invoke-direct {v$row}, ${site.rowConstructor}
            const v$value, ${site.fallbackIcon}
            invoke-static {v$value}, $DEFAULT_PHOTO_EXTENSION->rowIcon(I)I
            move-result v$value
            invoke-virtual {v$row, v$value}, ${site.iconSetter}
            invoke-static {}, $DEFAULT_PHOTO_EXTENSION->rowTitle()$STRING
            move-result-object v$value
            iput-object v$value, v$row, ${site.titleField}
            invoke-static {}, $DEFAULT_PHOTO_EXTENSION->rowTap()$VIEW_CLICK_LISTENER
            move-result-object v$value
            iput-object v$value, v$row, ${site.tapField}
            invoke-static {v$rows, v$row}, $DEFAULT_PHOTO_EXTENSION->withRow([Ljava/lang/Object;Ljava/lang/Object;)[Ljava/lang/Object;
            move-result-object v$rows
            check-cast v$rows, [${site.rowType}
        """,
    )
    addInstruction(
        site.helperRead + 1,
        "invoke-static/range {v${site.helperRegister} .. v${site.helperRegister}}, " +
            "$DEFAULT_PHOTO_EXTENSION->rememberHelper(Ljava/lang/Object;)V",
    )
}

/**
 * The request code TikTok's own gallery pick of a profile photo comes back with: the first value
 * the crop step compares its request code with, 10003 on 48.4.2, where a gallery or camera pick
 * gets the square crop a profile photo needs. Read through the register copies the method makes.
 */
internal fun galleryRequestCode(crop: Method): Int {
    val implementation = crop.implementation
        ?: throw PatchException("$DEFAULT_PHOTO_FEATURE: the crop step has no code.")
    if (crop.parameterTypes.map(CharSequence::toString) != CROP_PARAMETERS) {
        throw PatchException("$DEFAULT_PHOTO_FEATURE: the crop step's parameters changed.")
    }
    // this, then one register per parameter: the request code is the fourth.
    val requestCode = implementation.registerCount - (CROP_PARAMETERS.size + 1) + 3
    val holders = mutableSetOf(requestCode)
    val literals = HashMap<Int, Int>()
    for (instruction in implementation.instructions) {
        when {
            instruction.opcode == Opcode.IF_EQ || instruction.opcode == Opcode.IF_NE -> {
                val compare = instruction as TwoRegisterInstruction
                val other = when {
                    compare.registerA in holders -> compare.registerB
                    compare.registerB in holders -> compare.registerA
                    else -> null
                }
                if (other != null) {
                    return literals[other]?.takeIf { it > 0 }
                        ?: throw PatchException("$DEFAULT_PHOTO_FEATURE: the crop step's first request code isn't a literal.")
                }
            }
            instruction.opcode in LITERAL_LOADS -> {
                val register = (instruction as OneRegisterInstruction).registerA
                holders -= register
                literals[register] = (instruction as NarrowLiteralInstruction).narrowLiteral
            }
            instruction.opcode == Opcode.MOVE || instruction.opcode == Opcode.MOVE_FROM16 ||
                instruction.opcode == Opcode.MOVE_16 -> {
                val move = instruction as TwoRegisterInstruction
                if (move.registerB in holders) holders += move.registerA else holders -= move.registerA
                literals[move.registerB]?.let { literals[move.registerA] = it } ?: literals.remove(move.registerA)
            }
            instruction.opcode.setsRegister() && instruction is OneRegisterInstruction -> {
                holders -= instruction.registerA
                literals.remove(instruction.registerA)
            }
        }
    }
    throw PatchException("$DEFAULT_PHOTO_FEATURE: the crop step never compares its request code.")
}

/**
 * Use default photo in TikTok's Change photo sheet (#815): the row in each sheet, the request code
 * of TikTok's gallery pick, and the extension's way into the crop step. Only TikTok's own code
 * crops and uploads the picture. Throws before anything is written when a part is missing.
 */
internal fun hookDefaultProfilePhoto() {
    val crop = AvatarPickedFingerprint.originalMethod
    val helperType = crop.definingClass
    val code = galleryRequestCode(crop)
    val sites = ChangePhotoSheetFingerprint.matchAll().mapNotNull { match ->
        planChangePhotoSheet(match.method, helperType) { classDefByOrNull(it) }?.let { match.method to it }
    }
    if (sites.isEmpty()) throw PatchException("$DEFAULT_PHOTO_FEATURE: no Change photo sheet reads the upload helper.")

    val bridges = mutableClassDefBy(DEFAULT_PHOTO_EXTENSION)
    bridges.methods.single { it.name == "pickRequestCode" }.returnEarly(code)
    bridges.methods.single { it.name == "openCrop" }.addInstructions(
        0,
        """
            check-cast p0, $helperType
            invoke-virtual/range {p0 .. p6}, $helperType->${crop.name}(${CROP_PARAMETERS.joinToString("")})V
            return-void
        """,
    )
    sites.forEach { (method, site) -> method.addDefaultPhotoRow(site) }
    SettingsStatusLoadFingerprint.method.addInstruction(
        0,
        "invoke-static {}, Lapp/morphe/extension/tiktok/settings/SettingsStatus;->enableDefaultPhotoRow()V",
    )
}

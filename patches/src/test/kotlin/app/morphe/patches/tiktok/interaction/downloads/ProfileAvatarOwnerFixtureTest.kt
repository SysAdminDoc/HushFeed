package app.morphe.patches.tiktok.interaction.downloads

import app.morphe.Fixtures
import app.morphe.takes
import app.morphe.patcher.util.proxy.mutableTypes.MutableMethod
import com.android.tools.smali.dexlib2.iface.reference.TypeReference
import com.android.tools.smali.dexlib2.AccessFlags
import com.android.tools.smali.dexlib2.Opcode
import com.android.tools.smali.dexlib2.Opcodes
import com.android.tools.smali.dexlib2.iface.ClassDef
import com.android.tools.smali.dexlib2.iface.Method
import com.android.tools.smali.dexlib2.iface.instruction.FiveRegisterInstruction
import com.android.tools.smali.dexlib2.iface.instruction.OffsetInstruction
import com.android.tools.smali.dexlib2.iface.instruction.TwoRegisterInstruction
import com.android.tools.smali.dexlib2.iface.instruction.ReferenceInstruction
import com.android.tools.smali.dexlib2.iface.reference.FieldReference
import com.android.tools.smali.dexlib2.iface.reference.MethodReference
import com.android.tools.smali.dexlib2.iface.reference.StringReference
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * #160: ProfileAvatarSaver reads the profile behind a held avatar through the avatar component's
 * own getter, which R8 renames on every build (`bq`, `ds`, `Qr`). The extension finds it as the
 * nearest class's one no-argument method returning a User. This holds that rule to each declared
 * build: both components the hold hands over resolve to exactly one such getter, and it is the
 * very getter TikTok's own-profile tap calls to read the profile it is about to act on.
 */
class ProfileAvatarOwnerFixtureTest {
    private val avatar = "Lcom/ss/android/ugc/profile/business/avatar/"
    private val user = "Lcom/ss/android/ugc/aweme/profile/model/User;"

    @Test
    fun `both avatar components resolve to the one profile getter the native tap reads`() {
        Fixtures.forEachDeclared { apk ->
            val container = Fixtures.dexContainer(apk, Opcodes.getDefault())
            val classes = container.dexEntryNames.map { container.getEntry(it)!!.dexFile }
                .filter { dex -> dex.stringReferences.any {
                    it.string == avatar + "MyProfileAvatarAssem;" || it.string == avatar + "OtherProfileAvatarAssem;"
                } }
                .flatMap { it.classes }.associateBy { it.type }
            val handlers = listOf(ownProfileAvatarHold, otherProfileAvatarHold).map { fingerprint ->
                val original = classes.values.flatMap { c -> c.methods.filter { fingerprint.takes(it, c) } }.single()
                val receiver = classes.getValue(original.definingClass).fields.single {
                    !AccessFlags.STATIC.isSet(it.accessFlags) && it.type.startsWith("L")
                }
                val hooked = MutableMethod(original)
                hooked.interceptProfileAvatarLongPress(receiver)
                val body = hooked.implementation!!
                val code = body.instructions.toList()
                val capture = code.first() as TwoRegisterInstruction
                assertEquals(body.registerCount - 2, capture.registerB)
                val call = code[1] as FiveRegisterInstruction
                assertEquals("onAvatarLongPress", ((code[1] as ReferenceInstruction).reference as MethodReference).name)
                assertEquals(2, call.registerCount)
                assertEquals(capture.registerA, call.registerC)
                assertEquals(body.registerCount - 1, call.registerD)
                assertEquals(Opcode.IF_EQZ, code[3].opcode)
                assertEquals(Opcode.RETURN_VOID, code[4].opcode)
                assertEquals(code.subList(3, 5).sumOf { it.codeUnits }, (code[3] as OffsetInstruction).codeOffset)
                assertEquals(original.implementation!!.instructions.first().opcode, code[5].opcode)
                original
            }
            assertEquals(2, handlers.distinct().size)
            // 48.3.3 kept the tap in the hold's class (a merged onClick$108(holder, View)) and cast to
            // the assem; 48.4.2 gives the tap a class of its own (LX/0Na9 onClick(View) beside the
            // hold's LX/0NaA) that reads the assem from a field. The new-avatar result callback
            // (LX/0NaD invoke) loads "photo" and "video" too, so only a click handler counts.
            val ownHolds = classes.values.flatMap { it.methods }.filter { method ->
                method.name.startsWith("onClick") &&
                    method.parameterTypes.lastOrNull()?.toString() == "Landroid/view/View;" &&
                    listOf("photo", "video").all { method.hasString(it) } &&
                    method.implementation?.instructions?.any {
                        val reference = (it as? ReferenceInstruction)?.reference
                        (reference as? TypeReference)?.type == avatar + "MyProfileAvatarAssem;" ||
                            (it.opcode == Opcode.IGET_OBJECT && (reference as? FieldReference)?.type == avatar + "MyProfileAvatarAssem;")
                    } == true
            }
            assertEquals("${apk.name}: one own-profile avatar tap", 1, ownHolds.size)
            val nativeReads = ownHolds.single().implementation!!.instructions
                .mapNotNull { (it as? ReferenceInstruction)?.reference as? MethodReference }
                .filter { it.parameterTypes.isEmpty() && it.returnType == user }
                .map { "${it.definingClass}->${it.name}" }
                .distinct()
            assertEquals("${apk.name}: the native tap reads one profile getter", 1, nativeReads.size)

            for (owner in listOf("${avatar}OtherProfileAvatarAssem;", "${avatar}MyProfileAvatarAssem;")) {
                val getter = userGetter(owner, classes)
                assertTrue("${apk.name}: $owner has one profile getter", getter != null)
                assertEquals("${apk.name}: $owner", nativeReads.single(), "${getter!!.definingClass}->${getter.name}")
            }
        }
    }

    /** ProfileAvatarSaver.userGetter's rule, on the dex. */
    private fun userGetter(type: String, classes: Map<String, ClassDef>): Method? {
        var current: ClassDef? = classes[type]
        while (current != null && current.type != "Ljava/lang/Object;") {
            val getters = current.methods.filter {
                it.parameterTypes.isEmpty() && it.returnType == user &&
                    !AccessFlags.STATIC.isSet(it.accessFlags) && !AccessFlags.SYNTHETIC.isSet(it.accessFlags)
            }
            if (getters.isNotEmpty()) return getters.singleOrNull()
            current = current.superclass?.let(classes::get)
        }
        return null
    }

    private fun Method.hasString(value: String) = implementation?.instructions?.any {
        ((it as? ReferenceInstruction)?.reference as? StringReference)?.string == value
    } == true
}

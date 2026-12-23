package app.morphe.patches.tiktok.interaction.captionextras

import app.morphe.BridgeTypeFlow
import app.morphe.Fixtures
import app.morphe.patcher.Fingerprint
import app.morphe.patcher.util.proxy.mutableTypes.MutableMethod
import app.morphe.takes
import app.morphe.util.getReference
import com.android.tools.smali.dexlib2.iface.ClassDef
import com.android.tools.smali.dexlib2.iface.Method
import com.android.tools.smali.dexlib2.iface.reference.MethodReference
import java.io.File
import org.junit.Assert.assertEquals

/** One TikTok build's classes, and what the Hide caption extras tests ask of them. */
internal class CaptionFixture(private val apk: File) {
    private val byType = HashMap<String, ClassDef>()

    init {
        val container = Fixtures.dexContainer(apk)
        for (entry in container.dexEntryNames) {
            for (classDef in container.getEntry(entry)!!.dexFile.classes) byType.putIfAbsent(classDef.type, classDef)
        }
    }

    fun find(type: String): ClassDef? = byType[type]

    /** The one method the patcher would take for [fingerprint]. */
    fun only(fingerprint: Fingerprint): Method {
        val taken = byType.values.flatMap { owner -> owner.methods.filter { fingerprint.takes(it, owner) } }
        assertEquals("${apk.name}: ${taken.map { "${it.definingClass}->${it.name}" }}", 1, taken.size)
        return taken.single()
    }

    /** [method] after [write], once its registers are known to hold what every instruction takes. */
    fun written(method: Method, write: MutableMethod.() -> Unit): MutableMethod {
        val patched = MutableMethod(method)
        val before = BridgeTypeFlow.check(patched).map { it.message }
        patched.write()
        assertEquals("${apk.name}: ${method.name}", before, BridgeTypeFlow.check(patched).map { it.message })
        return patched
    }
}

internal fun Method.code() = implementation!!.instructions.toList()

/** Where the method calls [name] on [owner]. */
internal fun Method.callsTo(owner: String, name: String): List<Int> = code().let { code ->
    code.indices.filter { index ->
        code[index].getReference<MethodReference>()?.let { it.definingClass == owner && it.name == name } == true
    }
}

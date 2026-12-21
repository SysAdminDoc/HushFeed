package app.morphe.patches.tiktok.interaction.live

import app.morphe.Fixtures
import app.morphe.patcher.util.proxy.mutableTypes.MutableMethod
import app.morphe.util.getReference
import app.morphe.util.namedRegisters
import com.android.tools.smali.dexlib2.Opcode
import com.android.tools.smali.dexlib2.builder.BuilderOffsetInstruction
import com.android.tools.smali.dexlib2.iface.reference.MethodReference
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class LiveChatTranslationAnchorsTest {
    @Test
    fun viewersCanTranslateLiveAndBufferedChatWithoutSavingPreferencesOrOverridingLanguages() {
        Fixtures.forEachDeclared { apk ->
            val dex = Fixtures.dexContainer(apk)
            val classes = dex.dexEntryNames.map { dex.getEntry(it)!!.dexFile }
            val owner = classes.filter { file -> file.stringReferences.any { it.string == CHAT_INTERVAL } }
                .flatMap { it.classes }.single { chatSetup(it) != null }
            val edits = mutableListOf<MutableMethod>()
            installChatTranslation(owner, { type ->
                classes.asSequence().flatMap { it.classes }.first { it.type == type }
            }) { MutableMethod(it).also(edits::add) }
            assertEquals(3, edits.size)

            val setup = edits[0].implementation!!.instructions.toList()
            val opening = setup.indexOfFirst { it.getReference<MethodReference>()?.name == "autoTranslateChat" }
            assertTrue(opening >= 2)
            assertEquals(Opcode.IF_NEZ, setup[opening - 2].opcode)
            assertEquals(Opcode.IF_NEZ, setup[opening - 1].opcode)
            assertEquals(Opcode.IF_EQZ, setup[opening + 2].opcode)
            assertEquals(setup[opening - 2].namedRegisters(), setup[opening + 1].namedRegisters())
            val secUid = setup.indices.single { it > opening && setup[it].getReference<MethodReference>()?.name == "getSecUid" }
            val skip = setup[secUid + 3] as BuilderOffsetInstruction
            assertEquals(Opcode.IF_EQZ, skip.opcode)
            val create = skip.target.location.index
            assertEquals(Opcode.NEW_INSTANCE, setup[create].opcode)
            val writes = setup.subList(secUid + 4, create).count {
                it.opcode == Opcode.INVOKE_VIRTUAL && it.getReference<MethodReference>()?.let { ref ->
                    ref.returnType == "V" && ref.parameterTypes.map { arg -> arg.toString() } == listOf("Ljava/lang/Object;")
                } == true
            }
            assertEquals("skip both the viewer and host preference writes", 4, writes)

            val ready = edits[1].implementation!!.instructions.toList()
            val check = ready.indexOfFirst { it.getReference<MethodReference>()?.name == "autoTranslateChat" }
            val stock = (ready[check + 2] as BuilderOffsetInstruction).target.location.index
            assertEquals(Opcode.SGET_OBJECT, ready[stock].opcode)
            assertEquals(2, ready.subList(check, stock).count { it.opcode == Opcode.IGET_OBJECT })
            assertTrue((ready[check - 1] as BuilderOffsetInstruction).target.location.index > stock)

            val allowed = edits[2].implementation!!.instructions.toList()
            val front = allowed.indexOfFirst { it.getReference<MethodReference>()?.name == "translateChat" }
            assertEquals(Opcode.INVOKE_SUPER, allowed[front - 3].opcode)
            assertEquals(Opcode.IGET_BOOLEAN, allowed[front - 1].opcode)
            assertEquals(allowed[front - 2].namedRegisters(), allowed[front + 1].namedRegisters())
            assertEquals("language and automatic setting must both pass", 2,
                allowed.drop(front + 2).count { it.opcode == Opcode.IF_EQZ })
        }
    }
}

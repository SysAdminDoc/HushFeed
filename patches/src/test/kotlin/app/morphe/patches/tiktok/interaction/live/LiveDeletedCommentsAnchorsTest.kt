/*
 * Copyright 2026 Hushfeed contributors
 * https://github.com/SysAdminDoc/hushfeed
 */
package app.morphe.patches.tiktok.interaction.live

import app.morphe.Fixtures
import app.morphe.util.getReference
import com.android.tools.smali.dexlib2.AccessFlags
import com.android.tools.smali.dexlib2.Opcode
import com.android.tools.smali.dexlib2.Opcodes
import com.android.tools.smali.dexlib2.iface.reference.FieldReference
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/** #798: what LiveDeletedComments reads and empties, by name, and that only the room's chat goes by it. */
class LiveDeletedCommentsAnchorsTest {
    private val models = "Lcom/bytedance/android/livesdk/model/message"
    private val user = "Lcom/bytedance/android/live/base/model/user/User;"

    @Test
    fun `the message that deletes LIVE comments keeps its two lists and its two readers`() {
        Fixtures.forEachDeclared { apk ->
            val container = Fixtures.dexContainer(apk, Opcodes.getDefault())
            val classes = container.dexEntryNames.flatMap { container.getEntry(it)!!.dexFile.classes }
            val byType = classes.associateBy { it.type }
            val delete = "$models/ImDeleteMessage;"
            for (list in listOf("deleteMsgIds", "deleteUserIds")) {
                val field = byType.getValue(delete).fields.single { it.name == list }
                assertEquals("Ljava/util/List;", field.type)
                assertTrue(AccessFlags.PUBLIC.isSet(field.accessFlags))
            }
            // Who wrote a comment, on each of the three rows a sender's delete marks.
            for ((row, sender) in listOf("ChatMessage" to "userInfo", "EmoteChatMessage" to "user", "WhisperMessage" to "user")) {
                assertEquals(user, byType.getValue("$models/$row;").fields.single { it.name == sender }.type)
            }

            // Emptying the lists reaches the chat's shown rows and the queue behind them, and nothing else.
            val readers = classes.filter { it.type != delete && !it.type.endsWith("_ProtoDecoder;") }.flatMap { owner ->
                owner.methods.filter { method ->
                    method.implementation?.instructions?.any {
                        it.opcode == Opcode.IGET_OBJECT && it.getReference<FieldReference>()?.definingClass == delete
                    } == true
                }.map { owner }
            }
            assertEquals("${apk.name}: ${readers.map { it.type }}", 2, readers.size)
            assertTrue(readers.all { "Ljava/lang/Runnable;" in it.interfaces })
        }
    }
}

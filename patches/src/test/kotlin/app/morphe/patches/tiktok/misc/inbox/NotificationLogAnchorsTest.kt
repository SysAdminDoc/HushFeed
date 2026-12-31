/*
 * Copyright 2026 Hushfeed contributors
 * https://github.com/SysAdminDoc/hushfeed
 */
package app.morphe.patches.tiktok.misc.inbox

import app.morphe.Fixtures
import app.morphe.patcher.Fingerprint
import app.morphe.patcher.util.proxy.mutableTypes.MutableMethod
import app.morphe.takes
import app.morphe.util.getReference
import com.android.tools.smali.dexlib2.iface.ClassDef
import com.android.tools.smali.dexlib2.iface.instruction.formats.Instruction3rc
import com.android.tools.smali.dexlib2.iface.reference.MethodReference
import org.junit.Assert.assertEquals
import org.junit.Test

private const val BEAN = "Lcom/ss/android/ugc/aweme/notice/repo/list/bean/"
private const val ALERT_WORDS = "Lcom/ss/android/ugc/aweme/innerpush/api/model/InnerPushUITemplate;"

/** #814: the three places the notification log listens to besides posted notifications. */
class NotificationLogAnchorsTest {
    @Test
    fun `the log hears each push, each in-app alert and each Activity page on arrival`() {
        Fixtures.forEachDeclared { apk ->
            val container = Fixtures.dexContainer(apk)
            val classes = container.dexEntryNames.flatMap { container.getEntry(it)!!.dexFile.classes }.distinctBy { it.type }
            fun of(type: String): ClassDef = classes.single { it.type == type }
            fun hooked(fingerprint: Fingerprint) =
                MutableMethod(classes.flatMap { type -> type.methods.filter { fingerprint.takes(it, type) } }.single())

            val push = hooked(PushReceivedFingerprint)
            val alert = hooked(InAppAlertReceivedFingerprint)
            val page = hooked(NotificationPageHandlerFingerprint)
            keepNotificationLog(push, alert, page)
            // The push's JSON is its third parameter, the alert is the method's own object, and the
            // page is its first parameter.
            for ((method, name, register) in listOf(
                Triple(push, "received", push.implementation!!.registerCount - 3),
                Triple(alert, "alerted", alert.implementation!!.registerCount - 2),
                Triple(page, "listed", page.implementation!!.registerCount - page.parameterTypes.size),
            )) {
                val call = method.implementation!!.instructions.first() as Instruction3rc
                assertEquals(name, call.getReference<MethodReference>()!!.name)
                assertEquals("$name reads its register", register to 1, call.startRegister to call.registerCount)
            }

            // What the extension reads by name.
            fun field(owner: String, name: String, type: String) =
                assertEquals("$owner.$name", type, of(owner).fields.single { it.name == name }.type)
            field(IN_APP_ALERT, "uiTemplate", ALERT_WORDS)
            field(ALERT_WORDS, "title", "Ljava/lang/String;")
            field(ALERT_WORDS, "content", "Ljava/lang/String;")
            field(ALERT_WORDS, "contentChar", "Ljava/lang/CharSequence;")
            field("${BEAN}BaseNotice;", "nid", "Ljava/lang/String;")
            field("${BEAN}BaseNotice;", "createTime", "J")
            assertEquals("${BEAN}BaseNotice;", of("${BEAN}MusNotice;").superclass)
        }
    }
}

/*
 * Copyright 2026 Hushfeed contributors
 * https://github.com/SysAdminDoc/hushfeed
 */
package app.morphe.patches.tiktok.misc.inbox

import app.morphe.Fixtures
import app.morphe.takes
import com.android.tools.smali.dexlib2.AccessFlags
import com.android.tools.smali.dexlib2.Opcodes
import com.android.tools.smali.dexlib2.iface.Method
import com.android.tools.smali.dexlib2.iface.value.StringEncodedValue
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class AutoReadNoticesFixturesTest {
    private fun Method.args() = parameterTypes.joinToString("")

    @Test
    fun `the two Inbox entrances use a mark read request and a local count service`() {
        Fixtures.forEachDeclared { apk ->
            val host = "Lcom/ss/android/ugc/aweme/"
            val bean = "${host}notice/repo/list/bean/"
            val dex = Fixtures.dexContainer(apk, Opcodes.getDefault())
            val types = dex.dexEntryNames.flatMap { dex.getEntry(it)!!.dexFile.classes }.associateBy { it.type }
            val inbox = types.getValue(INBOX_NOTICES_FRAGMENT)
            for (hook in listOf(InboxNodeShown, InboxResumed)) {
                assertEquals(apk.name, 1, inbox.methods.count { hook.takes(it, inbox) })
            }
            val entrance = "${host}notice/api/bean/EntranceKey;"
            val counts = types.getValue("${host}notice/api/services/INoticeCountService;")
            for (result in listOf("I", "V")) {
                assertEquals(apk.name, 1, counts.methods.count { it.args() == entrance && it.returnType == result })
            }
            val groups = types.getValue("${host}ecommerce/dependency/notice/NoticeDependencyService;")
            assertTrue(groups.methods.any { it.name == "clearUnreadCount" && it.args() == "[I" })
            assertTrue(groups.methods.any { it.name == "getUnreadSingleGroupSum" && it.args() == "[I" })
            val multi = types.getValue("${bean}MultiNotice;")
            assertTrue(multi.methods.any { it.name == "<init>" && it.args() == "IJJII" })
            assertTrue(multi.fields.any { it.name == "markRead" && it.type == "I" })
            val activity = types.getValue("${host}notification/api/MusNotificationApiManager;")
            assertTrue(activity.methods.any { it.args() == "ILjava/util/List;" && it.returnType == "${bean}NoticeListsResponse;" })
            val follower = types.getValue("${host}inbox/api/MultiApiManager;")
            val api = types.getValue("${host}inbox/api/MultiApiManager\$API;")
            assertTrue(follower.methods.any { it.parameterTypes.isEmpty() && it.returnType == api.type })
            val load = api.methods.single { it.args() == "ZIIJJJILjava/lang/String;JLjava/lang/String;" }
            val query = load.parameters.map { parameter ->
                parameter.annotations.flatMap { it.elements }.mapNotNull { (it.value as? StringEncodedValue)?.value }
            }
            assertTrue(apk.name, "need_follow_request" in query[0] && "is_mark_read" in query[1])
            assertTrue(types.getValue(load.returnType).methods.any {
                it.parameterTypes.isEmpty() && it.returnType == "Ljava/lang/Object;" && !AccessFlags.STATIC.isSet(it.accessFlags)
            })
            assertTrue(types.getValue("${host}base/api/BaseResponse;").fields.any { it.name == "status_code" })
            for ((response, field) in listOf("NoticeListsResponse" to "notices", "FollowPageResponse" to "data")) {
                assertTrue(types.getValue("$bean$response;").fields.any { it.name == field && it.type == "Ljava/util/List;" })
            }
        }
    }
}

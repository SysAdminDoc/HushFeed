/*
 * Copyright 2026 Hushfeed contributors
 * https://github.com/SysAdminDoc/hushfeed
 */
package app.morphe.patches.tiktok.misc.inbox

import app.morphe.Fixtures
import app.morphe.patcher.Patcher
import app.morphe.patcher.PatcherConfig
import app.morphe.patcher.patch.patch
import app.morphe.patches.tiktok.misc.comment.CommentPanelSizeFingerprint
import app.morphe.patches.tiktok.misc.comment.commentPanelClass
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder

/**
 * The comment panel's fingerprint matches more than one method by design, and it resolves under a
 * strict run too, the way the desktop CLI's --validate patches (PR #811): asking such a fingerprint
 * for one method or its class throws there. The chat spark send matched two methods on 48.3.3 and
 * matches one on 48.4.2, which a strict run holds it to.
 */
class StrictMatchFixturesTest {
    @get:Rule val temporary = TemporaryFolder()

    @Test
    fun `the comment panel and the chat spark resolve on each declared build under --validate`() {
        Fixtures.forEachDeclared { apk ->
            val version = Fixtures.versionOf(apk)
            var panels = 0
            var panelClass: String? = null
            var spark: String? = null
            val probe = patch(name = "strict match probe") {
                execute {
                    panels = CommentPanelSizeFingerprint.matchAll().size
                    panelClass = commentPanelClass().type
                    spark = lightInteractionSendIn(ChatSparkSendFingerprint.method)
                        .getOrElse { throw AssertionError("$version: ${it.message}") }.send.toString()
                }
            }
            CommentPanelSizeFingerprint.clearMatch()
            ChatSparkSendFingerprint.clearMatch()
            Patcher(PatcherConfig(apk, temporary.newFolder(), validate = true)).use { patcher ->
                patcher += setOf(probe)
                runBlocking { patcher().collect { result -> result.exception?.let { throw it } } }
            }
            CommentPanelSizeFingerprint.clearMatch()
            ChatSparkSendFingerprint.clearMatch()
            assertTrue("$version: the panel fingerprint matches several methods ($panels)", panels > 1)
            assertEquals("$version: panel class",
                "Lcom/ss/android/ugc/aweme/commentv2/commentpage/commonvideo/DefaultCommentPageContainerFragment;", panelClass)
            assertTrue("$version: spark send $spark", spark!!.startsWith("Lcom/ss/android/ugc/aweme/im/lightinteract/"))
        }
    }
}

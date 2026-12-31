package app.morphe.patches.tiktok.misc.telemetry

import app.morphe.Fixtures
import app.morphe.classesOf
import app.morphe.takes
import app.morphe.util.getReference
import com.android.tools.smali.dexlib2.Opcode
import com.android.tools.smali.dexlib2.iface.reference.MethodReference
import com.android.tools.smali.dexlib2.iface.reference.TypeReference
import org.junit.Assert.assertEquals
import org.junit.Test

/**
 * What `Disable telemetry`'s heap dump guard rests on, held to every declared TikTok build. The
 * guard answers false from the upload job's start, which JobScheduler reads as a finished job.
 * The job is stopped in code and not in the manifest, because TikTok schedules it by name, and
 * JobScheduler.schedule throws for a disabled service: switched off in the manifest it would take
 * TikTok down where it schedules the upload.
 */
class HprofUploadJobAnchorsTest {
    @Test
    fun `one upload job start answers whether work goes on, and TikTok schedules that job by name`() {
        Fixtures.forEachDeclared { apk ->
            val classes = classesOf(apk)
            val starts = classes.flatMap { classDef ->
                classDef.methods.filter { HprofUploadJobStartFingerprint.takes(it, classDef) }
            }
            assertEquals("upload job starts", 1, starts.size)
            assertEquals("Z", starts.single().returnType)

            val job = starts.single().definingClass
            val schedulers = classes.flatMap { it.methods }.filter { method ->
                val code = method.implementation?.instructions?.toList() ?: return@filter false
                val named = code.indexOfFirst {
                    it.opcode == Opcode.CONST_CLASS && it.getReference<TypeReference>()?.type == job
                }
                named >= 0 && code.drop(named).any {
                    it.getReference<MethodReference>()?.let { call ->
                        call.definingClass == "Landroid/app/job/JobScheduler;" && call.name == "schedule"
                    } == true
                }
            }
            assertEquals("methods that schedule the job by name", 1, schedulers.size)
        }
    }
}

package app.morphe

import app.morphe.patches.shared.compat.AppCompatibilities
import com.android.tools.smali.dexlib2.DexFileFactory
import com.android.tools.smali.dexlib2.Opcodes
import com.android.tools.smali.dexlib2.dexbacked.DexBackedDexFile
import com.android.tools.smali.dexlib2.iface.MultiDexContainer
import java.io.File
import java.io.IOException
import java.io.OutputStream
import java.lang.ref.SoftReference
import java.nio.ByteBuffer
import java.security.DigestInputStream
import java.security.MessageDigest
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.atomic.AtomicInteger
import java.util.zip.ZipFile
import org.junit.Assert.fail
import org.junit.Assume.assumeTrue

/**
 * The vendor TikTok builds the fixture tests read, from the folder `HUSHFEED_FIXTURE_DIR` names.
 *
 * Unset, every fixture test skips and says which variable to set: the APKs are hundreds of
 * megabytes each and are not in the repository. Set, the folder has to hold what the test reads.
 * A variable pointing at a missing or empty folder is a broken setup, and skipping there would
 * read as a pass. There is no default folder: one used to be a path on the maintainer's machine,
 * which skipped quietly everywhere else and published that machine's layout.
 */
internal object Fixtures {
    const val VARIABLE = "HUSHFEED_FIXTURE_DIR"

    private data class CacheKey(val file: File, val api: Int?, val artVersion: Int?)
    private class CacheEntry(
        val stamp: Stamp,
        val container: SoftReference<MultiDexContainer<out DexBackedDexFile>>,
    )

    /**
     * What a cache hit compares instead of the whole file's SHA-256, which cost a full read of a
     * 490 MB APK on every one of some 600 fixture scans a run makes. The ZIP central directory
     * lists every entry's CRC and sizes, so changed entry bytes change it even when the file keeps
     * its size and timestamp; reading it takes milliseconds. A file that isn't a readable ZIP (a
     * bare dex, a broken copy) is hashed whole, which is cheap at those sizes.
     */
    private class Stamp(val length: Long, val modified: Long, val digest: ByteArray) {
        override fun equals(other: Any?) = other is Stamp && length == other.length &&
            modified == other.modified && digest.contentEquals(other.digest)

        override fun hashCode() = digest.contentHashCode()
    }

    private val cache = ConcurrentHashMap<CacheKey, CacheEntry>()
    private val decodes = AtomicInteger()

    /** The read-only DEX container used by fixture assertions, never a mutable Patcher context. */
    fun dexContainer(apk: File, opcodes: Opcodes? = Opcodes.getDefault()): MultiDexContainer<out DexBackedDexFile> {
        val file = apk.canonicalFile
        var result: MultiDexContainer<out DexBackedDexFile>? = null
        cache.compute(CacheKey(file, opcodes?.api, opcodes?.artVersion)) { _, previous ->
            val stamp = stamp(file)
            val retained = previous?.container?.get()
            if (retained != null && previous.stamp == stamp) {
                result = retained
                previous
            } else {
                // One line per decode, so a run's report shows how often the cache held.
                System.err.println("[fixtures] decoding ${file.name} (decode ${decodes.incrementAndGet()} in this JVM)")
                val before = sha256(file)
                val decoded = DexFileFactory.loadDexContainer(file, opcodes)
                // The pinned ZIP reader is lazy. Read every entry while this content is current.
                decoded.dexEntryNames.forEach { checkNotNull(decoded.getEntry(it)) }
                check(before.contentEquals(sha256(file)) && stamp == stamp(file)) { "Fixture changed while decoding: $file" }
                result = decoded
                CacheEntry(stamp, SoftReference(decoded))
            }
        }
        return checkNotNull(result)
    }

    private fun sha256(file: File): ByteArray {
        val digest = MessageDigest.getInstance("SHA-256")
        DigestInputStream(file.inputStream(), digest).use { it.transferTo(OutputStream.nullOutputStream()) }
        return digest.digest()
    }

    private fun stamp(file: File): Stamp {
        val length = file.length()
        val modified = file.lastModified()
        val digest = try {
            val directory = MessageDigest.getInstance("SHA-256")
            val metadata = ByteBuffer.allocate(Long.SIZE_BYTES * 3 + Int.SIZE_BYTES)
            fun field(bytes: ByteArray?) {
                directory.update(metadata.clear().putInt(bytes?.size ?: -1).flip())
                if (bytes != null) directory.update(bytes)
            }
            ZipFile(file).use { zip ->
                field(zip.comment?.toByteArray())
                for (entry in zip.entries()) {
                    field(entry.name.toByteArray())
                    field(entry.comment?.toByteArray())
                    field(entry.extra)
                    directory.update(metadata.clear()
                        .putLong(entry.crc).putLong(entry.size).putLong(entry.compressedSize).putInt(entry.method)
                        .array())
                }
            }
            directory.digest()
        } catch (_: IOException) {
            sha256(file)
        }
        return Stamp(length, modified, digest)
    }

    /** The fixture folder, or a skip when the variable is unset. */
    private fun directory(): File {
        val configured = System.getenv(VARIABLE)
        assumeTrue(
            "$VARIABLE is not set, so the TikTok fixture tests skip. Point it at the folder " +
                "that holds the vendor TikTok APKs to run them.",
            !configured.isNullOrBlank(),
        )
        val directory = File(configured!!)
        if (!directory.isDirectory) fail("$VARIABLE names $directory, which is not a folder.")
        return directory
    }

    /** The files in the fixture folder that [accept] takes, sorted by name. */
    fun files(accept: (File) -> Boolean): List<File> {
        val directory = directory()
        val found = directory.listFiles()?.filter { it.isFile && accept(it) }?.sortedBy { it.name }.orEmpty()
        if (found.isEmpty()) fail("$VARIABLE names $directory, which holds none of the TikTok files this test reads.")
        return found
    }

    /**
     * TikTok Lite's APK (#48), from the fixture folder's `lite` subfolder, which keeps it out of
     * every test that reads the TikTok APKs beside it. A fixture folder without it fails.
     */
    fun liteApk(): File {
        val folder = File(directory(), "lite")
        val found = folder.listFiles()?.filter { it.isFile && it.extension == "apk" }.orEmpty()
        if (found.size != 1) fail("$folder holds ${found.size} TikTok Lite APKs, not one: $found")
        return found.single()
    }

    /** Every TikTok APK in the fixture folder. */
    fun apks(): List<File> = files { it.extension == "apk" }

    /** The builds the bundle declares, oldest first. */
    fun declaredVersions(): List<String> = AppCompatibilities.tiktok().single().targets
        .map { checkNotNull(it.version) { "a declared target without a version" } }
        .sortedWith { a, b -> compareVersions(parts(a), parts(b)) }

    /** The universal APK of [version] in the fixture folder, by the APKMirror or the short file name. */
    fun apkOf(version: String): File {
        val found = apks().filter { it.name.contains("_$version-") || it.name == "tiktok-$version.apk" }
        if (found.size != 1) fail("The fixture folder holds ${found.size} universal APKs of TikTok $version, not one: $found")
        return found.single()
    }

    /** One universal APK of every declared build, oldest first. A declared build without one fails. */
    fun declared(): List<File> = declaredVersions().map(::apkOf)

    /**
     * Runs [check] on each declared build's APK and names the build in a failure, since the
     * same assertion message reads alike on every build. Not inline, so a `return` in [check]
     * can't end the test before the later builds were looked at.
     */
    fun forEachDeclared(check: (File) -> Unit) {
        for (apk in declared()) {
            try {
                check(apk)
            } catch (failure: AssertionError) {
                throw AssertionError("${apk.name}: ${failure.message}", failure)
            }
        }
    }

    /** The build an APK in the fixture folder carries, read off its file name. */
    fun versionOf(apk: File): String = Regex("""\d+\.\d+\.\d+""").find(apk.name)?.value
        ?: error("no version in ${apk.name}")

    private fun parts(version: String) = version.split('.').map(String::toInt)

    private fun compareVersions(a: List<Int>, b: List<Int>): Int {
        for (i in 0 until maxOf(a.size, b.size)) {
            val difference = a.getOrElse(i) { 0 } - b.getOrElse(i) { 0 }
            if (difference != 0) return difference
        }
        return 0
    }
}

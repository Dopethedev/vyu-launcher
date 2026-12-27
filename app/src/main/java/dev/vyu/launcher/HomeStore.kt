package dev.vyu.launcher

import android.util.AtomicFile
import java.io.*

// Use one ordered dispatcher for all preview and Home instances in this process.
// A newly started activity must read after the previous one's final queued write.
internal val storageDispatcher = kotlinx.coroutines.Dispatchers.IO.limitedParallelism(1)

internal class HomeStore(directory: File) {
    private val original = AtomicFile(File(directory,"home.bin"))
    private val recovery = AtomicFile(File(directory,"home-recovery.bin"))
    private val arrangement = AtomicFile(File(directory,"home-before-organize.bin"))
    var savedArrangement: Layout? = null
        private set
    private var target: AtomicFile? = null
    val recovering get() = target !== original

    private fun read(file: AtomicFile): Layout? {
        val input = try { file.openRead() }
        catch (e: FileNotFoundException) {
            if (file.baseFile.exists() || File(file.baseFile.path+".bak").exists()) throw e
            return null
        }
        return input.use {
            require(it.channel.size() in 1L..MAX_LAYOUT_BYTES)
            DataInputStream(it.buffered()).use(Layout::decode)
        }
    }

    fun restore(): Layout? {
        target = null
        savedArrangement = null
        try {
            val layout = read(original)
            target = original
            // A missing or damaged optional snapshot must never put Home in recovery.
            if (layout != null) savedArrangement = try { read(arrangement) } catch (_: Exception) { null }
            return layout
        } catch (_: Exception) {
            // Never replace damaged data or a layout written by a newer Vyu.
            // Recovery edits have a separate file. Fail closed if that also fails.
            return try {
                val layout = read(recovery)
                target = recovery
                layout
            } catch (_: Exception) { null }
        }
    }

    // Deleting an image is irreversible. Verify the durable replacement in
    // the same serialized transaction before unlinking any selected copies.
    fun confirms(layout: Layout): Boolean = !recovering && read(original) == layout
    val hasRecoveryFile get() = recovery.baseFile.exists() || File(recovery.baseFile.path+".bak").exists()

    fun write(layout: Layout, beforeOrganization: Layout? = null) {
        val file = checkNotNull(target)
        if (beforeOrganization != null && beforeOrganization.slots !== savedArrangement?.slots) {
            check(!recovering)
            // Commit and verify the previous positions first. A failed snapshot
            // leaves home.bin intact and is retried on the next queued edit.
            val positions = Layout(beforeOrganization.slots)
            write(arrangement, positions)
            check(read(arrangement) == positions)
            savedArrangement = positions
        }
        write(file, layout)
    }

    private fun write(file: AtomicFile, layout: Layout) {
        val stream = file.startWrite()
        try {
            val data = DataOutputStream(stream.buffered())
            layout.encode(data)
            data.flush()
            require(data.size() <= MAX_LAYOUT_BYTES)
            file.finishWrite(stream)
        } catch (error: Throwable) {
            file.failWrite(stream)
            throw error
        }
    }

    companion object { const val MAX_LAYOUT_BYTES = 8 * 1024 * 1024L }
}

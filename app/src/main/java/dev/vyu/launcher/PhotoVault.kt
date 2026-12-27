package dev.vyu.launcher

import android.content.Context
import android.security.keystore.KeyGenParameterSpec
import android.security.keystore.KeyProperties
import java.io.BufferedOutputStream
import java.io.DataInputStream
import java.io.DataOutputStream
import java.io.File
import java.io.IOException
import java.io.OutputStream
import java.security.KeyStore
import javax.crypto.Cipher
import javax.crypto.KeyGenerator
import javax.crypto.SecretKey
import javax.crypto.spec.GCMParameterSpec

// Synchronous worker-only API. All instances share the same key and directories.
// Serialize file publication, migration and pruning across Home and preview.
internal class PhotoVault(private val context: Context) {
    private val directory get() = File(context.noBackupFilesDir, "wallpapers")

    fun write(name: String, encode: (OutputStream) -> Unit) = synchronized(lock) {
        require(accepts(name))
        check(!File(context.filesDir, name).exists())
        publish(name, encode)
    }

    // File format: versioned magic, provider-generated 96-bit IV, ciphertext,
    // 128-bit GCM tag. The authenticated token is stable across layout upgrades.
    private fun publish(name: String, encode: (OutputStream) -> Unit) {
        val dir = directory
        check(dir.isDirectory || dir.mkdirs())
        val target = File(dir, name)
        check(!target.exists())
        val temp = File(dir, name.removeSuffix(".jpg") + ".tmp")
        val cipher = Cipher.getInstance(TRANSFORMATION)
        cipher.init(Cipher.ENCRYPT_MODE, key(create = true))
        val iv = cipher.iv
        check(iv.size == IV_BYTES)
        cipher.updateAAD(name.toByteArray(Charsets.US_ASCII))
        try {
            val length = temp.outputStream().use { file ->
                val out = DataOutputStream(file.buffered())
                out.writeInt(MAGIC)
                out.write(iv)
                val sink = EncryptingSink(cipher, out)
                ZeroingBufferedOutputStream(sink).use(encode)
                // Explicit finalization propagates errors from the provider.
                val count = sink.finish()
                out.flush()
                check(file.channel.size() == HEADER + count + TAG_BYTES)
                file.fd.sync()
                count
            }
            check(temp.length() == HEADER + length + TAG_BYTES)
            check(temp.renameTo(target))
        } finally {
            temp.delete()
        }
    }

    private class ZeroingBufferedOutputStream(out: OutputStream, size: Int = 32 * 1024) :
        BufferedOutputStream(out, size) {
        override fun close() {
            try {
                super.close()
            } finally {
                buf.fill(0)
            }
        }
    }

    private class EncryptingSink(private val cipher: Cipher, private val output: OutputStream) : OutputStream() {
        private var size = 0L
        override fun write(b: Int) = write(byteArrayOf(b.toByte()), 0, 1)
        override fun write(bytes: ByteArray, offset: Int, length: Int) {
            if (length < 0 || length > MAX_BYTES - size) throw IOException("Wallpaper exceeds size limit")
            if (length == 0) return
            size += length
            cipher.update(bytes, offset, length)?.let { output.write(it) }
        }
        fun finish(): Long {
            check(size > 0)
            output.write(cipher.doFinal())
            return size
        }
    }

    // Never return unauthenticated pixels, including when a legacy copy exists.
    fun read(name: String): ByteArray? = synchronized(lock) {
        if (!accepts(name)) return null
        try {
            val file = File(directory, name)
            if (!file.isFile) return null
            file.inputStream().use { stream ->
                val size = stream.channel.size() - HEADER - TAG_BYTES
                if (size !in 1L..MAX_BYTES) return null
                val input = DataInputStream(stream)
                if (input.readInt() != MAGIC) return null
                val iv = ByteArray(IV_BYTES)
                input.readFully(iv)
                val cipher = Cipher.getInstance(TRANSFORMATION)
                cipher.init(Cipher.DECRYPT_MODE, key(create = false), GCMParameterSpec(TAG_BYTES * 8, iv))
                cipher.updateAAD(name.toByteArray(Charsets.US_ASCII))
                val encrypted = ByteArray(size.toInt() + TAG_BYTES)
                input.readFully(encrypted)
                check(input.read() == -1)
                cipher.doFinal(encrypted).also { check(it.size.toLong() == size) }
            }
        } catch (_: Exception) {
            null
        } catch (_: OutOfMemoryError) {
            null
        }
    }

    // Called for the exact token referenced by a restored layout. If interrupted
    // after rename, recheck both copies on the next launch before deleting either.
    fun migrate(name: String): Boolean = synchronized(lock) {
        if (!accepts(name)) return false
        try {
            val legacy = File(context.filesDir, name)
            val target = File(directory, name)
            if (!legacy.exists()) return target.isFile
            if (!legacy.isFile || legacy.length() !in 1L..MAX_BYTES) return false
            if (!target.exists()) publish(name) { out ->
                legacy.inputStream().use { input ->
                    val buffer = ByteArray(8192)
                    try {
                        while (true) {
                            val n = input.read(buffer)
                            if (n < 0) break
                            if (n > 0) out.write(buffer, 0, n)
                        }
                    } finally {
                        buffer.fill(0)
                    }
                }
            }
            val verified = read(name) ?: return false
            try {
                val same = legacy.inputStream().use { input ->
                    val chunk = ByteArray(8192)
                    var offset = 0
                    try {
                        while (true) {
                            val n = input.read(chunk)
                            if (n < 0) break
                            if (n == 0 || n > verified.size - offset) return false
                            for (i in 0 until n) if (chunk[i] != verified[offset + i]) return false
                            offset += n
                        }
                        offset == verified.size
                    } finally {
                        chunk.fill(0)
                    }
                }
                same && legacy.delete()
            } finally {
                verified.fill(0)
            }
        } catch (_: Exception) {
            false
        }
    }

    fun delete(name: String): Boolean = synchronized(lock) {
        if (!accepts(name)) return false
        fun remove(file: File) = !file.exists() || file.isFile && file.delete()
        val legacy = remove(File(context.filesDir, name))
        val vault = remove(File(directory, name))
        legacy && vault
    }

    fun entries(): Set<String> = synchronized(lock) {
        buildSet {
            for (dir in listOf(directory, context.filesDir)) {
                if (!dir.exists() && dir == directory) continue
                val files = dir.listFiles() ?: throw IOException("Wallpaper list unavailable")
                for (file in files) {
                    if (!accepts(file.name)) continue
                    if (!file.isFile) throw IOException("Unreadable wallpaper entry")
                    add(file.name)
                }
            }
        }
    }

    fun clearTemps() = synchronized(lock) {
        fun clear(dir: File, pattern: Regex) {
            dir.listFiles()?.forEach { if (pattern.matches(it.name) && it.isFile) it.delete() }
        }
        clear(directory, TEMP)
        clear(context.filesDir, TEMP)
        clear(context.cacheDir, SOURCE)
    }

    private fun key(create: Boolean): SecretKey {
        val store = KeyStore.getInstance(PROVIDER).apply { load(null) }
        val existing = store.getKey(ALIAS, null)
        if (existing != null) return existing as SecretKey
        // A transient lookup failure must never replace an existing wallpaper key.
        check(create && !store.containsAlias(ALIAS))
        check(directory.list()?.none { accepts(it) } == true)
        val spec = KeyGenParameterSpec.Builder(ALIAS,
            KeyProperties.PURPOSE_ENCRYPT or KeyProperties.PURPOSE_DECRYPT)
            .setKeySize(256)
            .setBlockModes(KeyProperties.BLOCK_MODE_GCM)
            .setEncryptionPaddings(KeyProperties.ENCRYPTION_PADDING_NONE)
            .setRandomizedEncryptionRequired(true)
            .build()
        return KeyGenerator.getInstance(KeyProperties.KEY_ALGORITHM_AES, PROVIDER).run {
            init(spec)
            generateKey()
        }
    }

    companion object {
        private val lock = Any()
        private const val PROVIDER = "AndroidKeyStore"
        private const val ALIAS = "dev.vyu.launcher.wallpapers.v1"
        private const val TRANSFORMATION = "AES/GCM/NoPadding"
        private const val MAGIC = 0x56595501
        private const val IV_BYTES = 12
        private const val TAG_BYTES = 16
        private const val HEADER = 4 + IV_BYTES
        private const val MAX_BYTES = 16L * 1024 * 1024
        private const val UUID = "[a-f0-9]{8}-[a-f0-9]{4}-[a-f0-9]{4}-[a-f0-9]{4}-[a-f0-9]{12}"
        private val NAME = Regex("sky-$UUID[.]jpg")
        private val TEMP = Regex("sky-$UUID[.]tmp")
        private val SOURCE = Regex("import-$UUID[.]tmp")
        fun accepts(name: String): Boolean = NAME.matches(name)
    }
}

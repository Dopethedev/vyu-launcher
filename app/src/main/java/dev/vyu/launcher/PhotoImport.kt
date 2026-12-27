package dev.vyu.launcher

import android.content.ContentResolver
import android.content.Context
import android.content.res.AssetFileDescriptor
import android.graphics.*
import android.net.Uri
import android.os.Build
import android.os.ParcelFileDescriptor
import androidx.exifinterface.media.ExifInterface
import kotlinx.coroutines.*
import java.io.*
import java.util.UUID
import kotlin.coroutines.EmptyCoroutineContext
import kotlin.coroutines.resume
import kotlin.coroutines.resumeWithException

private const val MAX_EDGE = 2560
private const val MAX_BYTES = 32 * 1024 * 1024
private const val MAX_PIXELS = 68_000_000L
private const val COPY_TIMEOUT_MS = 30_000L

// The resolver enforces the picker's access grant. Never interpret a provider
// name or a path in the returned Uri as a local file.
suspend fun importPhoto(context: Context, uri: Uri): String? {
    if (uri.scheme != ContentResolver.SCHEME_CONTENT || uri.authority.isNullOrBlank()) return null
    return storePhoto(context) { context.contentResolver.openInputStream(uri) }
}

private val imports = Dispatchers.IO.limitedParallelism(1)

internal suspend fun storePhoto(context: Context, open: () -> InputStream?): String? {
    val token = UUID.randomUUID().toString()
    val name = "sky-$token.jpg"
    val vault = PhotoVault(context.applicationContext)
    val scratch = File(context.cacheDir, "import-$token.tmp")
    val unlinkEarly = Build.VERSION.SDK_INT < 28 || Build.VERSION.SDK_INT >= 31
    var published = false
    try {
        currentCoroutineContext().ensureActive()
        val source = withTimeoutOrNull(COPY_TIMEOUT_MS) {
            copyToScratch(scratch, unlinkEarly, open)
        } ?: return null
        var closed = false
        var cleaned = unlinkEarly
        try {
            return withContext(imports) {
                val image = try {
                    ensureActive()
                    source.seek(0L)
                    decodePhoto(source, scratch)
                } finally {
                    closed = true
                    runCatching { source.close() }
                    if (!cleaned) {
                        cleaned = true
                        scratch.delete()
                    }
                }
                try {
                    ensureActive()
                    vault.write(name) { output ->
                        check(image.compress(Bitmap.CompressFormat.JPEG, 94, output))
                        ensureActive()
                    }
                    published = true
                } finally {
                    image.recycle()
                }
                name
            }
        } finally {
            if (!closed || !cleaned) withContext(NonCancellable + Dispatchers.IO) {
                if (!closed) runCatching { source.close() }
                if (!cleaned) scratch.delete()
            }
        }
    } catch (cancelled: CancellationException) {
        // Cancellation can also race the return to the main thread after
        // publishing the ciphertext but before Customize owns the token.
        if (published) withContext(NonCancellable + imports) { vault.delete(name) }
        throw cancelled
    } catch (_: Exception) {
        return null
    } catch (_: OutOfMemoryError) {
        return null
    }
}

private suspend fun copyToScratch(
    scratch: File,
    unlinkEarly: Boolean,
    open: () -> InputStream?
): RandomAccessFile {
    val stateLock = Any()
    var cancelled = false
    var activeStream: InputStream? = null
    var workerThread: Thread? = null
    var handoff: RandomAccessFile? = null
    try {
        suspendCancellableCoroutine<Unit> { cont ->
            cont.invokeOnCancellation {
                val streamToClose: InputStream?
                synchronized(stateLock) {
                    cancelled = true
                    streamToClose = activeStream
                    activeStream = null
                    workerThread?.interrupt()
                }
                if (streamToClose != null) {
                    runCatching {
                        Dispatchers.IO.dispatch(EmptyCoroutineContext, Runnable {
                            runCatching { streamToClose.close() }
                        })
                    }
                }
            }
            Dispatchers.IO.dispatch(EmptyCoroutineContext, Runnable {
                val current = Thread.currentThread()
                val alreadyCancelled = synchronized(stateLock) {
                    if (cancelled) true
                    else {
                        workerThread = current
                        false
                    }
                }
                if (alreadyCancelled) return@Runnable
                var source: RandomAccessFile? = null
                var handedOff = false
                try {
                    val openedStream = requireNotNull(open())
                    val streamCancelled = synchronized(stateLock) {
                        if (cancelled) true
                        else {
                            activeStream = openedStream
                            false
                        }
                    }
                    if (streamCancelled) {
                        runCatching { openedStream.close() }
                        return@Runnable
                    }
                    try {
                        // On API 26-27 and 31+, unlink before reading any source bytes.
                        // The open descriptor is seekable and disappears on close, including process death.
                        // On API 28-30, keep the scratch path only during ImageDecoder, then delete in finally.
                        val openedFile = RandomAccessFile(scratch, "rw")
                        source = openedFile
                        if (unlinkEarly) check(scratch.delete())
                        val buffer = ByteArray(32768)
                        var total = 0
                        try {
                            while (true) {
                                if (synchronized(stateLock) { cancelled }) return@Runnable
                                val n = openedStream.read(buffer)
                                if (n == -1) break
                                require(n in 1..MAX_BYTES - total)
                                total += n
                                openedFile.write(buffer, 0, n)
                            }
                            require(total > 0)
                        } finally {
                            buffer.fill(0)
                        }
                    } finally {
                        synchronized(stateLock) { activeStream = null }
                        runCatching { openedStream.close() }
                    }
                    val accept = synchronized(stateLock) {
                        if (cancelled) false
                        else {
                            handoff = source
                            true
                        }
                    }
                    if (!accept) return@Runnable
                    handedOff = true
                    cont.resume(Unit)
                } catch (t: Throwable) {
                    val shouldResume = synchronized(stateLock) { !cancelled }
                    if (shouldResume) cont.resumeWithException(t)
                } finally {
                    synchronized(stateLock) {
                        workerThread = null
                        Thread.interrupted()
                    }
                    if (!handedOff) {
                        source?.let { runCatching { it.close() } }
                        scratch.delete()
                    }
                }
            })
        }
        val ready = synchronized(stateLock) {
            val file = handoff
            handoff = null
            file
        }
        return ready ?: throw CancellationException("Photo import cancelled")
    } catch (t: Throwable) {
        val leftover = synchronized(stateLock) {
            cancelled = true
            val file = handoff
            handoff = null
            file
        }
        if (leftover != null || !unlinkEarly) {
            withContext(NonCancellable + Dispatchers.IO) {
                leftover?.let { runCatching { it.close() } }
                if (!unlinkEarly) scratch.delete()
            }
        }
        throw t
    }
}

private fun validateSize(w: Int, h: Int) {
    require(w > 0 && h > 0 && w.toLong() * h <= MAX_PIXELS && maxOf(w, h) <= 65535)
}

private fun decodePhoto(source: RandomAccessFile, scratch: File): Bitmap {
    if (Build.VERSION.SDK_INT >= 28) {
        val decoderSource = if (Build.VERSION.SDK_INT >= 31) {
            val length = source.length()
            ImageDecoder.createSource {
                AssetFileDescriptor(ParcelFileDescriptor.dup(source.fd), 0L, length)
            }
        } else {
            ImageDecoder.createSource(scratch)
        }
        return ImageDecoder.decodeBitmap(decoderSource) { d, info, _ ->
            val (w, h) = info.size.run { width to height }
            validateSize(w, h)
            d.allocator = ImageDecoder.ALLOCATOR_SOFTWARE
            d.setTargetColorSpace(ColorSpace.get(ColorSpace.Named.SRGB))
            val scale = minOf(1.0, MAX_EDGE.toDouble() / maxOf(w, h))
            d.setTargetSize(maxOf(1, (w * scale).toInt()), maxOf(1, (h * scale).toInt()))
        }
    }
    val options = BitmapFactory.Options().apply { inJustDecodeBounds = true }
    BitmapFactory.decodeFileDescriptor(source.fd, null, options)
    validateSize(options.outWidth, options.outHeight)
    options.inJustDecodeBounds = false
    options.inPreferredConfig = Bitmap.Config.ARGB_8888
    options.inPreferredColorSpace = ColorSpace.get(ColorSpace.Named.SRGB)
    options.inSampleSize = 1
    while (maxOf(options.outWidth, options.outHeight) > MAX_EDGE * options.inSampleSize)
        options.inSampleSize *= 2
    source.seek(0L)
    val orientation = runCatching {
        ExifInterface(source.fd).getAttributeInt(ExifInterface.TAG_ORIENTATION, 1)
    }.getOrDefault(1)
    source.seek(0L)
    val image = requireNotNull(BitmapFactory.decodeFileDescriptor(source.fd, null, options))
    val transform = Matrix().apply {
        when (orientation) {
            2 -> setScale(-1f, 1f)
            3 -> setRotate(180f)
            4 -> setScale(1f, -1f)
            5 -> { setRotate(90f); postScale(-1f, 1f) }
            6 -> setRotate(90f)
            7 -> { setRotate(-90f); postScale(-1f, 1f) }
            8 -> setRotate(-90f)
            else -> return image
        }
    }
    return try {
        Bitmap.createBitmap(image, 0, 0, image.width, image.height, transform, true).also {
            if (it !== image) image.recycle()
        }
    } catch (t: Throwable) {
        image.recycle()
        throw t
    }
}

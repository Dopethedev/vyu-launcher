package dev.vyu.launcher

import android.content.ContentResolver
import android.content.Context
import android.graphics.*
import androidx.exifinterface.media.ExifInterface
import android.net.Uri
import android.os.Build
import kotlinx.coroutines.*
import java.io.*
import java.util.UUID
import java.nio.channels.FileChannel

private const val MAX_EDGE = 2560
private const val MAX_BYTES = 32 * 1024 * 1024
private const val MAX_PIXELS = 128_000_000L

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
    var published = false
    try {
        return withContext(imports) {
            ensureActive()
            // Unlink before reading any source bytes. The open descriptor is
            // seekable for EXIF and disappears on close, including process death.
            val scratch = File(context.cacheDir,"import-$token.tmp")
            val image = RandomAccessFile(scratch,"rw").use { source ->
                check(scratch.delete())
                requireNotNull(open()).use { input ->
                    val buffer = ByteArray(32768)
                    var total = 0
                    try {
                        while (true) {
                            ensureActive()
                            val n = input.read(buffer)
                            if (n == -1) break
                            require(n in 1..MAX_BYTES-total)
                            total += n
                            source.write(buffer,0,n)
                        }
                        require(total > 0)
                    } finally {
                        buffer.fill(0)
                    }
                }
                ensureActive()
                source.seek(0L)
                decodePhoto(source)
            }
            try {
                ensureActive()
                vault.write(name) { output ->
                    check(image.compress(Bitmap.CompressFormat.JPEG,94,output))
                    ensureActive()
                }
                published = true
            } finally {
                image.recycle()
            }
            name
        }
    } catch (cancelled: CancellationException) {
        // Cancellation can also race the return to the main thread after
        // publishing the ciphertext but before Customize owns the token.
        if (published) withContext(NonCancellable+imports) { vault.delete(name) }
        throw cancelled
    } catch (_: Exception) {
        return null
    }
}

private fun validateSize(w: Int, h: Int) {
    require(w > 0 && h > 0 && w.toLong()*h <= MAX_PIXELS && maxOf(w,h) <= 65535)
}

private fun decodePhoto(source: RandomAccessFile): Bitmap {
    if (Build.VERSION.SDK_INT >= 28) {
        val bytes = source.channel.map(FileChannel.MapMode.READ_ONLY,0L,source.length())
        return ImageDecoder.decodeBitmap(ImageDecoder.createSource(bytes)) { d, info, _ ->
            val (w,h) = info.size.run { width to height }
            validateSize(w,h)
            d.allocator = ImageDecoder.ALLOCATOR_SOFTWARE
            d.setTargetColorSpace(ColorSpace.get(ColorSpace.Named.SRGB))
            val scale = minOf(1.0, MAX_EDGE.toDouble()/maxOf(w,h))
            d.setTargetSize(maxOf(1,(w*scale).toInt()),maxOf(1,(h*scale).toInt()))
        }
    }
    val options = BitmapFactory.Options().apply { inJustDecodeBounds=true }
    BitmapFactory.decodeFileDescriptor(source.fd,null,options)
    validateSize(options.outWidth,options.outHeight)
    options.inJustDecodeBounds=false
    options.inSampleSize=1
    while (maxOf(options.outWidth,options.outHeight) > MAX_EDGE*options.inSampleSize)
        options.inSampleSize *= 2
    source.seek(0L)
    val orientation = runCatching {
        ExifInterface(source.fd).getAttributeInt(ExifInterface.TAG_ORIENTATION,1)
    }.getOrDefault(1)
    source.seek(0L)
    val image = requireNotNull(BitmapFactory.decodeFileDescriptor(source.fd,null,options))
    val transform = Matrix().apply {
        when (orientation) {
            2 -> setScale(-1f,1f)
            3 -> setRotate(180f)
            4 -> setScale(1f,-1f)
            5 -> { setRotate(90f); postScale(-1f,1f) }
            6 -> setRotate(90f)
            7 -> { setRotate(-90f); postScale(-1f,1f) }
            8 -> setRotate(-90f)
            else -> return image
        }
    }
    return Bitmap.createBitmap(image,0,0,image.width,image.height,transform,true).also {
        if (it !== image) image.recycle()
    }
}

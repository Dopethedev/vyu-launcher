package dev.vyu.launcher

import android.content.ContentResolver
import android.content.Context
import android.net.Uri
import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream
import java.io.DataInputStream
import java.io.DataOutputStream
import java.io.InputStream
import java.security.MessageDigest
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull

private val BACKUP_MAGIC = byteArrayOf(0x56, 0x59, 0x55, 0x42) // "VYUB"
internal const val BACKUP_FORMAT_VERSION = 1
private const val DIGEST_BYTES = 32
internal const val HEADER_BYTES = 4 + 4 + 4 + DIGEST_BYTES
internal const val MAX_BACKUP_PAYLOAD_BYTES = 1 * 1024 * 1024
internal const val MAX_BACKUP_FILE_BYTES = HEADER_BYTES + MAX_BACKUP_PAYLOAD_BYTES
private const val BACKUP_IO_TIMEOUT_MS = 15_000L
internal const val BACKUP_FILE_NAME = "vyu-layout-backup.vyu"

internal data class ReconciledBackup(
    val layout: Layout,
    val shortcuts: Int,
    val folders: Int,
    val skippedApps: Int,
    val themeLabelRes: Int
)

private fun sanitizeLook(look: Look): Look {
    val wall = if (PhotoVault.accepts(look.wall) || Preset.entries.none { it.wall == look.wall }) {
        Preset.Tide.wall
    } else {
        look.wall
    }
    val iconSet = if (look.plate == null && look.iconSet.isNotEmpty()) "" else look.iconSet
    return if (wall == look.wall && iconSet == look.iconSet) look
    else look.copy(wall = wall, iconSet = iconSet)
}

internal fun sanitizeForExport(layout: Layout): Layout {
    val cleanLook = sanitizeLook(layout.look)
    return if (cleanLook == layout.look) layout else layout.copy(look = cleanLook)
}

private fun sha256(bytes: ByteArray): ByteArray =
    MessageDigest.getInstance("SHA-256").digest(bytes)

internal fun encodeBackup(layout: Layout): ByteArray {
    val clean = sanitizeForExport(layout)
    val payloadBuffer = ByteArrayOutputStream()
    DataOutputStream(payloadBuffer).use(clean::encode)
    val payload = payloadBuffer.toByteArray()
    require(payload.size in 1..MAX_BACKUP_PAYLOAD_BYTES) { "Backup payload exceeds size limit" }
    val digest = sha256(payload)
    val envelope = ByteArrayOutputStream(HEADER_BYTES + payload.size)
    DataOutputStream(envelope).use { out ->
        out.write(BACKUP_MAGIC)
        out.writeInt(BACKUP_FORMAT_VERSION)
        out.writeInt(payload.size)
        out.write(digest)
        out.write(payload)
    }
    return envelope.toByteArray()
}

internal fun decodeBackup(bytes: ByteArray): Layout? {
    if (bytes.size !in (HEADER_BYTES + 1)..MAX_BACKUP_FILE_BYTES) return null
    return try {
        val input = DataInputStream(ByteArrayInputStream(bytes))
        val magic = ByteArray(BACKUP_MAGIC.size)
        input.readFully(magic)
        if (!magic.contentEquals(BACKUP_MAGIC)) return null
        val version = input.readInt()
        if (version != BACKUP_FORMAT_VERSION) return null
        val payloadLength = input.readInt()
        if (payloadLength !in 1..MAX_BACKUP_PAYLOAD_BYTES) return null
        if (bytes.size != HEADER_BYTES + payloadLength) return null
        val expectedDigest = ByteArray(DIGEST_BYTES)
        input.readFully(expectedDigest)
        val payload = ByteArray(payloadLength)
        input.readFully(payload)
        if (input.read() != -1) return null
        val actualDigest = sha256(payload)
        if (!MessageDigest.isEqual(expectedDigest, actualDigest)) return null
        val decoded = DataInputStream(ByteArrayInputStream(payload)).use(Layout::decode)
        val cleanLook = sanitizeLook(decoded.look)
        if (cleanLook == decoded.look) decoded else decoded.copy(look = cleanLook)
    } catch (_: Exception) {
        null
    } catch (_: OutOfMemoryError) {
        null
    }
}

internal fun reconcileBackup(
    imported: Layout,
    installed: List<App>,
    capacity: Int
): ReconciledBackup = reconcileBackupIds(imported, installed.map(App::id), capacity)

internal fun reconcileBackupIds(
    imported: Layout,
    installedIds: Collection<String>,
    capacity: Int
): ReconciledBackup {
    val byId = HashSet<String>(installedIds.size)
    val byComponent = HashMap<String, String>(installedIds.size)
    for (id in installedIds) {
        if (id.isEmpty()) continue
        byId.add(id)
        val component = id.substringAfter(':', "")
        if (component.isNotEmpty()) byComponent.putIfAbsent(component, id)
    }

    val placed = HashSet<String>()
    var shortcuts = 0
    var folders = 0
    var skippedApps = 0

    fun resolveApp(id: String): String? {
        if (id in byId) return id
        val component = id.substringAfter(':', "")
        return if (component.isNotEmpty()) byComponent[component] else null
    }

    fun prune(tile: Tile?): Tile? {
        if (tile == null) return null
        if (tile.folder) {
            if (!tile.id.startsWith("#") || tile.id == CLOCK || tile.id in placed) return null
            val kept = ArrayList<String>(tile.children.size)
            for (child in tile.children) {
                if (child.startsWith("#")) continue
                val resolved = resolveApp(child)
                if (resolved == null) {
                    skippedApps++
                } else if (placed.add(resolved)) {
                    kept.add(resolved)
                }
            }
            if (kept.isEmpty()) return null
            placed.add(tile.id)
            folders++
            shortcuts += kept.size
            return if (kept == tile.children) tile else tile.copy(children = kept)
        }
        if (tile.id == CLOCK) {
            if (!placed.add(CLOCK)) return null
            shortcuts++
            return tile
        }
        if (tile.id.startsWith("#")) return null
        val resolved = resolveApp(tile.id)
        if (resolved == null) {
            skippedApps++
            return null
        }
        if (!placed.add(resolved)) return null
        shortcuts++
        return if (resolved == tile.id) tile else tile.copy(id = resolved)
    }

    val result = MutableList<Tile?>(DOCK) { index -> prune(imported.slots.getOrNull(index)) }
    val step = capacity.coerceAtLeast(1)
    for (start in DOCK until imported.slots.size step step) {
        val old = imported.slots.subList(start, minOf(start + step, imported.slots.size))
        val remaining = old.map(::prune)
        if (remaining.any { it != null } || old.all { it == null }) result.addAll(remaining)
    }
    while (result.size > DOCK && result.last() == null) result.removeAt(result.lastIndex)
    val safeLook = sanitizeLook(imported.look)
    val reconciled = Layout(result, safeLook)
    return ReconciledBackup(
        layout = reconciled,
        shortcuts = shortcuts,
        folders = folders,
        skippedApps = skippedApps,
        themeLabelRes = Preset.forWall(safeLook.wall).label
    )
}

internal fun readBoundedBackup(
    input: InputStream,
    checkActive: () -> Unit = {}
): ByteArray? {
    val out = ByteArrayOutputStream()
    val buffer = ByteArray(8192)
    var total = 0
    while (true) {
        checkActive()
        val read = input.read(buffer)
        if (read < 0) break
        if (read == 0) continue
        if (read > MAX_BACKUP_FILE_BYTES - total) return null
        out.write(buffer, 0, read)
        total += read
    }
    return out.toByteArray()
}

internal suspend fun exportBackupToUri(context: Context, uri: Uri, layout: Layout): Boolean =
    withTimeoutOrNull(BACKUP_IO_TIMEOUT_MS) {
        withContext(Dispatchers.IO) {
            try {
                if (uri.scheme == ContentResolver.SCHEME_CONTENT && uri.authority.isNullOrBlank()) {
                    return@withContext false
                }
                val bytes = encodeBackup(layout)
                val resolver = (context.applicationContext ?: context).contentResolver
                val stream = try {
                    resolver.openOutputStream(uri, "wt")
                } catch (cancelled: CancellationException) {
                    throw cancelled
                } catch (_: Throwable) {
                    null
                } ?: resolver.openOutputStream(uri, "w") ?: return@withContext false
                stream.use { out ->
                    out.write(bytes)
                    out.flush()
                }
                true
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (_: Throwable) {
                false
            }
        }
    } ?: false

internal suspend fun importBackupFromUri(context: Context, uri: Uri): Layout? =
    withTimeoutOrNull(BACKUP_IO_TIMEOUT_MS) {
        withContext(Dispatchers.IO) {
            try {
                if (uri.scheme == ContentResolver.SCHEME_CONTENT && uri.authority.isNullOrBlank()) {
                    return@withContext null
                }
                val resolver = (context.applicationContext ?: context).contentResolver
                val stream = resolver.openInputStream(uri) ?: return@withContext null
                val bytes = stream.use { input ->
                    readBoundedBackup(input) { ensureActive() }
                } ?: return@withContext null
                decodeBackup(bytes)
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (_: Throwable) {
                null
            }
        }
    }

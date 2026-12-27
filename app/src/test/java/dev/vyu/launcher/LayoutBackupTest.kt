package dev.vyu.launcher

import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream
import java.io.DataInputStream
import java.io.DataOutputStream
import java.io.InputStream
import java.security.MessageDigest
import org.junit.Assert.*
import org.junit.Test

class LayoutBackupTest {
    private fun rawEnvelope(
        payload: ByteArray,
        magic: ByteArray = "VYUB".toByteArray(Charsets.US_ASCII),
        version: Int = BACKUP_FORMAT_VERSION,
        declaredLength: Int = payload.size,
        digest: ByteArray = MessageDigest.getInstance("SHA-256").digest(payload)
    ): ByteArray {
        val out = ByteArrayOutputStream()
        DataOutputStream(out).use { data ->
            data.write(magic)
            data.writeInt(version)
            data.writeInt(declaredLength)
            data.write(digest)
            data.write(payload)
        }
        return out.toByteArray()
    }

    private fun rawLayoutBytes(layout: Layout): ByteArray {
        val out = ByteArrayOutputStream()
        DataOutputStream(out).use(layout::encode)
        return out.toByteArray()
    }

    @Test fun fullRoundTripPreservesDockPagesFoldersClockStudioAndAllPreferences() {
        val slots = listOf(
            Tile("0:com.phone/.Dialer"),
            null,
            Tile("0:com.cam/.Camera"),
            Tile("0:com.web/.Browser"),
            Tile(CLOCK),
            null,
            Tile("#work", "Work 工具", listOf("0:com.mail/.Main", "0:com.notes/.Main")),
            Tile("0:com.maps/.Main"),
            null,
            Tile("0:com.music/.Player")
        )
        val cases = listOf(
            Preset.Apex.applyTo(Look()).copy(
                large = true,
                reduced = true,
                showStatus = false,
                chargeAnimation = false,
                protectPhotos = false,
                hideBeforeTyping = true,
                dragOnlyEditing = true
            ),
            Preset.Koi.applyTo(Look()).copy(
                large = false,
                reduced = true,
                showStatus = true,
                chargeAnimation = false,
                protectPhotos = true,
                hideBeforeTyping = false,
                dragOnlyEditing = true
            ),
            Preset.Dawn.applyTo(Look()).copy(
                hue = 145,
                opacity = 63,
                large = true,
                reduced = false,
                showStatus = false,
                chargeAnimation = true,
                protectPhotos = false,
                hideBeforeTyping = true,
                dragOnlyEditing = false
            )
        )
        for (look in cases) {
            val layout = Layout(slots, look)
            val encoded = encodeBackup(layout)
            assertArrayEquals(encoded, encodeBackup(layout))
            assertTrue(encoded.size > HEADER_BYTES)
            assertEquals('V'.code.toByte(), encoded[0])
            assertEquals('Y'.code.toByte(), encoded[1])
            assertEquals('U'.code.toByte(), encoded[2])
            assertEquals('B'.code.toByte(), encoded[3])
            DataInputStream(ByteArrayInputStream(encoded)).use { data ->
                data.skipBytes(4)
                assertEquals(BACKUP_FORMAT_VERSION, data.readInt())
                assertEquals(encoded.size - HEADER_BYTES, data.readInt())
            }
            assertEquals(layout, decodeBackup(encoded))
        }
    }

    @Test fun exportStripsPrivatePhotoWallAndNormalizesInvalidIconSet() {
        val photoToken = "sky-12345678-1234-1234-1234-123456789abc.jpg"
        assertTrue(PhotoVault.accepts(photoToken))
        val dock = listOf(Tile("0:com.a/.Main"), null, null, null)

        // Private photo with Studio finish strips only the photo token while keeping valid Studio iconSet.
        val studioPhoto = Layout(
            dock,
            Preset.Koi.applyTo(Look()).copy(wall = photoToken)
        )
        val sanitizedStudio = sanitizeForExport(studioPhoto)
        assertEquals("tide", sanitizedStudio.look.wall)
        assertEquals("koi", sanitizedStudio.look.iconSet)
        assertEquals(Preset.Koi.plate, sanitizedStudio.look.plate)

        val encoded = encodeBackup(studioPhoto)
        val text = encoded.toString(Charsets.ISO_8859_1)
        assertFalse(text.contains("sky-"))
        assertFalse(text.contains("12345678-1234-1234-1234-123456789abc"))
        assertEquals(sanitizedStudio, decodeBackup(encoded))

        // Unknown / non-preset walls normalize to "tide".
        for (badWall in listOf("sky-legacy.jpg", "unknown_wall", "")) {
            val cleaned = sanitizeForExport(Layout(dock, Look(wall = badWall)))
            assertEquals("tide", cleaned.look.wall)
        }

        // Invalid iconSet values normalize to "" whenever plate == null.
        val clearWithIconSet = Layout(dock, Look(style = Finish.Clear, wall = "glacier", iconSet = "koi"))
        assertNull(clearWithIconSet.look.plate)
        assertEquals("", sanitizeForExport(clearWithIconSet).look.iconSet)

        val nonStudioIconSet = Layout(dock, Look(style = Finish.Tinted, wall = "volt", iconSet = "volt"))
        assertNull(nonStudioIconSet.look.plate)
        assertEquals("", sanitizeForExport(nonStudioIconSet).look.iconSet)

        val photoInIconSet = Layout(dock, Look(style = Finish.Tinted, wall = "tide", iconSet = photoToken))
        assertNull(photoInIconSet.look.plate)
        assertEquals("", sanitizeForExport(photoInIconSet).look.iconSet)
        assertFalse(encodeBackup(photoInIconSet).toString(Charsets.ISO_8859_1).contains("sky-"))
    }

    @Test fun decodeRejectsTruncatedCorruptTamperedOversizedAndInvalidPayloads() {
        val layout = Layout(
            listOf(Tile("0:com.a/.Main"), null, Tile(CLOCK), null, Tile("0:com.b/.Main")),
            Preset.Volt.applyTo(Look())
        )
        val valid = encodeBackup(layout)
        val payload = valid.copyOfRange(HEADER_BYTES, valid.size)

        // Truncated & empty inputs
        assertNull(decodeBackup(ByteArray(0)))
        assertNull(decodeBackup(valid.copyOf(3)))
        assertNull(decodeBackup(valid.copyOf(HEADER_BYTES)))
        assertNull(decodeBackup(valid.copyOf(valid.size - 1)))

        // Wrong magic bytes
        for (i in 0 until 4) {
            val badMagic = valid.copyOf().apply { this[i] = (this[i].toInt() xor 0x01).toByte() }
            assertNull(decodeBackup(badMagic))
        }

        // Unsupported format versions
        for (version in listOf(0, 2, -1, 99)) {
            assertNull(decodeBackup(rawEnvelope(payload, version = version)))
        }

        // Trailing bytes rejected
        assertNull(decodeBackup(valid + byteArrayOf(0x00)))
        assertNull(decodeBackup(valid + byteArrayOf(0x01, 0x02)))

        // Flipped bit in payload (SHA-256 mismatch)
        for (offset in listOf(HEADER_BYTES, HEADER_BYTES + payload.size / 2, valid.lastIndex)) {
            val flipped = valid.copyOf().apply { this[offset] = (this[offset].toInt() xor 0x04).toByte() }
            assertNull(decodeBackup(flipped))
        }

        // Flipped bit in digest (SHA-256 mismatch)
        for (offset in listOf(12, 27, 43)) {
            val flipped = valid.copyOf().apply { this[offset] = (this[offset].toInt() xor 0x80).toByte() }
            assertNull(decodeBackup(flipped))
        }

        // Oversized or non-positive declared payload lengths
        for (badLength in listOf(0, -1, payload.size - 1, payload.size + 1, MAX_BACKUP_PAYLOAD_BYTES + 1, Int.MAX_VALUE)) {
            assertNull(decodeBackup(rawEnvelope(payload, declaredLength = badLength)))
        }

        // Valid envelope wrapping invalid Layout payload (duplicate shortcut ID)
        val duplicatePayload = rawLayoutBytes(Layout(List(DOCK) { Tile("0:com.dup/.Main") }))
        assertNull(decodeBackup(rawEnvelope(duplicatePayload)))
    }

    @Test fun decodeSanitizesCraftedPrivateWallsAndInvalidIconSet() {
        val dock = listOf(Tile("0:com.a/.Main"), null, null, null)

        // Valid signed envelope containing a crafted sky-* vault token
        val photoToken = "sky-12345678-1234-1234-1234-123456789abc.jpg"
        val craftedPhotoPayload = rawLayoutBytes(Layout(dock, Look(wall = photoToken)))
        val decodedPhoto = decodeBackup(rawEnvelope(craftedPhotoPayload))
        assertNotNull(decodedPhoto)
        assertEquals("tide", decodedPhoto!!.look.wall)

        // Valid signed envelope containing an unknown wallpaper key
        val craftedUnknownPayload = rawLayoutBytes(Layout(dock, Look(wall = "crafted-wall")))
        val decodedUnknown = decodeBackup(rawEnvelope(craftedUnknownPayload))
        assertNotNull(decodedUnknown)
        assertEquals("tide", decodedUnknown!!.look.wall)

        // Hand-crafted v6 Layout payload with style=Clear and iconSet="koi" (plate == null)
        val craftedV6 = ByteArrayOutputStream().also { out ->
            DataOutputStream(out).use { data ->
                data.writeInt(6)
                data.writeInt(DOCK)
                data.writeUTF("0:com.a/.Main")
                data.writeUTF("")
                data.writeInt(0)
                repeat(DOCK - 1) { data.writeUTF("") }
                data.writeUTF(Finish.Clear.name)
                data.writeInt(200)
                data.writeBoolean(false)
                data.writeUTF("glacier")
                data.writeBoolean(false)
                data.writeInt(18)
                data.writeUTF("koi")
                data.writeBoolean(true)
                data.writeBoolean(true)
                data.writeBoolean(true)
                data.writeBoolean(false)
                data.writeBoolean(false)
            }
        }.toByteArray()
        val decodedV6 = decodeBackup(rawEnvelope(craftedV6))
        assertNotNull(decodedV6)
        assertEquals("glacier", decodedV6!!.look.wall)
        assertEquals("", decodedV6.look.iconSet)
    }

    @Test fun readBoundedBackupStopsEarlyOnOversizedStream() {
        var totalRead = 0
        val endless = object : InputStream() {
            override fun read(): Int {
                totalRead++
                return 0x41
            }

            override fun read(b: ByteArray, off: Int, len: Int): Int {
                val chunk = minOf(len, 8192)
                b.fill(0x41, off, off + chunk)
                totalRead += chunk
                return chunk
            }
        }
        assertNull(readBoundedBackup(endless))
        assertTrue(totalRead <= MAX_BACKUP_FILE_BYTES + 8192)
    }

    @Test fun reconcileMapsExactRemapsSerialsDeduplicatesPrunesAndCollapsesEmptyPages() {
        val installed = listOf(
            "0:com.a/.Main",
            "11:com.b/.Main",
            "11:com.c/.Main",
            "2:com.shared/.Main",
            "9:com.shared/.Main",
            "11:com.last/.Main"
        )
        val dock = listOf(
            Tile("0:com.a/.Main"),
            null,
            Tile("0:com.missingDock/.Main"),
            Tile("0:com.b/.Main")
        )
        val page0 = listOf(
            Tile(CLOCK),
            Tile(
                "#kept",
                "Keep",
                listOf("0:com.c/.Main", "0:com.missingChild/.Main", "7:com.b/.Main")
            ),
            null,
            Tile("#empty", "Gone", listOf("0:com.gone1/.Main", "0:com.gone2/.Main"))
        )
        val page1AllMissing = listOf(
            Tile("0:com.gonePage1/.Main"),
            null,
            Tile("0:com.gonePage2/.Main"),
            null
        )
        val page2Blank = listOf<Tile?>(null, null, null, null)
        val page3Surviving = listOf(
            null,
            Tile("5:com.shared/.Main"),
            Tile("9:com.shared/.Main"),
            Tile("0:com.last/.Main")
        )
        val imported = Layout(
            dock + page0 + page1AllMissing + page2Blank + page3Surviving,
            Preset.Koi.applyTo(Look())
        )

        val result = reconcileBackupIds(imported, installed, capacity = 4)
        val layout = result.layout

        assertEquals(
            listOf(Tile("0:com.a/.Main"), null, null, Tile("11:com.b/.Main")),
            layout.slots.take(DOCK)
        )
        assertEquals(
            listOf(
                Tile(CLOCK),
                Tile("#kept", "Keep", listOf("11:com.c/.Main")),
                null,
                null
            ),
            layout.slots.subList(DOCK, DOCK + 4)
        )
        assertEquals(
            listOf<Tile?>(null, null, null, null),
            layout.slots.subList(DOCK + 4, DOCK + 8)
        )
        assertEquals(
            listOf(
                null,
                Tile("2:com.shared/.Main"),
                Tile("9:com.shared/.Main"),
                Tile("11:com.last/.Main")
            ),
            layout.slots.subList(DOCK + 8, DOCK + 12)
        )
        assertEquals(DOCK + 12, layout.slots.size)
        assertEquals(7, result.shortcuts)
        assertEquals(1, result.folders)
        assertEquals(6, result.skippedApps)
        assertEquals(Preset.Koi.label, result.themeLabelRes)

        // Ensure reconciled layout is valid for serialization and has zero duplicate IDs.
        assertEquals(layout, decodeBackup(encodeBackup(layout)))
    }

    @Test fun reconcileAllMissingAppsKeepsDockLengthFourAndTrimsTrailingNulls() {
        val imported = Layout(
            listOf(
                Tile("0:com.missing1/.Main"),
                Tile("0:com.missing2/.Main"),
                null,
                Tile("0:com.missing3/.Main"),
                Tile("0:com.missing4/.Main"),
                Tile("#f", "Empty", listOf("0:com.missing5/.Main"))
            ),
            Look(wall = "sky-12345678-1234-1234-1234-123456789abc.jpg")
        )
        val result = reconcileBackupIds(imported, emptyList(), capacity = 4)
        assertEquals(List<Tile?>(DOCK) { null }, result.layout.slots)
        assertEquals("tide", result.layout.look.wall)
        assertEquals(0, result.shortcuts)
        assertEquals(0, result.folders)
        assertEquals(5, result.skippedApps)
        assertEquals(Preset.Tide.label, result.themeLabelRes)
        assertEquals(result.layout, decodeBackup(encodeBackup(result.layout)))
    }
}

package be.jellepauwels.wtracker.map

import org.junit.Assert.assertEquals
import org.junit.Test
import java.io.File

class RegionDownloaderTest {

    @Test
    fun sha256HexMatchesKnownDigest() {
        val tmp = File.createTempFile("wtracker-sha-", ".bin")
        try {
            tmp.writeText("abc", Charsets.UTF_8)
            assertEquals(
                "ba7816bf8f01cfea414140de5dae2223b00361a396177a9cb410ff61f20015ad",
                sha256Hex(tmp),
            )
        } finally {
            tmp.delete()
        }
    }

    @Test
    fun downloadingProgressClampsToUnitRange() {
        assertEquals(0.5f, DownloadState.Downloading(50L, 100L).progress, 0.0001f)
        assertEquals(1.0f, DownloadState.Downloading(150L, 100L).progress, 0.0001f)
        assertEquals(-1f, DownloadState.Downloading(0L, 0L).progress, 0.0001f)
    }
}

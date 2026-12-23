package code.bot.bdm.settings

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class AppSettingsTest {

    @Test
    fun backupCodecRoundTripsSettings() {
        val original = AppSettings(
            downloadFolderUri = "content://com.android.externalstorage.documents/tree/primary%3ADownload",
            connectionsPerDownload = 12,
            maxActiveDownloads = 5,
            wifiOnly = true,
            speedLimitBytesPerSec = 512L * 1024L,
            themeMode = AppThemeMode.DARK,
            dynamicColor = false,
            adblockEnabled = true,
            clipboardDetectionEnabled = false,
        )

        val encoded = SettingsBackupCodec.encode(original)
        val decoded = SettingsBackupCodec.decode(encoded)

        assertEquals(original, decoded)
    }

    @Test
    fun backupCodecRejectsInvalidHeader() {
        assertNull(SettingsBackupCodec.decode("NOT_A_BACKUP\nfoo=bar"))
        assertNull(SettingsBackupCodec.decode(""))
    }

    @Test
    fun clipboardLinkDetectorExtractsHttpAndHttpsUrlsOnly() {
        assertEquals(
            "https://example.com/file.zip",
            ClipboardLinkDetector.extractHttpUrl("Download this: https://example.com/file.zip."),
        )
        assertEquals(
            "http://cdn.example.org/video.mp4",
            ClipboardLinkDetector.extractHttpUrl("http://cdn.example.org/video.mp4"),
        )
        assertNull(ClipboardLinkDetector.extractHttpUrl("javascript:alert(1)"))
        assertNull(ClipboardLinkDetector.extractHttpUrl("file:///etc/passwd"))
        assertNull(ClipboardLinkDetector.extractHttpUrl("just some plain text"))
        assertNull(ClipboardLinkDetector.extractHttpUrl(null))
    }

    @Test
    fun folderPathFormatterDecodesSafTreeUri() {
        assertEquals(
            "Internal storage/BDM",
            FolderPathFormatter.toDisplayPath(
                "content://com.android.externalstorage.documents/tree/primary%3ABDM",
                "Default",
            ),
        )
        assertEquals(
            "Internal storage/Download/Videos",
            FolderPathFormatter.toDisplayPath(
                "content://com.android.externalstorage.documents/tree/primary%3ADownload%2FVideos",
                "Default",
            ),
        )
        assertEquals(
            "Default",
            FolderPathFormatter.toDisplayPath("", "Default"),
        )
    }
}


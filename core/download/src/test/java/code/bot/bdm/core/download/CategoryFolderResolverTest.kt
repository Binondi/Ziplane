package code.bot.bdm.core.download

import org.junit.Assert.assertEquals
import org.junit.Test

class CategoryFolderResolverTest {

    @Test
    fun mapsExtensionsToCategorySubfolders() {
        assertEquals("Videos", CategoryFolderResolver.folderNameFor("movie.mkv"))
        assertEquals("Videos", CategoryFolderResolver.folderNameFor("stream.m3u8"))
        assertEquals("Audio", CategoryFolderResolver.folderNameFor("song.FLAC"))
        assertEquals("Documents", CategoryFolderResolver.folderNameFor("notes.pdf"))
        assertEquals("Archives", CategoryFolderResolver.folderNameFor("backup.zip"))
        assertEquals("Apps", CategoryFolderResolver.folderNameFor("bdm.apk"))
        assertEquals("Images", CategoryFolderResolver.folderNameFor("cover.webp"))
        assertEquals("Other", CategoryFolderResolver.folderNameFor("LICENSE"))
    }
}


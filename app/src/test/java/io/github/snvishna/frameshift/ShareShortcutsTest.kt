package io.github.snvishna.frameshift

import io.github.snvishna.frameshift.data.local.AlbumWithCount
import io.github.snvishna.frameshift.ui.share.ShareShortcuts
import io.github.snvishna.frameshift.ui.share.orderAlbumsForShare
import io.github.snvishna.frameshift.ui.share.selectShortcutAlbums
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** Which albums the share sheet lists first and publishes as Direct Share targets. */
class ShareShortcutsTest {

    private fun album(id: Long, lastSyncedAt: Long, cover: String? = "/cover/$id.jpg") = AlbumWithCount(
        id = id,
        name = "Album $id",
        sourceType = "CLOUD_PHOTO_PICKER",
        createdAt = 0L,
        lastSyncedAt = lastSyncedAt,
        coverFilePath = cover,
        photoCount = 1
    )

    private val albums = listOf(album(1, 100), album(2, 500), album(3, 300), album(4, 400), album(5, 200), album(6, 600))

    @Test
    fun `without recent shares, newest albums come first`() {
        assertEquals(listOf(6L, 2L, 4L, 3L), selectShortcutAlbums(albums, emptyList()).map { it.albumId })
    }

    @Test
    fun `recent share albums lead, in the order they were used`() {
        assertEquals(listOf(5L, 1L, 6L, 2L), selectShortcutAlbums(albums, listOf(5L, 1L)).map { it.albumId })
    }

    @Test
    fun `deleted and repeated recent ids are skipped`() {
        assertEquals(listOf(3L, 6L, 2L, 4L), selectShortcutAlbums(albums, listOf(99L, 3L, 3L)).map { it.albumId })
    }

    @Test
    fun `at most four targets, fewer when there are fewer albums`() {
        assertEquals(4, selectShortcutAlbums(albums, (1L..6L).toList()).size)
        assertEquals(listOf(1L), selectShortcutAlbums(listOf(album(1, 0)), emptyList()).map { it.albumId })
        assertTrue(selectShortcutAlbums(emptyList(), listOf(1L)).isEmpty())
        assertTrue(selectShortcutAlbums(albums, emptyList(), limit = 0).isEmpty())
    }

    @Test
    fun `targets carry name and cover`() {
        val spec = selectShortcutAlbums(listOf(album(7, 0, cover = null)), emptyList()).single()
        assertEquals("Album 7", spec.name)
        assertNull(spec.coverPath)
    }

    @Test
    fun `chooser lists every album`() {
        assertEquals(listOf(4L, 6L, 2L, 3L, 5L, 1L), orderAlbumsForShare(albums, listOf(4L)).map { it.id })
    }

    @Test
    fun `shortcut ids round trip`() {
        assertEquals(12L, ShareShortcuts.albumIdFromShortcutId(ShareShortcuts.shortcutId(12L)))
        assertNull(ShareShortcuts.albumIdFromShortcutId(null))
        assertNull(ShareShortcuts.albumIdFromShortcutId("album_x"))
        assertNull(ShareShortcuts.albumIdFromShortcutId("album_-3"))
        assertNull(ShareShortcuts.albumIdFromShortcutId("photo_3"))
    }
}

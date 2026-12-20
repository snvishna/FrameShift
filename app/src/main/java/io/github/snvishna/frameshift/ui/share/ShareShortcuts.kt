package io.github.snvishna.frameshift.ui.share

import android.content.Context
import android.content.Intent
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.os.Build
import android.util.Log
import androidx.core.content.pm.ShortcutInfoCompat
import androidx.core.content.pm.ShortcutManagerCompat
import androidx.core.graphics.drawable.IconCompat
import androidx.core.graphics.scale
import io.github.snvishna.frameshift.MainActivity
import io.github.snvishna.frameshift.R
import io.github.snvishna.frameshift.data.local.AlbumWithCount
import io.github.snvishna.frameshift.data.preferences.SettingsRepository
import io.github.snvishna.frameshift.data.repository.AlbumRepository
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.FlowPreview
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.debounce
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.launch
import java.io.File
import kotlin.math.max
import kotlin.math.min

/** One album as a Direct Share target. */
data class ShareShortcutSpec(val albumId: Long, val name: String, val coverPath: String?)

/**
 * Publishes the albums people share to most as Direct Share targets, so "Beach" shows up right in
 * Android's share sheet (Android 10+). Tapping one opens [ShareActivity] with the shortcut's id,
 * which adds the photos straight to that album. Kept in sync with the album list and the albums
 * recently chosen from the share sheet.
 */
class ShareShortcuts(
    private val context: Context,
    private val albumRepository: AlbumRepository,
    private val settingsRepository: SettingsRepository
) {
    @OptIn(FlowPreview::class)
    fun start(scope: CoroutineScope) {
        scope.launch {
            combine(
                albumRepository.observeAlbumsWithCount(),
                settingsRepository.settingsFlow.map { it.recentShareAlbumIds }.distinctUntilChanged()
            ) { albums, recent -> albums to recent }
                .debounce(DEBOUNCE_MS)
                .map { (albums, recent) -> Snapshot(albums.map { it.id }.toSet(), selectShortcutAlbums(albums, recent)) }
                .distinctUntilChanged()
                .collect { publish(it) }
        }
    }

    private data class Snapshot(val allAlbumIds: Set<Long>, val targets: List<ShareShortcutSpec>)

    private fun publish(snapshot: Snapshot) {
        runCatching {
            // Deleted albums must also leave the share sheet's cache of long-lived shortcuts.
            val stale = ShortcutManagerCompat
                .getShortcuts(context, ShortcutManagerCompat.FLAG_MATCH_DYNAMIC or ShortcutManagerCompat.FLAG_MATCH_CACHED)
                .map { it.id }
                .filter { id -> albumIdFromShortcutId(id)?.let { it !in snapshot.allAlbumIds } == true }
            if (stale.isNotEmpty()) ShortcutManagerCompat.removeLongLivedShortcuts(context, stale)
            ShortcutManagerCompat.setDynamicShortcuts(context, snapshot.targets.map(::buildShortcut))
        }.onFailure { Log.w(TAG, "Could not update share shortcuts", it) }
    }

    private fun buildShortcut(spec: ShareShortcutSpec): ShortcutInfoCompat {
        // Opened from the launcher (older Android), a shortcut just opens the app.
        val launchIntent = Intent(context, MainActivity::class.java)
            .setAction(Intent.ACTION_MAIN)
        val builder = ShortcutInfoCompat.Builder(context, shortcutId(spec.albumId))
            .setShortLabel(spec.name)
            .setLongLabel(spec.name)
            .setIcon(coverIcon(spec.coverPath) ?: IconCompat.createWithResource(context, R.mipmap.ic_launcher))
            .setIntent(launchIntent)
            .setLongLived(true)
            .setCategories(setOf(SHARE_CATEGORY))
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            builder.setExcludedFromSurfaces(ShortcutInfoCompat.SURFACE_LAUNCHER)
        }
        return builder.build()
    }

    /** A small square crop of the album cover, sized as an adaptive icon (108 dp). */
    private fun coverIcon(path: String?): IconCompat? {
        val file = path?.let(::File)?.takeIf { it.isFile } ?: return null
        return runCatching {
            val sizePx = min(MAX_ICON_PX, (108 * context.resources.displayMetrics.density).toInt()).coerceAtLeast(48)
            val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
            BitmapFactory.decodeFile(file.path, bounds)
            if (bounds.outWidth <= 0 || bounds.outHeight <= 0) return null
            var sample = 1
            while (min(bounds.outWidth, bounds.outHeight) / (sample * 2) >= sizePx) sample *= 2
            val decoded = BitmapFactory.decodeFile(file.path, BitmapFactory.Options().apply { inSampleSize = sample })
                ?: return null
            val side = min(decoded.width, decoded.height)
            val square = Bitmap.createBitmap(decoded, (decoded.width - side) / 2, (decoded.height - side) / 2, side, side)
            val scaled = square.scale(sizePx, sizePx)
            if (square !== decoded) decoded.recycle()
            // The photo fills the whole adaptive layer; the launcher mask trims its edges.
            IconCompat.createWithAdaptiveBitmap(scaled)
        }.getOrNull()
    }

    companion object {
        /** Our extra with the album id (the shortcut's own launch intent). */
        const val EXTRA_ALBUM_ID = "io.github.snvishna.frameshift.extra.ALBUM_ID"

        /** Must match the category in `res/xml/shortcuts.xml`. */
        const val SHARE_CATEGORY = "io.github.snvishna.frameshift.category.SHARE_TO_ALBUM"

        const val MAX_TARGETS = 4
        private const val SHORTCUT_PREFIX = "album_"
        private const val DEBOUNCE_MS = 1_000L
        private const val MAX_ICON_PX = 432
        private const val TAG = "ShareShortcuts"

        fun shortcutId(albumId: Long): String = "$SHORTCUT_PREFIX$albumId"

        fun albumIdFromShortcutId(id: String?): Long? =
            id?.takeIf { it.startsWith(SHORTCUT_PREFIX) }
                ?.removePrefix(SHORTCUT_PREFIX)
                ?.toLongOrNull()
                ?.takeIf { it > 0L }

        /** Tells Android an album was just shared to, which helps rank its target. */
        fun reportUsed(context: Context, albumId: Long) {
            runCatching { ShortcutManagerCompat.reportShortcutUsed(context, shortcutId(albumId)) }
        }
    }
}

/**
 * Albums in the order the share sheet offers them: those recently shared to first (most recent
 * first), then the rest by when they last changed (newest first).
 */
fun orderAlbumsForShare(albums: List<AlbumWithCount>, recentShareAlbumIds: List<Long>): List<AlbumWithCount> {
    val byId = albums.associateBy { it.id }
    val recent = recentShareAlbumIds.distinct().mapNotNull { byId[it] }
    val recentIds = recent.map { it.id }.toSet()
    val rest = albums.filter { it.id !in recentIds }.sortedByDescending { it.lastSyncedAt }
    return recent + rest
}

/** The albums published as Direct Share targets: the first [limit] of [orderAlbumsForShare]. */
fun selectShortcutAlbums(
    albums: List<AlbumWithCount>,
    recentShareAlbumIds: List<Long>,
    limit: Int = ShareShortcuts.MAX_TARGETS
): List<ShareShortcutSpec> =
    orderAlbumsForShare(albums, recentShareAlbumIds)
        .take(max(0, limit))
        .map { ShareShortcutSpec(it.id, it.name, it.coverFilePath) }

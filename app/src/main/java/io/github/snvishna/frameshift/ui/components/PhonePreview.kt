package io.github.snvishna.frameshift.ui.components

import androidx.compose.animation.AnimatedContent
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Home
import androidx.compose.material.icons.filled.Lock
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ColorFilter
import androidx.compose.ui.graphics.ColorMatrix
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import io.github.snvishna.frameshift.R
import io.github.snvishna.frameshift.data.photos.imageModelOf
import io.github.snvishna.frameshift.data.preferences.SystemThemeMode
import io.github.snvishna.frameshift.data.preferences.WallpaperScaleMode
import io.github.snvishna.frameshift.ui.theme.TimerMonoFamily
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalResources
import io.github.snvishna.frameshift.data.preferences.DEFAULT_FILL_AMOUNT
import io.github.snvishna.frameshift.wallpaper.FaceLocator
import io.github.snvishna.frameshift.wallpaper.MlKitFaceLocator
import io.github.snvishna.frameshift.wallpaper.WallpaperApplier
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlin.math.roundToInt
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

private const val PLACEHOLDER = "placeholder"

/**
 * A small phone showing [photoPath] the way it will look as the home or lock screen wallpaper:
 * fitted, tinted and dimmed. With [untouchedLabel] the phone shows that FrameShift leaves this
 * screen alone instead of a photo.
 */
@Composable
fun PhonePreview(
    photoPath: String?,
    isLockScreen: Boolean,
    scaleMode: WallpaperScaleMode,
    systemThemeMode: SystemThemeMode,
    dimAmount: Float,
    modifier: Modifier = Modifier,
    untouchedLabel: String? = null,
    fillAmount: Float = DEFAULT_FILL_AMOUNT
) {
    val isDark = isSystemInDarkTheme()
    val shape = RoundedCornerShape(26.dp)
    val themeColorFilter = remember(systemThemeMode, isDark) { themeColorFilter(systemThemeMode, isDark) }
    val image = imageModelOf(photoPath)
    val resources = LocalResources.current
    val screenRatio = remember(resources) {
        val metrics = resources.displayMetrics
        val w = minOf(metrics.widthPixels, metrics.heightPixels).coerceAtLeast(1)
        val h = maxOf(metrics.widthPixels, metrics.heightPixels).coerceAtLeast(1)
        (w.toFloat() / h).coerceIn(0.4f, 0.65f)
    }

    Box(
        modifier = modifier
            .fillMaxWidth()
            .aspectRatio(screenRatio)
            .clip(shape)
            .border(4.dp, MaterialTheme.colorScheme.outline.copy(alpha = 0.55f), shape)
            .background(if (isDark) Color(0xFF0A0C10) else Color(0xFFEBE7E0))
    ) {
        if (untouchedLabel != null) {
            Column(
                modifier = Modifier
                    .fillMaxSize()
                    .background(MaterialTheme.colorScheme.surfaceVariant)
                    .padding(14.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(8.dp, Alignment.CenterVertically)
            ) {
                Icon(
                    imageVector = if (isLockScreen) Icons.Filled.Lock else Icons.Filled.Home,
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.onSurfaceVariant
                )
                Text(
                    text = untouchedLabel,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    textAlign = TextAlign.Center
                )
            }
            return@Box
        }

        AnimatedContent(
            targetState = photoPath?.takeIf { image != null } ?: PLACEHOLDER,
            label = "wallpaper_preview",
            modifier = Modifier.fillMaxSize()
        ) { path ->
            if (path == PLACEHOLDER) {
                Image(
                    painter = painterResource(R.drawable.img_wallpaper_placeholder),
                    contentDescription = stringResource(R.string.cd_phone_preview),
                    contentScale = ContentScale.Crop,
                    colorFilter = themeColorFilter,
                    modifier = Modifier.fillMaxSize()
                )
            } else {
                RenderedWallpaper(
                    path = path,
                    screenRatio = screenRatio,
                    scaleMode = scaleMode,
                    fillAmount = fillAmount,
                    systemThemeMode = systemThemeMode,
                    dimAmount = dimAmount,
                    isDark = isDark
                )
            }
        }

        if (image == null) PlaceholderTint(systemThemeMode, isDark, dimAmount)
        if (isLockScreen) LockScreenOverlay(Modifier.fillMaxSize()) else HomeScreenOverlay(Modifier.fillMaxSize())
    }
}

/**
 * The photo drawn by the same code that sets the real wallpaper, at preview size, so fit, zoom,
 * soft edges, colors and dimming look exactly as they will on the phone. Faces are found once per photo.
 */
@Composable
private fun RenderedWallpaper(
    path: String,
    screenRatio: Float,
    scaleMode: WallpaperScaleMode,
    fillAmount: Float,
    systemThemeMode: SystemThemeMode,
    dimAmount: Float,
    isDark: Boolean
) {
    val appContext = LocalContext.current.applicationContext
    val renderer = remember(path) {
        var cached: List<android.graphics.Rect>? = null
        val faces = MlKitFaceLocator()
        WallpaperApplier(appContext, FaceLocator { bitmap -> cached ?: faces.locateFaces(bitmap).also { cached = it } })
    }
    var rendered by remember(path) { mutableStateOf<ImageBitmap?>(null) }
    LaunchedEffect(path, scaleMode, fillAmount, systemThemeMode, dimAmount, isDark) {
        val width = PREVIEW_RENDER_WIDTH
        val height = (width / screenRatio).roundToInt()
        val bitmap = withContext(Dispatchers.IO) {
            runCatching {
                renderer.renderPhoto(imageModelOf(path) ?: return@runCatching null, width, height, scaleMode, fillAmount, systemThemeMode, dimAmount, isDark)
            }.getOrNull()
        }
        if (bitmap != null) rendered = bitmap.asImageBitmap()
    }
    rendered?.let { image ->
        Image(
            bitmap = image,
            contentDescription = stringResource(R.string.cd_phone_preview),
            contentScale = ContentScale.Crop,
            modifier = Modifier.fillMaxSize()
        )
    }
}

@Composable
private fun PlaceholderTint(systemThemeMode: SystemThemeMode, isDark: Boolean, dimAmount: Float) {
    if (systemThemeMode == SystemThemeMode.SYSTEM_ACCENT_HARMONY) {
        Box(
            modifier = Modifier
                .fillMaxSize()
                .background(MaterialTheme.colorScheme.primary.copy(alpha = if (isDark) 0.14f else 0.10f))
        )
    }
    if (dimAmount > 0.01f) {
        Box(
            modifier = Modifier
                .fillMaxSize()
                .background(Color.Black.copy(alpha = dimAmount))
        )
    }
}

private const val PREVIEW_RENDER_WIDTH = 360

private fun themeColorFilter(mode: SystemThemeMode, isDark: Boolean): ColorFilter? {
    if (mode == SystemThemeMode.ORIGINAL) return null
    val scale = if (isDark) 0.85f else 1.04f
    val offset = if (isDark) -6f else 8f
    return ColorFilter.colorMatrix(
        ColorMatrix(
            floatArrayOf(
                scale, 0f, 0f, 0f, offset,
                0f, scale, 0f, 0f, offset,
                0f, 0f, scale, 0f, offset,
                0f, 0f, 0f, 1f, 0f
            )
        )
    )
}

@Composable
private fun LockScreenOverlay(modifier: Modifier = Modifier) {
    val timeText = remember { SimpleDateFormat("HH:mm", Locale.getDefault()).format(Date()) }
    val dateText = remember { SimpleDateFormat("EEE, MMM d", Locale.getDefault()).format(Date()) }
    Box(modifier = modifier.padding(top = 26.dp, bottom = 12.dp)) {
        Column(
            modifier = Modifier.align(Alignment.TopCenter),
            horizontalAlignment = Alignment.CenterHorizontally
        ) {
            Icon(
                imageVector = Icons.Filled.Lock,
                contentDescription = null,
                tint = Color.White.copy(alpha = 0.85f),
                modifier = Modifier.size(11.dp)
            )
            Spacer(modifier = Modifier.height(4.dp))
            Text(
                text = timeText,
                style = MaterialTheme.typography.headlineMedium.copy(
                    fontFamily = TimerMonoFamily,
                    fontSize = 26.sp,
                    fontWeight = FontWeight.SemiBold
                ),
                color = Color.White
            )
            Text(
                text = dateText,
                style = MaterialTheme.typography.labelSmall,
                color = Color.White.copy(alpha = 0.88f)
            )
        }
        Box(
            modifier = Modifier
                .align(Alignment.BottomCenter)
                .width(44.dp)
                .height(3.dp)
                .clip(CircleShape)
                .background(Color.White.copy(alpha = 0.72f))
        )
    }
}

@Composable
private fun HomeScreenOverlay(modifier: Modifier = Modifier) {
    Box(modifier = modifier.padding(horizontal = 10.dp, vertical = 12.dp)) {
        Row(
            modifier = Modifier
                .align(Alignment.BottomCenter)
                .fillMaxWidth()
                .clip(RoundedCornerShape(14.dp))
                .background(Color.Black.copy(alpha = 0.30f))
                .padding(horizontal = 8.dp, vertical = 7.dp),
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            repeat(4) {
                Box(
                    modifier = Modifier
                        .size(18.dp)
                        .clip(RoundedCornerShape(6.dp))
                        .background(Color.White.copy(alpha = 0.42f))
                )
            }
        }
    }
}

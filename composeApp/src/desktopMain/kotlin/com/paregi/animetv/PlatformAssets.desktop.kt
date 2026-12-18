package com.paregi.animetv

import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.painter.BitmapPainter
import androidx.compose.ui.graphics.painter.ColorPainter
import androidx.compose.ui.graphics.painter.Painter
import androidx.compose.ui.graphics.toComposeImageBitmap
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.platform.Font
import coil3.ImageLoader
import coil3.PlatformContext
import coil3.disk.DiskCache
import coil3.disk.directory
import coil3.memory.MemoryCache
import java.io.File
import java.lang.ref.WeakReference
import java.util.Locale
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch
import org.jetbrains.skia.Image

private const val MAX_MEMORY_IMAGE_CACHE_BYTES = 128L * 1024L * 1024L
private const val MAX_DISK_IMAGE_CACHE_BYTES = 64L * 1024L * 1024L
private const val MAX_CACHED_RESOURCES = 48

private val imageLoaderLock = Any()
private val resourceCacheLock = Any()
private val fontCacheLock = Any()
private val cacheCleanupScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
private var cachedImageLoaderRef: WeakReference<ImageLoader>? = null

private val drawableExtensions = listOf("png", "jpg", "webp")
private val resourceBitmapCache = object : LinkedHashMap<String, ImageBitmap>(MAX_CACHED_RESOURCES, 0.75f, true) {
    override fun removeEldestEntry(eldest: MutableMap.MutableEntry<String, ImageBitmap>?): Boolean =
        size > MAX_CACHED_RESOURCES
}
private val missingResources = HashSet<String>()
private val loadedFontFamilies = HashMap<Boolean, FontFamily>()

internal fun resolveDesktopCacheDir(): File {
    val osName = System.getProperty("os.name").orEmpty().lowercase(Locale.ROOT)
    val userHome = System.getProperty("user.home").orEmpty()
    val base = when {
        osName.contains("win") -> System.getenv("LOCALAPPDATA")?.takeIf { it.isNotBlank() }
            ?.let(::File) ?: File(userHome, "AppData/Local")
        osName.contains("mac") -> File(userHome, "Library/Caches")
        else -> System.getenv("XDG_CACHE_HOME")?.takeIf { it.isNotBlank() }
            ?.let(::File) ?: File(userHome, ".cache")
    }
    return File(base, "AnimeTV")
}

internal fun loadDesktopResourceBytes(path: String): ByteArray? {
    val loader = object {}.javaClass.classLoader
    return loader?.getResourceAsStream(path)?.use { it.readBytes() }
}

actual fun buildPlatformImageLoader(context: PlatformContext): ImageLoader {
    val cacheDir = File(resolveDesktopCacheDir(), "coil_image_cache")
    return ImageLoader.Builder(context)
        .memoryCache {
            MemoryCache.Builder()
                .maxSizeBytes(MAX_MEMORY_IMAGE_CACHE_BYTES)
                .build()
        }
        .diskCache {
            DiskCache.Builder()
                .directory(cacheDir)
                .maxSizeBytes(MAX_DISK_IMAGE_CACHE_BYTES)
                .build()
        }
        .build()
        .also { loader ->
            synchronized(imageLoaderLock) {
                cachedImageLoaderRef = WeakReference(loader)
            }
        }
}

actual fun clearPlatformImageCache() {
    synchronized(resourceCacheLock) {
        resourceBitmapCache.clear()
        missingResources.clear()
    }
    val loader = synchronized(imageLoaderLock) { cachedImageLoaderRef?.get() }
    loader?.memoryCache?.clear()
    cacheCleanupScope.launch {
        val diskCache = loader?.diskCache
        if (diskCache != null) {
            runCatching { diskCache.clear() }
        } else {
            runCatching { File(resolveDesktopCacheDir(), "coil_image_cache").deleteRecursively() }
        }
    }
}

@Composable
actual fun platformImagePainter(resourceName: String): Painter {
    return remember(resourceName) {
        val bitmap = loadResourceBitmap(resourceName)
        if (bitmap != null) BitmapPainter(bitmap) else ColorPainter(Color.Transparent)
    }
}

private fun loadResourceBitmap(resourceName: String): ImageBitmap? {
    if (resourceName.isBlank()) return null
    synchronized(resourceCacheLock) {
        resourceBitmapCache[resourceName]?.let { return it }
        if (resourceName in missingResources) return null
    }
    val bytes = drawableExtensions.firstNotNullOfOrNull { ext ->
        loadDesktopResourceBytes("drawable/$resourceName.$ext")
    }
    val bitmap = bytes?.let { data ->
        runCatching { Image.makeFromEncoded(data).toComposeImageBitmap() }.getOrNull()
    }
    synchronized(resourceCacheLock) {
        if (bitmap != null) {
            resourceBitmapCache[resourceName] = bitmap
        } else {
            missingResources.add(resourceName)
        }
    }
    return bitmap
}

@Composable
actual fun platformFontFamily(icon: Boolean): FontFamily {
    return remember(icon) {
        synchronized(fontCacheLock) {
            loadedFontFamilies[icon]?.let { return@remember it }
            val fileName = if (icon) "font/paregi_icons.ttf" else "font/firac.ttf"
            val loaded = loadDesktopResourceBytes(fileName)?.let { bytes ->
                runCatching { FontFamily(Font(identity = fileName, data = bytes)) }.getOrNull()
            } ?: FontFamily.Default
            loadedFontFamilies[icon] = loaded
            loaded
        }
    }
}

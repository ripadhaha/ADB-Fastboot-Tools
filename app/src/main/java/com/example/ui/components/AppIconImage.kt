package com.example.ui.components

import android.content.Context
import android.content.pm.PackageManager
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.drawable.Drawable
import android.net.Uri
import android.provider.OpenableColumns
import android.util.LruCache
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.AddCircleOutline
import androidx.compose.material.icons.filled.Android
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.SettingsApplications
import androidx.compose.material3.Icon
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.produceState
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.example.ui.theme.BorderGlow
import com.example.ui.theme.CyberBackground
import com.example.ui.theme.CyberSurfaceElevated
import com.example.ui.theme.NeonCyan
import com.example.ui.theme.NeonGreen
import com.example.ui.theme.NeonPurple
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File
import java.io.FileOutputStream
import java.util.concurrent.ConcurrentHashMap

private object AppIconCache {
  private val cache = LruCache<String, ImageBitmap>(180)
  private val missing = ConcurrentHashMap<String, Boolean>()

  fun get(key: String): ImageBitmap? = cache.get(key)
  fun put(key: String, bitmap: ImageBitmap) {
    missing.remove(key)
    cache.put(key, bitmap)
  }

  fun isKnownMissing(key: String): Boolean = missing.containsKey(key)
  fun markMissing(key: String) {
    missing[key] = true
  }
}

private fun drawableToImageBitmap(drawable: Drawable, targetPx: Int = 96): ImageBitmap {
  val bitmap = Bitmap.createBitmap(targetPx, targetPx, Bitmap.Config.ARGB_8888)
  val canvas = Canvas(bitmap)
  drawable.setBounds(0, 0, targetPx, targetPx)
  drawable.draw(canvas)
  return bitmap.asImageBitmap()
}

private fun loadInstalledPackageIcon(context: Context, packageName: String): ImageBitmap? {
  if (packageName.isBlank()) return null
  AppIconCache.get(packageName)?.let { return it }
  if (AppIconCache.isKnownMissing(packageName)) return null
  return try {
    val drawable = context.packageManager.getApplicationIcon(packageName)
    val bmp = drawableToImageBitmap(drawable, 96)
    AppIconCache.put(packageName, bmp)
    bmp
  } catch (_: PackageManager.NameNotFoundException) {
    AppIconCache.markMissing(packageName)
    null
  } catch (_: Throwable) {
    null
  }
}

private fun loadApkUriIcon(context: Context, uri: Uri): ImageBitmap? {
  val cacheKey = "apk_uri:$uri"
  AppIconCache.get(cacheKey)?.let { return it }
  if (AppIconCache.isKnownMissing(cacheKey)) return null

  var tempFile: File? = null
  return try {
    var fileSize = 0L
    context.contentResolver.query(uri, arrayOf(OpenableColumns.SIZE), null, null, null)?.use { c ->
      if (c.moveToFirst()) {
        val idx = c.getColumnIndex(OpenableColumns.SIZE)
        if (idx >= 0) fileSize = c.getLong(idx)
      }
    }
    // Avoid copying extremely large APK files just for a thumbnail preview
    if (fileSize > 45L * 1024L * 1024L) {
      AppIconCache.markMissing(cacheKey)
      return null
    }

    tempFile = File(context.cacheDir, "apk_icon_preview_${uri.hashCode()}.apk")
    val copied = context.contentResolver.openInputStream(uri)?.use { input ->
      FileOutputStream(tempFile).use { output ->
        input.copyTo(output, bufferSize = 32 * 1024)
      }
      true
    } ?: false

    if (!copied || !tempFile.exists()) {
      AppIconCache.markMissing(cacheKey)
      return null
    }

    val pm = context.packageManager
    val pkgInfo = pm.getPackageArchiveInfo(tempFile.absolutePath, 0)
    val appInfo = pkgInfo?.applicationInfo
    if (appInfo == null) {
      AppIconCache.markMissing(cacheKey)
      return null
    }
    appInfo.sourceDir = tempFile.absolutePath
    appInfo.publicSourceDir = tempFile.absolutePath
    val drawable = appInfo.loadIcon(pm)
    val bmp = drawableToImageBitmap(drawable, 96)
    AppIconCache.put(cacheKey, bmp)
    bmp
  } catch (_: Throwable) {
    AppIconCache.markMissing(cacheKey)
    null
  } finally {
    try {
      tempFile?.delete()
    } catch (_: Throwable) {
    }
  }
}

@Composable
fun rememberAppIconBitmap(packageName: String): ImageBitmap? {
  val context = LocalContext.current
  val cached = AppIconCache.get(packageName)
  val state by produceState<ImageBitmap?>(initialValue = cached, key1 = packageName) {
    if (value == null && !AppIconCache.isKnownMissing(packageName)) {
      value = withContext(Dispatchers.IO) {
        loadInstalledPackageIcon(context, packageName)
      }
    }
  }
  return state
}

@Composable
fun rememberApkUriIconBitmap(apkUri: Uri?): ImageBitmap? {
  val context = LocalContext.current
  val cacheKey = apkUri?.let { "apk_uri:$it" }
  val cached = cacheKey?.let { AppIconCache.get(it) }
  val state by produceState<ImageBitmap?>(initialValue = cached, key1 = apkUri) {
    if (apkUri == null) {
      value = null
    } else if (value == null && cacheKey != null && !AppIconCache.isKnownMissing(cacheKey)) {
      value = withContext(Dispatchers.IO) {
        loadApkUriIcon(context, apkUri)
      }
    }
  }
  return state
}

/**
 * Displays the real native Android application icon loaded from PackageManager
 * (with in-memory LRU caching on Dispatchers.IO), falling back to a styled
 * Material icon badge when the package is not installed locally on this device.
 */
@Composable
fun AppPackageIcon(
  packageName: String,
  isSystemApp: Boolean,
  isEnabled: Boolean = true,
  isSelected: Boolean = false,
  size: Dp = 38.dp,
  modifier: Modifier = Modifier
) {
  val iconBitmap = rememberAppIconBitmap(packageName)
  val shape = RoundedCornerShape(10.dp)
  val accentColor = if (isSystemApp) NeonPurple else NeonCyan

  Box(
    modifier = modifier.size(size),
    contentAlignment = Alignment.Center
  ) {
    Box(
      modifier = Modifier
        .fillMaxSize()
        .clip(shape)
        .background(
          if (iconBitmap != null) CyberSurfaceElevated.copy(alpha = 0.45f)
          else accentColor.copy(alpha = if (isEnabled) 0.14f else 0.07f)
        )
        .border(
          width = if (isSelected) 1.2.dp else 0.6.dp,
          color = if (isSelected) NeonGreen else BorderGlow.copy(alpha = 0.65f),
          shape = shape
        )
        .padding(if (iconBitmap != null) 3.dp else 6.dp),
      contentAlignment = Alignment.Center
    ) {
      if (iconBitmap != null) {
        Image(
          bitmap = iconBitmap,
          contentDescription = null,
          contentScale = ContentScale.Fit,
          alpha = if (isEnabled) 1f else 0.45f,
          modifier = Modifier
            .fillMaxSize()
            .clip(RoundedCornerShape(7.dp))
        )
      } else {
        Icon(
          imageVector = if (isSystemApp) Icons.Default.SettingsApplications else Icons.Default.Android,
          contentDescription = null,
          tint = accentColor.copy(alpha = if (isEnabled) 0.9f else 0.45f),
          modifier = Modifier.fillMaxSize()
        )
      }
    }

    if (isSelected) {
      Box(
        modifier = Modifier
          .align(Alignment.BottomEnd)
          .size(15.dp)
          .clip(CircleShape)
          .background(CyberBackground),
        contentAlignment = Alignment.Center
      ) {
        Icon(
          imageVector = Icons.Default.CheckCircle,
          contentDescription = null,
          tint = NeonGreen,
          modifier = Modifier.size(14.dp)
        )
      }
    }
  }
}

/**
 * Displays the extracted native icon of a selected `.apk` file URI when readable,
 * or a styled APK/add badge when no file is selected or icon extraction is unavailable.
 */
@Composable
fun ApkFileIcon(
  apkUri: Uri?,
  size: Dp = 38.dp,
  modifier: Modifier = Modifier
) {
  val iconBitmap = rememberApkUriIconBitmap(apkUri)
  val shape = RoundedCornerShape(10.dp)
  val isPicked = apkUri != null

  Box(
    modifier = modifier.size(size),
    contentAlignment = Alignment.Center
  ) {
    Box(
      modifier = Modifier
        .fillMaxSize()
        .clip(shape)
        .background(
          when {
            iconBitmap != null -> CyberSurfaceElevated.copy(alpha = 0.45f)
            isPicked -> NeonGreen.copy(alpha = 0.16f)
            else -> NeonCyan.copy(alpha = 0.14f)
          }
        )
        .border(
          width = if (isPicked) 1.dp else 0.7.dp,
          color = if (isPicked) NeonGreen.copy(alpha = 0.8f) else NeonCyan.copy(alpha = 0.5f),
          shape = shape
        )
        .padding(if (iconBitmap != null) 3.dp else 7.dp),
      contentAlignment = Alignment.Center
    ) {
      when {
        iconBitmap != null -> {
          Image(
            bitmap = iconBitmap,
            contentDescription = null,
            contentScale = ContentScale.Fit,
            modifier = Modifier
              .fillMaxSize()
              .clip(RoundedCornerShape(7.dp))
          )
        }
        isPicked -> {
          Icon(
            imageVector = Icons.Default.Android,
            contentDescription = null,
            tint = NeonGreen,
            modifier = Modifier.fillMaxSize()
          )
        }
        else -> {
          Icon(
            imageVector = Icons.Default.AddCircleOutline,
            contentDescription = null,
            tint = NeonCyan,
            modifier = Modifier.fillMaxSize()
          )
        }
      }
    }

    if (isPicked && iconBitmap != null) {
      Box(
        modifier = Modifier
          .align(Alignment.BottomEnd)
          .size(15.dp)
          .clip(CircleShape)
          .background(CyberBackground),
        contentAlignment = Alignment.Center
      ) {
        Icon(
          imageVector = Icons.Default.CheckCircle,
          contentDescription = null,
          tint = NeonGreen,
          modifier = Modifier.size(14.dp)
        )
      }
    }
  }
}

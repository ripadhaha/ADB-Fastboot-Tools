package com.example

import android.Manifest
import android.content.pm.PackageManager
import android.graphics.Color
import android.os.Build
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.SystemBarStyle
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.contract.ActivityResultContracts
import androidx.activity.viewModels
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.core.content.ContextCompat
import androidx.core.view.WindowCompat
import androidx.core.view.WindowInsetsCompat
import com.example.service.OperationTaskTracker
import com.example.ui.screens.MainAppScreen
import com.example.ui.theme.AmbientEffectState
import com.example.ui.theme.AppLanguageState
import com.example.ui.theme.AppThemeState
import com.example.ui.theme.MyApplicationTheme
import com.example.ui.theme.OnboardingState
import com.example.viewmodel.MainViewModel

class MainActivity : ComponentActivity() {
  private val viewModel: MainViewModel by viewModels()

  private val notificationPermissionLauncher = registerForActivityResult(
    ActivityResultContracts.RequestPermission()
  ) { _ ->
    // Notification updates automatically start working once granted; app stays functional if denied
  }

  override fun onCreate(savedInstanceState: Bundle?) {
    super.onCreate(savedInstanceState)
    OperationTaskTracker.ensureChannels(applicationContext)
    requestNotificationPermissionIfNeeded()
    AppThemeState.init(applicationContext)
    AppLanguageState.init(applicationContext)
    AmbientEffectState.init(applicationContext)
    OnboardingState.init(applicationContext)
    applySystemBars()
    setContent {
      MyApplicationTheme(appTheme = AppThemeState.currentTheme) {
        MainAppScreen(
          viewModel = viewModel,
          modifier = Modifier.fillMaxSize()
        )
      }
    }
  }

  private fun requestNotificationPermissionIfNeeded() {
    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
      val granted = ContextCompat.checkSelfPermission(
        this,
        Manifest.permission.POST_NOTIFICATIONS
      ) == PackageManager.PERMISSION_GRANTED
      if (!granted) {
        notificationPermissionLauncher.launch(Manifest.permission.POST_NOTIFICATIONS)
      }
    }
  }

  override fun onResume() {
    super.onResume()
    applySystemBars()
    // Auto-check for USB devices, real-time Shizuku status, and All Files Access permission
    viewModel.refreshUsbDevices()
    viewModel.refreshShizukuStatus()
    viewModel.refreshAllFilesAccessPermission()
  }

  override fun onWindowFocusChanged(hasFocus: Boolean) {
    super.onWindowFocusChanged(hasFocus)
    if (hasFocus) {
      applySystemBars()
    }
  }

  private fun applySystemBars() {
    val isLight = AppThemeState.currentTheme.isLight
    enableEdgeToEdge(
      statusBarStyle = if (isLight) {
        SystemBarStyle.light(Color.TRANSPARENT, Color.TRANSPARENT)
      } else {
        SystemBarStyle.dark(Color.TRANSPARENT)
      },
      navigationBarStyle = if (isLight) {
        SystemBarStyle.light(Color.TRANSPARENT, Color.TRANSPARENT)
      } else {
        SystemBarStyle.dark(Color.TRANSPARENT)
      }
    )
    val controller = WindowCompat.getInsetsController(window, window.decorView)
    controller.isAppearanceLightStatusBars = isLight
    controller.isAppearanceLightNavigationBars = isLight
    controller.show(WindowInsetsCompat.Type.systemBars())
  }

  override fun onNewIntent(intent: android.content.Intent) {
    super.onNewIntent(intent)
    setIntent(intent)
    if (intent.action == android.hardware.usb.UsbManager.ACTION_USB_DEVICE_ATTACHED) {
      val usbDev = if (android.os.Build.VERSION.SDK_INT >= android.os.Build.VERSION_CODES.TIRAMISU) {
        intent.getParcelableExtra(android.hardware.usb.UsbManager.EXTRA_DEVICE, android.hardware.usb.UsbDevice::class.java)
      } else {
        @Suppress("DEPRECATION")
        intent.getParcelableExtra(android.hardware.usb.UsbManager.EXTRA_DEVICE)
      }
      if (usbDev != null) {
        viewModel.connectUsbDevice(usbDev.deviceName)
      } else {
        viewModel.refreshUsbDevices()
      }
    }
  }
}

@Composable
fun Greeting(name: String, modifier: Modifier = Modifier) {
  Text(text = "Hello $name!", modifier = modifier)
}


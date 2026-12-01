package com.example.ui.screens

import android.app.Activity
import android.content.res.Configuration
import androidx.compose.animation.Crossfade
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.ui.components.AmbientBackgroundEffect
import com.example.ui.components.ConnectionDialog
import com.example.ui.components.ConnectionDiagnosticsDialog
import com.example.ui.components.FlashProgressDialog
import com.example.ui.components.FuturisticNavigationRail
import com.example.ui.components.HelpDialog
import com.example.ui.components.TopStatusBar
import com.example.ui.theme.*
import com.example.viewmodel.AppNavTab
import com.example.viewmodel.MainViewModel

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun MainAppScreen(
  viewModel: MainViewModel,
  modifier: Modifier = Modifier
) {
  val context = LocalContext.current
  val configuration = LocalConfiguration.current
  val isLandscape = configuration.orientation == Configuration.ORIENTATION_LANDSCAPE
  val isImeVisible = WindowInsets.isImeVisible

  val hasAcceptedTerms = OnboardingState.hasAcceptedTerms
  val hasCompletedTour = OnboardingState.hasCompletedTour
  val isMainAppUnlocked = hasAcceptedTerms && hasCompletedTour

  val currentTab by viewModel.currentTab.collectAsState()
  val device by viewModel.device.collectAsState()
  val shizukuStatus by viewModel.shizukuStatus.collectAsState()
  val flashState by viewModel.flashState.collectAsState()
  val showConnectDialog by viewModel.showConnectDialog.collectAsState()
  val showHelpDialog by viewModel.showHelpDialog.collectAsState()
  val showDiagnosticsDialog by viewModel.showDiagnosticsDialog.collectAsState()
  val wirelessHost by viewModel.wirelessHostInput.collectAsState()
  val wirelessPairingHost by viewModel.wirelessPairingHostInput.collectAsState()
  val wirelessPairingCode by viewModel.wirelessPairingCodeInput.collectAsState()
  val wirelessStatus by viewModel.wirelessStatus.collectAsState()
  val discoveredWirelessServices by viewModel.discoveredWirelessServices.collectAsState()
  val isScanningWirelessMdns by viewModel.isScanningWirelessMdns.collectAsState()
  val localLanIp by viewModel.localLanIp.collectAsState()
  val attachedUsbDevices by viewModel.attachedUsbDevices.collectAsState()
  val stabilityMetrics by viewModel.systemStabilityMetrics.collectAsState()
  val ambientEffectConfig by viewModel.ambientEffectConfig.collectAsState()

  if (isMainAppUnlocked) {
    // Connection Dialog Modal
    if (showConnectDialog) {
      ConnectionDialog(
        currentMode = device.mode,
        wirelessHost = wirelessHost,
        wirelessPairingHost = wirelessPairingHost,
        wirelessPairingCode = wirelessPairingCode,
        wirelessStatus = wirelessStatus,
        discoveredWirelessServices = discoveredWirelessServices,
        isScanningWirelessMdns = isScanningWirelessMdns,
        localLanIp = localLanIp,
        attachedUsbDevices = attachedUsbDevices,
        shizukuStatus = shizukuStatus,
        onRefreshUsbDevices = { viewModel.refreshUsbDevices() },
        onConnectUsbDevice = { viewModel.connectUsbDevice(it) },
        onWirelessHostChange = { viewModel.setWirelessHost(it) },
        onWirelessPairingHostChange = { viewModel.setWirelessPairingHost(it) },
        onWirelessPairingCodeChange = { viewModel.setWirelessPairingCode(it) },
        onPairWireless = { viewModel.pairWireless() },
        onConnectWireless = { viewModel.connectWireless() },
        onRefreshWirelessMdns = { viewModel.startWirelessMdnsScan() },
        onEnableTcpIp5555 = { viewModel.enableTargetTcpIp5555() },
        onSwitchMode = { viewModel.switchMode(it) },
        onSelectSimProfile = { name, codename, unlocked, slot ->
          viewModel.switchSimulationDevice(name, codename, unlocked, slot)
        },
        onRequestShizukuPermission = { viewModel.requestShizukuPermission() },
        onOpenShizuku = { viewModel.openShizukuApp() },
        onRefreshShizuku = { viewModel.refreshShizukuStatus() },
        onOpenDiagnostics = {
          viewModel.setShowConnectDialog(false)
          viewModel.setShowDiagnosticsDialog(true)
        },
        onDismiss = { viewModel.setShowConnectDialog(false) }
      )
    }

    // Help Dialog Modal
    if (showHelpDialog) {
      HelpDialog(
        onOpenDiagnostics = { viewModel.setShowDiagnosticsDialog(true) },
        onDismiss = { viewModel.setShowHelpDialog(false) }
      )
    }

    // Connection Diagnostics Dialog Modal (Shizuku + Loop Troubleshooting)
    if (showDiagnosticsDialog) {
      ConnectionDiagnosticsDialog(
        viewModel = viewModel,
        onDismiss = { viewModel.setShowDiagnosticsDialog(false) }
      )
    }

    // Flash progress HUD
    FlashProgressDialog(
      state = flashState,
      onDismiss = { viewModel.resetFlashState() },
      onCancel = { viewModel.cancelFlashing() }
    )
  }

  BoxWithConstraints(
    modifier = modifier
      .fillMaxSize()
      .background(CyberBackground)
  ) {
    // Background ambient effect layer (Snowfall / Matrix) strictly behind all menus and screens
    AmbientBackgroundEffect(
      config = ambientEffectConfig,
      modifier = Modifier.fillMaxSize()
    )

    val useSideRail = maxWidth >= 600.dp
    val isExpandedRail = maxWidth >= 900.dp

    if (!hasAcceptedTerms) {
      WelcomeTermsGateScreen(
        onAccept = { OnboardingState.acceptTerms(context) },
        onDeclineExit = { (context as? Activity)?.finishAffinity() },
        onSelectLanguage = { viewModel.selectLanguage(it) },
        modifier = Modifier.fillMaxSize()
      )
    } else if (!hasCompletedTour) {
      FirstLaunchTourScreen(
        onCompleteOrSkip = { OnboardingState.markTourCompleted(context) },
        modifier = Modifier.fillMaxSize()
      )
    } else if (useSideRail) {
      // Wide / Tablet Landscape Mode: Adaptive NavigationRail + Right Content Canvas
      Row(
        modifier = Modifier
          .fillMaxSize()
          .background(Color.Transparent)
          .windowInsetsPadding(WindowInsets.safeDrawing)
      ) {
        FuturisticNavigationRail(
          currentTab = currentTab,
          onTabSelect = { viewModel.setTab(it) },
          device = device,
          onConnectClick = { viewModel.setShowConnectDialog(true) },
          onHelpClick = { viewModel.setShowHelpDialog(true) },
          isExpanded = isExpandedRail
        )

        Column(
          modifier = Modifier
            .weight(1f)
            .fillMaxHeight()
        ) {
          TopStatusBar(
            device = device,
            onConnectClick = { viewModel.setShowConnectDialog(true) },
            onHelpClick = null, // Already provided in NavigationRail
            isCompact = !isExpandedRail,
            ramLoadPercent = stabilityMetrics.memoryPercent,
            ramLoadText = "${stabilityMetrics.memoryUsedMb}MB"
          )

          Box(modifier = Modifier.weight(1f)) {
            Crossfade(
              targetState = currentTab,
              animationSpec = tween(200),
              label = "tab_transition_land"
            ) { tab ->
              when (tab) {
                AppNavTab.DEBLOATER -> AdbScreen(viewModel = viewModel)
                AppNavTab.FLASH -> FlashScreen(viewModel = viewModel)
                AppNavTab.TERMINAL -> UnifiedTerminalScreen(viewModel = viewModel)
                AppNavTab.SETTINGS -> SettingsScreen(viewModel = viewModel)
              }
            }
          }
        }
      }
    } else {
      // Portrait / Compact Mode: TopStatusBar + Content + BottomBar (auto-hidden when typing)
      Scaffold(
        modifier = Modifier
          .fillMaxSize(),
        containerColor = Color.Transparent,
        contentWindowInsets = WindowInsets.safeDrawing.only(WindowInsetsSides.Horizontal + WindowInsetsSides.Top),
        bottomBar = {
          // Automatically hide BottomBar while keyboard is open to preserve vertical typing space
          if (!isImeVisible) {
            FuturisticBottomBar(
              currentTab = currentTab,
              onTabSelect = { viewModel.setTab(it) }
            )
          }
        }
      ) { innerPadding ->
        Column(
          modifier = Modifier
            .fillMaxSize()
            .padding(innerPadding)
        ) {
          TopStatusBar(
            device = device,
            onConnectClick = { viewModel.setShowConnectDialog(true) },
            onHelpClick = { viewModel.setShowHelpDialog(true) },
            ramLoadPercent = stabilityMetrics.memoryPercent,
            ramLoadText = "${stabilityMetrics.memoryUsedMb}MB"
          )

          Box(modifier = Modifier.weight(1f)) {
            Crossfade(
              targetState = currentTab,
              animationSpec = tween(200),
              label = "tab_transition"
            ) { tab ->
              when (tab) {
                AppNavTab.DEBLOATER -> AdbScreen(viewModel = viewModel)
                AppNavTab.FLASH -> FlashScreen(viewModel = viewModel)
                AppNavTab.TERMINAL -> UnifiedTerminalScreen(viewModel = viewModel)
                AppNavTab.SETTINGS -> SettingsScreen(viewModel = viewModel)
              }
            }
          }
        }
      }
    }

    // Dedicated high-contrast backdrop behind system status bar so white clock/signal/icons stay crisp
    Box(
      modifier = Modifier
        .align(Alignment.TopCenter)
        .fillMaxWidth()
        .windowInsetsTopHeight(WindowInsets.statusBars)
        .background(CyberVoid.copy(alpha = 0.72f))
    ) {
      HorizontalDivider(
        modifier = Modifier.align(Alignment.BottomCenter),
        thickness = 0.5.dp,
        color = BorderGlow.copy(alpha = 0.35f)
      )
    }
  }
}

@Composable
fun FuturisticBottomBar(
  currentTab: AppNavTab,
  onTabSelect: (AppNavTab) -> Unit,
  modifier: Modifier = Modifier
) {
  val tabs = listOf(
    Triple(AppNavTab.DEBLOATER, "ADB", Icons.Default.DeveloperMode),
    Triple(AppNavTab.FLASH, "Fastboot", Icons.Default.Bolt),
    Triple(AppNavTab.TERMINAL, "Terminal", Icons.Default.Terminal),
    Triple(AppNavTab.SETTINGS, tr("Pengaturan", "Settings"), Icons.Default.Settings)
  )

  Box(
    modifier = modifier
      .fillMaxWidth()
      .navigationBarsPadding()
      .padding(horizontal = 12.dp, vertical = 6.dp)
  ) {
    Row(
      modifier = Modifier
        .fillMaxWidth()
        .clip(RoundedCornerShape(16.dp))
        .background(CyberSurface)
        .border(
          width = 1.dp,
          brush = Brush.horizontalGradient(
            listOf(GlassHighlight, NeonCyan.copy(alpha = 0.45f), GlassHighlight)
          ),
          shape = RoundedCornerShape(16.dp)
        )
        .padding(horizontal = 6.dp, vertical = 4.dp),
      horizontalArrangement = Arrangement.spacedBy(4.dp),
      verticalAlignment = Alignment.CenterVertically
    ) {
      tabs.forEach { (tab, label, icon) ->
        val isSelected = currentTab == tab
        val tabColor = when (tab) {
          AppNavTab.DEBLOATER -> NeonCyan
          AppNavTab.FLASH -> NeonPurple
          AppNavTab.TERMINAL -> PlasmaAmber
          AppNavTab.SETTINGS -> LaserGreen
        }
        val tag = when (tab) {
          AppNavTab.DEBLOATER -> "nav_tab_adb"
          AppNavTab.FLASH -> "nav_tab_fastboot"
          AppNavTab.TERMINAL -> "nav_tab_terminal"
          AppNavTab.SETTINGS -> "nav_tab_settings"
        }

        val tabBackgroundModifier = if (isSelected) {
          Modifier.background(
            Brush.verticalGradient(
              listOf(tabColor.copy(alpha = 0.22f), tabColor.copy(alpha = 0.08f))
            )
          )
        } else {
          Modifier.background(Color.Transparent)
        }

        Box(
          modifier = Modifier
            .weight(1f)
            .heightIn(min = 48.dp)
            .clip(RoundedCornerShape(12.dp))
            .then(tabBackgroundModifier)
            .border(
              width = if (isSelected) 1.dp else 0.dp,
              color = if (isSelected) tabColor.copy(alpha = 0.8f) else Color.Transparent,
              shape = RoundedCornerShape(12.dp)
            )
            .testTag(tag)
            .clickable { onTabSelect(tab) }
            .padding(vertical = 7.dp, horizontal = 4.dp),
          contentAlignment = Alignment.Center
        ) {
          Column(horizontalAlignment = Alignment.CenterHorizontally) {
            Icon(
              imageVector = icon,
              contentDescription = label,
              tint = if (isSelected) tabColor else TextTertiary,
              modifier = Modifier.size(20.dp)
            )
            Spacer(modifier = Modifier.height(2.dp))
            Text(
              text = label,
              color = if (isSelected) tabColor else TextTertiary,
              fontSize = 10.sp,
              fontWeight = if (isSelected) FontWeight.Bold else FontWeight.Medium,
              letterSpacing = 0.2.sp,
              maxLines = 1,
              overflow = TextOverflow.Ellipsis
            )
          }
        }
      }
    }
  }
}

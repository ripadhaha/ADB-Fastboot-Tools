package com.example.ui.components

import android.content.res.Configuration
import androidx.compose.animation.core.*
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.shape.CircleShape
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
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.model.ConnectionMode
import com.example.model.TargetDevice
import com.example.ui.theme.*

@Composable
fun FuturisticCard(
  modifier: Modifier = Modifier,
  borderColor: Color = BorderGlow,
  glowColor: Color = NeonCyan.copy(alpha = 0.15f),
  cornerSize: Dp = 16.dp,
  onClick: (() -> Unit)? = null,
  content: @Composable ColumnScope.() -> Unit
) {
  val shape = RoundedCornerShape(cornerSize)
  val cardModifier = if (onClick != null) {
    modifier
      .clip(shape)
      .clickable { onClick() }
  } else {
    modifier
  }

  Column(
    modifier = cardModifier
      .border(
        width = 1.dp,
        brush = Brush.linearGradient(
          listOf(GlassHighlight, borderColor.copy(alpha = 0.6f), glowColor.copy(alpha = 0.45f))
        ),
        shape = shape
      )
      .background(
        brush = Brush.verticalGradient(
          listOf(CyberSurface, CyberSurfaceVariant)
        ),
        shape = shape
      )
      .padding(16.dp),
    content = content
  )
}

@Composable
fun TopStatusBar(
  device: TargetDevice,
  onConnectClick: () -> Unit,
  onHelpClick: (() -> Unit)? = null,
  isCompact: Boolean = false,
  ramLoadPercent: Int = 0,
  ramLoadText: String = "",
  modifier: Modifier = Modifier
) {
  val displayRamPercent = if (ramLoadPercent > 0) ramLoadPercent else {
    val rt = Runtime.getRuntime()
    val used = rt.totalMemory() - rt.freeMemory()
    val total = rt.maxMemory()
    ((used.toDouble() / total.toDouble()) * 100).toInt().coerceIn(15, 95)
  }

  // Infinite pulsing animation for connected indicator
  val infiniteTransition = rememberInfiniteTransition(label = "pulse")
  val pulseAlpha by infiniteTransition.animateFloat(
    initialValue = 0.4f,
    targetValue = 1.0f,
    animationSpec = infiniteRepeatable(
      animation = tween(900, easing = FastOutSlowInEasing),
      repeatMode = RepeatMode.Reverse
    ),
    label = "pulseAlpha"
  )

  BoxWithConstraints(modifier = modifier.fillMaxWidth()) {
    val isWide = maxWidth >= 560.dp
    val isExpandedTablet = maxWidth >= 840.dp

    if (isWide) {
      // Wide / Tablet Landscape telemetry header aligned cleanly with 16.dp grid
      Column(
        modifier = Modifier
          .fillMaxWidth()
          .background(
            Brush.verticalGradient(
              listOf(CyberVoid.copy(alpha = 0.48f), Color.Transparent)
            )
          )
          .padding(
            horizontal = 16.dp,
            vertical = if (isCompact) 6.dp else 8.dp
          )
      ) {
        Row(
          modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(12.dp))
            .background(CyberSurface)
            .border(
              width = 0.9.dp,
              brush = Brush.horizontalGradient(listOf(GlassHighlight, BorderGlow.copy(alpha = 0.75f), GlassHighlight)),
              shape = RoundedCornerShape(12.dp)
            )
            .clickable { onConnectClick() }
            .padding(horizontal = 14.dp, vertical = 8.dp),
          horizontalArrangement = Arrangement.SpaceBetween,
          verticalAlignment = Alignment.CenterVertically
        ) {
          Row(
            verticalAlignment = Alignment.CenterVertically,
            modifier = Modifier.weight(1f)
          ) {
            Box(
              modifier = Modifier
                .size(9.dp)
                .clip(CircleShape)
                .background(Color(device.mode.badgeColor).copy(alpha = pulseAlpha))
            )
            Spacer(modifier = Modifier.width(8.dp))
            Text(
              text = device.name,
              color = TextPrimary,
              fontSize = if (isExpandedTablet) 13.5.sp else 12.5.sp,
              fontWeight = FontWeight.Bold,
              maxLines = 1,
              overflow = TextOverflow.Ellipsis,
              modifier = Modifier.weight(1f, fill = false)
            )
            Spacer(modifier = Modifier.width(6.dp))
            Text(
              text = "[${device.codename}]",
              color = NeonCyan,
              fontSize = if (isExpandedTablet) 11.5.sp else 11.sp,
              fontFamily = FontFamily.Monospace,
              maxLines = 1
            )
          }

          Spacer(modifier = Modifier.width(12.dp))

          Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp)
          ) {
            // Slot badge
            Text(
              text = "SLOT ${device.currentSlot.uppercase()}",
              color = NeonPurple,
              fontSize = 10.5.sp,
              fontWeight = FontWeight.Bold,
              fontFamily = FontFamily.Monospace,
              modifier = Modifier
                .clip(RoundedCornerShape(6.dp))
                .background(NeonPurple.copy(alpha = 0.15f))
                .border(0.5.dp, NeonPurple.copy(alpha = 0.35f), RoundedCornerShape(6.dp))
                .padding(horizontal = 8.dp, vertical = 3.dp)
            )

            // RAM Load badge
            val ramColor = when {
              displayRamPercent >= 85 -> CrimsonAlert
              displayRamPercent >= 70 -> NeonOrange
              else -> NeonCyan
            }
            Row(
              verticalAlignment = Alignment.CenterVertically,
              modifier = Modifier
                .clip(RoundedCornerShape(6.dp))
                .background(ramColor.copy(alpha = 0.14f))
                .border(0.5.dp, ramColor.copy(alpha = 0.35f), RoundedCornerShape(6.dp))
                .padding(horizontal = 8.dp, vertical = 3.dp)
            ) {
              Icon(
                imageVector = Icons.Default.Memory,
                contentDescription = "RAM Load",
                tint = ramColor,
                modifier = Modifier.size(13.dp)
              )
              Spacer(modifier = Modifier.width(4.dp))
              Text(
                text = if (isExpandedTablet && ramLoadText.isNotBlank()) "RAM $displayRamPercent% ($ramLoadText)" else "RAM $displayRamPercent%",
                color = ramColor,
                fontSize = 10.5.sp,
                fontWeight = FontWeight.Bold,
                fontFamily = FontFamily.Monospace,
                maxLines = 1
              )
            }

            // Connection mode badge button
            Surface(
              onClick = onConnectClick,
              shape = RoundedCornerShape(6.dp),
              color = Color(device.mode.badgeColor).copy(alpha = 0.14f),
              border = androidx.compose.foundation.BorderStroke(0.75.dp, Color(device.mode.badgeColor).copy(alpha = 0.7f))
            ) {
              Text(
                text = device.mode.label,
                color = Color(device.mode.badgeColor),
                fontSize = 10.sp,
                fontWeight = FontWeight.Bold,
                fontFamily = FontFamily.Monospace,
                maxLines = 1,
                modifier = Modifier.padding(horizontal = 8.dp, vertical = 3.dp)
              )
            }

            if (onHelpClick != null) {
              IconButton(
                onClick = onHelpClick,
                modifier = Modifier.size(28.dp)
              ) {
                Icon(
                  imageVector = Icons.Default.HelpOutline,
                  contentDescription = tr("Panduan", "Help"),
                  tint = TextSecondary,
                  modifier = Modifier.size(17.dp)
                )
              }
            }
          }
        }
      }
    } else {
      // Portrait / Compact Mode: Ultra-compact, space-efficient, sleek cyber pill
      Column(
        modifier = Modifier
          .fillMaxWidth()
          .background(
            Brush.verticalGradient(
              listOf(CyberVoid.copy(alpha = 0.48f), Color.Transparent)
            )
          )
          .padding(horizontal = 10.dp, vertical = 2.dp)
      ) {
        Row(
          modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(10.dp))
            .background(CyberSurface)
            .border(
              width = 0.8.dp,
              brush = Brush.horizontalGradient(listOf(GlassHighlight, BorderGlow.copy(alpha = 0.7f), GlassHighlight)),
              shape = RoundedCornerShape(10.dp)
            )
            .clickable { onConnectClick() }
            .padding(horizontal = 8.dp, vertical = 4.dp),
          horizontalArrangement = Arrangement.SpaceBetween,
          verticalAlignment = Alignment.CenterVertically
        ) {
          // Left: Pulsing status dot + Device Name + Codename
          Row(
            verticalAlignment = Alignment.CenterVertically,
            modifier = Modifier.weight(1f, fill = false)
          ) {
            Box(
              modifier = Modifier
                .size(6.dp)
                .clip(CircleShape)
                .background(Color(device.mode.badgeColor).copy(alpha = pulseAlpha))
            )
            Spacer(modifier = Modifier.width(5.dp))
            Text(
              text = device.name,
              color = TextPrimary,
              fontSize = 11.sp,
              fontWeight = FontWeight.SemiBold,
              maxLines = 1,
              overflow = TextOverflow.Ellipsis
            )
            Spacer(modifier = Modifier.width(4.dp))
            Text(
              text = "[${device.codename}]",
              color = NeonCyan,
              fontSize = 10.sp,
              fontFamily = FontFamily.Monospace,
              maxLines = 1
            )
          }

          Spacer(modifier = Modifier.width(6.dp))

          // Right: Space-efficient telemetry row
          Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(4.dp)
          ) {
            // Slot badge (compact)
            Text(
              text = "SLOT ${device.currentSlot.uppercase()}",
              color = NeonPurple,
              fontSize = 8.5.sp,
              fontWeight = FontWeight.Bold,
              fontFamily = FontFamily.Monospace,
              modifier = Modifier
                .clip(RoundedCornerShape(3.dp))
                .background(NeonPurple.copy(alpha = 0.15f))
                .padding(horizontal = 4.dp, vertical = 1.dp)
            )

            // RAM Load badge (compact)
            val ramColor = when {
              displayRamPercent >= 85 -> CrimsonAlert
              displayRamPercent >= 70 -> NeonOrange
              else -> NeonCyan
            }
            Row(
              verticalAlignment = Alignment.CenterVertically,
              modifier = Modifier
                .clip(RoundedCornerShape(3.dp))
                .background(ramColor.copy(alpha = 0.15f))
                .padding(horizontal = 4.dp, vertical = 1.dp)
            ) {
              Icon(
                imageVector = Icons.Default.Memory,
                contentDescription = "RAM Load",
                tint = ramColor,
                modifier = Modifier.size(11.dp)
              )
              Spacer(modifier = Modifier.width(2.dp))
              Text(
                text = "RAM $displayRamPercent%",
                color = ramColor,
                fontSize = 8.5.sp,
                fontWeight = FontWeight.Bold,
                fontFamily = FontFamily.Monospace
              )
            }

            // Mode badge (compact)
            val compactModeLabel = when (device.mode) {
              ConnectionMode.FASTBOOT_USB -> "FASTBOOT"
              ConnectionMode.ADB_USB -> "ADB OTG"
              ConnectionMode.ADB_WIFI -> "ADB WIFI"
              ConnectionMode.SHIZUKU -> "SHIZUKU"
              ConnectionMode.ROOT_SU -> "ROOT"
              ConnectionMode.LOCAL_DEVICE -> "LOKAL"
              ConnectionMode.SIMULATION -> "SIM"
              ConnectionMode.DISCONNECTED -> "OFFLINE"
            }
            Surface(
              onClick = onConnectClick,
              shape = RoundedCornerShape(3.dp),
              color = CyberSurfaceElevated,
              border = androidx.compose.foundation.BorderStroke(0.5.dp, Color(device.mode.badgeColor).copy(alpha = 0.7f))
            ) {
              Text(
                text = compactModeLabel,
                color = Color(device.mode.badgeColor),
                fontSize = 8.5.sp,
                fontWeight = FontWeight.Bold,
                fontFamily = FontFamily.Monospace,
                modifier = Modifier.padding(horizontal = 4.dp, vertical = 1.dp)
              )
            }

            if (onHelpClick != null) {
              IconButton(
                onClick = onHelpClick,
                modifier = Modifier.size(20.dp)
              ) {
                Icon(
                  imageVector = Icons.Default.HelpOutline,
                  contentDescription = "Help",
                  tint = TextTertiary,
                  modifier = Modifier.size(13.dp)
                )
              }
            }
          }
        }
      }
    }
  }
}

@Composable
fun FuturisticSectionHeader(
  title: String,
  subtitle: String? = null,
  icon: ImageVector? = null,
  accentColor: Color = NeonCyan,
  modifier: Modifier = Modifier
) {
  Column(modifier = modifier.padding(vertical = 6.dp)) {
    Row(verticalAlignment = Alignment.CenterVertically) {
      if (icon != null) {
        Icon(
          imageVector = icon,
          contentDescription = null,
          tint = accentColor,
          modifier = Modifier.size(18.dp)
        )
        Spacer(modifier = Modifier.width(8.dp))
      }
      Text(
        text = title.uppercase(),
        color = accentColor,
        fontSize = 13.sp,
        fontWeight = FontWeight.ExtraBold,
        letterSpacing = 1.2.sp,
        fontFamily = FontFamily.Monospace
      )
    }
    if (subtitle != null) {
      Text(
        text = subtitle,
        color = TextSecondary,
        fontSize = 12.sp,
        modifier = Modifier.padding(top = 2.dp)
      )
    }
  }
}

@Composable
fun TopTabChoiceBar(
  tabs: List<Pair<String, ImageVector>>,
  selectedIndex: Int,
  activeColor: Color,
  onSelect: (Int) -> Unit,
  modifier: Modifier = Modifier
) {
  BoxWithConstraints(modifier = modifier.fillMaxWidth()) {
    val isWide = maxWidth >= 520.dp
    val perTabWidth = if (tabs.isNotEmpty()) maxWidth / tabs.size else maxWidth
    // Use horizontal scrolling when there are many tabs on tighter widths so text never clips
    val useHorizontalScroll = isWide && tabs.size >= 5 && perTabWidth < 118.dp

    Row(
      modifier = Modifier
        .fillMaxWidth()
        .clip(RoundedCornerShape(12.dp))
        .background(CyberSurface)
        .border(
          width = 1.dp,
          brush = Brush.horizontalGradient(
            listOf(GlassHighlight, activeColor.copy(alpha = 0.5f), GlassHighlight)
          ),
          shape = RoundedCornerShape(12.dp)
        )
        .padding(4.dp)
        .then(
          if (useHorizontalScroll) {
            Modifier.horizontalScroll(androidx.compose.foundation.rememberScrollState())
          } else {
            Modifier
          }
        ),
      horizontalArrangement = Arrangement.spacedBy(4.dp)
    ) {
      tabs.forEachIndexed { index, (label, icon) ->
        val isSelected = selectedIndex == index
        val itemModifier = if (useHorizontalScroll) {
          Modifier.widthIn(min = 112.dp)
        } else {
          Modifier.weight(1f)
        }

        Box(
          modifier = itemModifier
            .heightIn(min = if (isWide) 40.dp else 44.dp)
            .clip(RoundedCornerShape(9.dp))
            .background(
              if (isSelected) activeColor.copy(alpha = 0.22f) else Color.Transparent
            )
            .border(
              width = if (isSelected) 1.dp else 0.dp,
              color = if (isSelected) activeColor else Color.Transparent,
              shape = RoundedCornerShape(9.dp)
            )
            .clickable { onSelect(index) }
            .padding(
              vertical = if (isWide) 8.dp else 6.dp,
              horizontal = if (isWide) 10.dp else 4.dp
            ),
          contentAlignment = Alignment.Center
        ) {
          if (isWide) {
            // Wide / Tablet Landscape: icon and crisp single-line label side by side
            Row(
              verticalAlignment = Alignment.CenterVertically,
              horizontalArrangement = Arrangement.Center
            ) {
              Icon(
                imageVector = icon,
                contentDescription = label,
                tint = if (isSelected) activeColor else TextSecondary,
                modifier = Modifier.size(16.dp)
              )
              Spacer(modifier = Modifier.width(6.dp))
              Text(
                text = label,
                color = if (isSelected) TextPrimary else TextSecondary,
                fontSize = 12.sp,
                fontWeight = if (isSelected) FontWeight.Bold else FontWeight.Medium,
                maxLines = 1,
                softWrap = false,
                overflow = TextOverflow.Ellipsis
              )
            }
          } else {
            // Portrait / Compact: stacked icon + label
            Column(
              horizontalAlignment = Alignment.CenterHorizontally,
              verticalArrangement = Arrangement.Center
            ) {
              Icon(
                imageVector = icon,
                contentDescription = label,
                tint = if (isSelected) activeColor else TextSecondary,
                modifier = Modifier.size(16.dp)
              )
              Spacer(modifier = Modifier.height(2.dp))
              Text(
                text = label,
                color = if (isSelected) TextPrimary else TextSecondary,
                fontSize = 9.5.sp,
                fontWeight = if (isSelected) FontWeight.Bold else FontWeight.Medium,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
              )
            }
          }
        }
      }
    }
  }
}

@Composable
fun FuturisticNavigationRail(
  currentTab: com.example.viewmodel.AppNavTab,
  onTabSelect: (com.example.viewmodel.AppNavTab) -> Unit,
  device: TargetDevice,
  onConnectClick: () -> Unit,
  onHelpClick: () -> Unit,
  isExpanded: Boolean = false,
  modifier: Modifier = Modifier
) {
  val tabs = listOf(
    Triple(com.example.viewmodel.AppNavTab.DEBLOATER, "ADB Tools", Icons.Default.DeveloperMode),
    Triple(com.example.viewmodel.AppNavTab.FLASH, "Fastboot", Icons.Default.Bolt),
    Triple(com.example.viewmodel.AppNavTab.TERMINAL, "Terminal", Icons.Default.Terminal),
    Triple(com.example.viewmodel.AppNavTab.SETTINGS, tr("Pengaturan", "Settings"), Icons.Default.Settings)
  )

  val railWidth = if (isExpanded) 196.dp else 84.dp

  Column(
    modifier = modifier
      .width(railWidth)
      .fillMaxHeight()
      .background(CyberSurface)
      .border(
        width = 1.dp,
        brush = Brush.verticalGradient(
          listOf(GlassHighlight, NeonCyan.copy(alpha = 0.35f), BorderGlow)
        ),
        shape = androidx.compose.ui.graphics.RectangleShape
      )
      .padding(vertical = 14.dp, horizontal = if (isExpanded) 12.dp else 8.dp),
    horizontalAlignment = if (isExpanded) Alignment.Start else Alignment.CenterHorizontally,
    verticalArrangement = Arrangement.SpaceBetween
  ) {
    // Top: App Brand Header
    if (isExpanded) {
      Row(
        modifier = Modifier
          .fillMaxWidth()
          .padding(horizontal = 4.dp, vertical = 4.dp),
        verticalAlignment = Alignment.CenterVertically
      ) {
        Box(
          modifier = Modifier
            .size(40.dp)
            .clip(RoundedCornerShape(12.dp))
            .background(
              Brush.linearGradient(
                listOf(NeonCyan.copy(alpha = 0.25f), NeonPurple.copy(alpha = 0.25f))
              )
            )
            .border(1.dp, NeonCyan.copy(alpha = 0.7f), RoundedCornerShape(12.dp)),
          contentAlignment = Alignment.Center
        ) {
          Icon(
            imageVector = Icons.Default.FlashOn,
            contentDescription = "Zack",
            tint = NeonCyan,
            modifier = Modifier.size(22.dp)
          )
        }
        Spacer(modifier = Modifier.width(10.dp))
        Column {
          Text(
            text = "ZACK",
            color = NeonCyan,
            fontSize = 13.sp,
            fontWeight = FontWeight.Black,
            fontFamily = FontFamily.Monospace,
            letterSpacing = 1.4.sp
          )
          Text(
            text = "PRO SUITE",
            color = TextTertiary,
            fontSize = 9.sp,
            fontWeight = FontWeight.Bold,
            fontFamily = FontFamily.Monospace,
            letterSpacing = 0.8.sp
          )
        }
      }
    } else {
      Column(horizontalAlignment = Alignment.CenterHorizontally) {
        Box(
          modifier = Modifier
            .size(42.dp)
            .clip(RoundedCornerShape(12.dp))
            .background(CyberSurfaceElevated)
            .border(1.dp, NeonCyan.copy(alpha = 0.65f), RoundedCornerShape(12.dp)),
          contentAlignment = Alignment.Center
        ) {
          Icon(
            imageVector = Icons.Default.FlashOn,
            contentDescription = "Zack",
            tint = NeonCyan,
            modifier = Modifier.size(22.dp)
          )
        }
        Spacer(modifier = Modifier.height(4.dp))
        Text(
          text = "ZACK",
          color = NeonCyan,
          fontSize = 8.5.sp,
          fontWeight = FontWeight.Black,
          fontFamily = FontFamily.Monospace,
          letterSpacing = 1.sp
        )
      }
    }

    // Middle: Scrollable Navigation Items (safe on short landscape screens too)
    Column(
      modifier = Modifier
        .weight(1f)
        .fillMaxWidth()
        .padding(vertical = 12.dp)
        .verticalScroll(androidx.compose.foundation.rememberScrollState()),
      verticalArrangement = Arrangement.spacedBy(8.dp, Alignment.CenterVertically),
      horizontalAlignment = if (isExpanded) Alignment.Start else Alignment.CenterHorizontally
    ) {
      if (isExpanded) {
        Text(
          text = "WORKSPACE",
          color = TextTertiary,
          fontSize = 9.5.sp,
          fontWeight = FontWeight.Bold,
          fontFamily = FontFamily.Monospace,
          letterSpacing = 1.sp,
          modifier = Modifier.padding(start = 6.dp, bottom = 2.dp)
        )
      }

      tabs.forEach { (tab, label, icon) ->
        val isSelected = currentTab == tab
        val tabColor = when (tab) {
          com.example.viewmodel.AppNavTab.DEBLOATER -> NeonCyan
          com.example.viewmodel.AppNavTab.FLASH -> NeonPurple
          com.example.viewmodel.AppNavTab.TERMINAL -> PlasmaAmber
          com.example.viewmodel.AppNavTab.SETTINGS -> LaserGreen
        }
        val shortLabel = when (tab) {
          com.example.viewmodel.AppNavTab.DEBLOATER -> "ADB"
          com.example.viewmodel.AppNavTab.FLASH -> "Fastboot"
          com.example.viewmodel.AppNavTab.TERMINAL -> "Terminal"
          com.example.viewmodel.AppNavTab.SETTINGS -> tr("Setelan", "Settings")
        }
        val tag = when (tab) {
          com.example.viewmodel.AppNavTab.DEBLOATER -> "rail_tab_adb"
          com.example.viewmodel.AppNavTab.FLASH -> "rail_tab_fastboot"
          com.example.viewmodel.AppNavTab.TERMINAL -> "rail_tab_terminal"
          com.example.viewmodel.AppNavTab.SETTINGS -> "rail_tab_settings"
        }

        if (isExpanded) {
          Row(
            modifier = Modifier
              .fillMaxWidth()
              .heightIn(min = 48.dp)
              .clip(RoundedCornerShape(12.dp))
              .background(
                if (isSelected) tabColor.copy(alpha = 0.18f) else CyberSurfaceElevated.copy(alpha = 0.35f)
              )
              .border(
                width = if (isSelected) 1.2.dp else 0.5.dp,
                color = if (isSelected) tabColor.copy(alpha = 0.9f) else BorderGlow.copy(alpha = 0.5f),
                shape = RoundedCornerShape(12.dp)
              )
              .testTag(tag)
              .clickable { onTabSelect(tab) }
              .padding(horizontal = 12.dp, vertical = 10.dp),
            verticalAlignment = Alignment.CenterVertically
          ) {
            // Active vertical pill accent
            Box(
              modifier = Modifier
                .width(3.dp)
                .height(20.dp)
                .clip(RoundedCornerShape(2.dp))
                .background(if (isSelected) tabColor else Color.Transparent)
            )
            Spacer(modifier = Modifier.width(10.dp))
            Icon(
              imageVector = icon,
              contentDescription = label,
              tint = if (isSelected) tabColor else TextSecondary,
              modifier = Modifier.size(20.dp)
            )
            Spacer(modifier = Modifier.width(10.dp))
            Text(
              text = label,
              color = if (isSelected) TextPrimary else TextSecondary,
              fontSize = 13.sp,
              fontWeight = if (isSelected) FontWeight.Bold else FontWeight.Medium,
              maxLines = 1,
              overflow = TextOverflow.Ellipsis
            )
          }
        } else {
          Box(
            modifier = Modifier
              .size(width = 66.dp, height = 56.dp)
              .clip(RoundedCornerShape(12.dp))
              .background(
                if (isSelected) tabColor.copy(alpha = 0.22f) else CyberSurfaceElevated.copy(alpha = 0.45f)
              )
              .border(
                width = if (isSelected) 1.5.dp else 0.5.dp,
                color = if (isSelected) tabColor else BorderGlow,
                shape = RoundedCornerShape(12.dp)
              )
              .testTag(tag)
              .clickable { onTabSelect(tab) }
              .padding(4.dp),
            contentAlignment = Alignment.Center
          ) {
            Column(horizontalAlignment = Alignment.CenterHorizontally) {
              Icon(
                imageVector = icon,
                contentDescription = shortLabel,
                tint = if (isSelected) tabColor else TextTertiary,
                modifier = Modifier.size(20.dp)
              )
              Spacer(modifier = Modifier.height(3.dp))
              Text(
                text = shortLabel,
                color = if (isSelected) tabColor else TextTertiary,
                fontSize = 10.sp,
                fontWeight = if (isSelected) FontWeight.Bold else FontWeight.Medium,
                maxLines = 1
              )
            }
          }
        }
      }
    }

    // Bottom: Connection Status & Help
    Column(
      verticalArrangement = Arrangement.spacedBy(8.dp),
      horizontalAlignment = if (isExpanded) Alignment.Start else Alignment.CenterHorizontally,
      modifier = Modifier.fillMaxWidth()
    ) {
      HorizontalDivider(color = BorderGlow.copy(alpha = 0.5f))

      if (isExpanded) {
        // Connection Status Pill
        Row(
          modifier = Modifier
            .fillMaxWidth()
            .heightIn(min = 44.dp)
            .clip(RoundedCornerShape(10.dp))
            .background(CyberSurfaceElevated)
            .border(0.75.dp, Color(device.mode.badgeColor).copy(alpha = 0.65f), RoundedCornerShape(10.dp))
            .clickable { onConnectClick() }
            .padding(horizontal = 10.dp, vertical = 8.dp),
          verticalAlignment = Alignment.CenterVertically
        ) {
          Box(
            modifier = Modifier
              .size(8.dp)
              .clip(CircleShape)
              .background(Color(device.mode.badgeColor))
          )
          Spacer(modifier = Modifier.width(8.dp))
          Column(modifier = Modifier.weight(1f)) {
            Text(
              text = "KONEKSI",
              color = TextTertiary,
              fontSize = 8.5.sp,
              fontWeight = FontWeight.Bold,
              fontFamily = FontFamily.Monospace
            )
            Text(
              text = device.mode.label,
              color = Color(device.mode.badgeColor),
              fontSize = 10.5.sp,
              fontWeight = FontWeight.Bold,
              maxLines = 1,
              overflow = TextOverflow.Ellipsis
            )
          }
        }

        // Help Button Row
        Row(
          modifier = Modifier
            .fillMaxWidth()
            .heightIn(min = 44.dp)
            .clip(RoundedCornerShape(10.dp))
            .background(CyberSurfaceElevated.copy(alpha = 0.7f))
            .border(0.5.dp, BorderGlow, RoundedCornerShape(10.dp))
            .clickable { onHelpClick() }
            .padding(horizontal = 10.dp, vertical = 8.dp),
          verticalAlignment = Alignment.CenterVertically
        ) {
          Icon(
            imageVector = Icons.Default.HelpOutline,
            contentDescription = "Panduan",
            tint = NeonCyan,
            modifier = Modifier.size(18.dp)
          )
          Spacer(modifier = Modifier.width(8.dp))
          Text(
            text = "Panduan & Info",
            color = TextSecondary,
            fontSize = 11.5.sp,
            fontWeight = FontWeight.Medium,
            maxLines = 1
          )
        }
      } else {
        // Compact Connect Status Button (48dp touch target)
        Box(
          modifier = Modifier
            .size(44.dp)
            .clip(CircleShape)
            .background(CyberSurfaceElevated)
            .border(1.dp, Color(device.mode.badgeColor).copy(alpha = 0.8f), CircleShape)
            .clickable { onConnectClick() },
          contentAlignment = Alignment.Center
        ) {
          Box(
            modifier = Modifier
              .size(10.dp)
              .clip(CircleShape)
              .background(Color(device.mode.badgeColor))
          )
        }

        // Compact Help Button
        IconButton(
          onClick = onHelpClick,
          modifier = Modifier
            .size(44.dp)
            .clip(RoundedCornerShape(10.dp))
            .background(CyberSurfaceElevated)
            .border(0.5.dp, BorderGlow, RoundedCornerShape(10.dp))
        ) {
          Icon(
            imageVector = Icons.Default.HelpOutline,
            contentDescription = "Panduan",
            tint = NeonCyan,
            modifier = Modifier.size(19.dp)
          )
        }
      }
    }
  }
}

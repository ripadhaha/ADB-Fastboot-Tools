package com.example.ui.screens

import android.content.ClipData
import android.content.ClipboardManager
import android.content.ContentValues
import android.content.Context
import android.content.Intent
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.net.Uri
import android.os.Build
import android.os.Environment
import android.provider.MediaStore
import android.widget.Toast
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.rotate
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import com.example.BuildConfig
import com.example.R
import com.example.service.OperationTaskTracker
import com.example.ui.components.FuturisticCard
import com.example.ui.theme.*
import com.example.viewmodel.MainViewModel

private enum class SettingsSection {
  LANGUAGE,
  THEME,
  AMBIENT_EFFECT,
  BACKGROUND_SLEEP,
  ABOUT,
  DEVELOPER,
  DONATION,
  LICENSE
}

@Composable
fun SettingsScreen(
  viewModel: MainViewModel,
  modifier: Modifier = Modifier
) {
  val selectedTheme by viewModel.selectedTheme.collectAsState()
  val selectedLanguage by viewModel.selectedLanguage.collectAsState()
  val ambientEffect by viewModel.ambientEffectConfig.collectAsState()
  val context = LocalContext.current

  // Auto-hide accordion state: all sections start collapsed (null) so Settings stays compact,
  // opening one section automatically hides any other open section, and single-tap choices auto-hide after use.
  var expandedSection by remember { mutableStateOf<SettingsSection?>(null) }
  var showQrisFullscreen by remember { mutableStateOf(false) }

  fun toggleSection(section: SettingsSection) {
    expandedSection = if (expandedSection == section) null else section
  }

  if (showQrisFullscreen) {
    QrisFullscreenDialog(
      context = context,
      onDismiss = { showQrisFullscreen = false }
    )
  }

  BoxWithConstraints(
    modifier = modifier
      .fillMaxSize()
      .background(Color.Transparent)
  ) {
    val isWide = maxWidth >= 720.dp

    if (isWide) {
      Row(
        modifier = Modifier
          .fillMaxSize()
          .padding(horizontal = 20.dp, vertical = 14.dp),
        horizontalArrangement = Arrangement.spacedBy(16.dp)
      ) {
        // Left Column: Header + Personalization (Language, Theme, Ambient Effect)
        Column(
          modifier = Modifier
            .weight(1f)
            .fillMaxHeight()
            .verticalScroll(rememberScrollState()),
          verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
          SettingsHeaderBanner(
            selectedTheme = selectedTheme,
            selectedLanguage = selectedLanguage
          )
          LanguageSelectorCard(
            selectedLanguage = selectedLanguage,
            expanded = expandedSection == SettingsSection.LANGUAGE,
            onToggleExpand = { toggleSection(SettingsSection.LANGUAGE) },
            onSelectLanguage = {
              viewModel.selectLanguage(it)
              expandedSection = null
            }
          )
          ThemeSelectorCard(
            selectedTheme = selectedTheme,
            expanded = expandedSection == SettingsSection.THEME,
            onToggleExpand = { toggleSection(SettingsSection.THEME) },
            onSelectTheme = {
              viewModel.selectTheme(it)
              expandedSection = null
            }
          )
          AmbientEffectCard(
            config = ambientEffect,
            expanded = expandedSection == SettingsSection.AMBIENT_EFFECT,
            onToggleExpand = { toggleSection(SettingsSection.AMBIENT_EFFECT) },
            onToggleEnabled = { viewModel.setAmbientEffectEnabled(it) },
            onSelectType = { viewModel.setAmbientEffectType(it) },
            onSpeedChange = { viewModel.setAmbientEffectSpeed(it) }
          )
          BackgroundSleepModeCard(
            context = context,
            expanded = expandedSection == SettingsSection.BACKGROUND_SLEEP,
            onToggleExpand = { toggleSection(SettingsSection.BACKGROUND_SLEEP) }
          )
          Spacer(modifier = Modifier.height(12.dp))
        }

        // Right Column: Information (About, Developer Contact, License)
        Column(
          modifier = Modifier
            .weight(1f)
            .fillMaxHeight()
            .verticalScroll(rememberScrollState()),
          verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
          AboutApplicationCard(
            expanded = expandedSection == SettingsSection.ABOUT,
            onToggleExpand = { toggleSection(SettingsSection.ABOUT) }
          )
          DeveloperContactCard(
            context = context,
            expanded = expandedSection == SettingsSection.DEVELOPER,
            onToggleExpand = { toggleSection(SettingsSection.DEVELOPER) },
            onOpenQris = { showQrisFullscreen = true }
          )
          DonationQrisCard(
            context = context,
            expanded = expandedSection == SettingsSection.DONATION,
            onToggleExpand = { toggleSection(SettingsSection.DONATION) },
            onZoomQris = { showQrisFullscreen = true }
          )
          LicenseInfoCard(
            expanded = expandedSection == SettingsSection.LICENSE,
            onToggleExpand = { toggleSection(SettingsSection.LICENSE) }
          )
          Spacer(modifier = Modifier.height(12.dp))
        }
      }
    } else {
      Column(
        modifier = Modifier
          .fillMaxSize()
          .verticalScroll(rememberScrollState())
          .padding(horizontal = 16.dp, vertical = 10.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp)
      ) {
        SettingsHeaderBanner(
          selectedTheme = selectedTheme,
          selectedLanguage = selectedLanguage
        )
        LanguageSelectorCard(
          selectedLanguage = selectedLanguage,
          expanded = expandedSection == SettingsSection.LANGUAGE,
          onToggleExpand = { toggleSection(SettingsSection.LANGUAGE) },
          onSelectLanguage = {
            viewModel.selectLanguage(it)
            expandedSection = null
          }
        )
        ThemeSelectorCard(
          selectedTheme = selectedTheme,
          expanded = expandedSection == SettingsSection.THEME,
          onToggleExpand = { toggleSection(SettingsSection.THEME) },
          onSelectTheme = {
            viewModel.selectTheme(it)
            expandedSection = null
          }
        )
        AmbientEffectCard(
          config = ambientEffect,
          expanded = expandedSection == SettingsSection.AMBIENT_EFFECT,
          onToggleExpand = { toggleSection(SettingsSection.AMBIENT_EFFECT) },
          onToggleEnabled = { viewModel.setAmbientEffectEnabled(it) },
          onSelectType = { viewModel.setAmbientEffectType(it) },
          onSpeedChange = { viewModel.setAmbientEffectSpeed(it) }
        )
        BackgroundSleepModeCard(
          context = context,
          expanded = expandedSection == SettingsSection.BACKGROUND_SLEEP,
          onToggleExpand = { toggleSection(SettingsSection.BACKGROUND_SLEEP) }
        )
        AboutApplicationCard(
          expanded = expandedSection == SettingsSection.ABOUT,
          onToggleExpand = { toggleSection(SettingsSection.ABOUT) }
        )
        DeveloperContactCard(
          context = context,
          expanded = expandedSection == SettingsSection.DEVELOPER,
          onToggleExpand = { toggleSection(SettingsSection.DEVELOPER) },
          onOpenQris = { showQrisFullscreen = true }
        )
        DonationQrisCard(
          context = context,
          expanded = expandedSection == SettingsSection.DONATION,
          onToggleExpand = { toggleSection(SettingsSection.DONATION) },
          onZoomQris = { showQrisFullscreen = true }
        )
        LicenseInfoCard(
          expanded = expandedSection == SettingsSection.LICENSE,
          onToggleExpand = { toggleSection(SettingsSection.LICENSE) }
        )
        Spacer(modifier = Modifier.height(16.dp))
      }
    }
  }
}

@Composable
private fun CollapsibleSettingsCard(
  icon: ImageVector,
  accentColor: Color,
  title: String,
  subtitle: String,
  summaryBadge: String,
  expanded: Boolean,
  testTagKey: String,
  onToggleExpand: () -> Unit,
  headerTrailingExtra: (@Composable RowScope.() -> Unit)? = null,
  content: @Composable ColumnScope.() -> Unit
) {
  val chevronRotation by animateFloatAsState(
    targetValue = if (expanded) 180f else 0f,
    animationSpec = tween(220),
    label = "settings_chevron_$testTagKey"
  )
  val borderColor by animateColorAsState(
    targetValue = if (expanded) accentColor.copy(alpha = 0.7f) else BorderGlow,
    animationSpec = tween(220),
    label = "settings_border_$testTagKey"
  )

  FuturisticCard(
    modifier = Modifier.fillMaxWidth(),
    borderColor = borderColor,
    glowColor = accentColor.copy(alpha = if (expanded) 0.14f else 0.06f),
    cornerSize = 14.dp
  ) {
    Row(
      modifier = Modifier
        .fillMaxWidth()
        .heightIn(min = 48.dp)
        .clip(RoundedCornerShape(10.dp))
        .testTag("settings_section_$testTagKey")
        .clickable { onToggleExpand() },
      verticalAlignment = Alignment.CenterVertically
    ) {
      Box(
        modifier = Modifier
          .size(38.dp)
          .clip(RoundedCornerShape(10.dp))
          .background(accentColor.copy(alpha = if (expanded) 0.20f else 0.12f))
          .border(0.8.dp, accentColor.copy(alpha = if (expanded) 0.65f else 0.35f), RoundedCornerShape(10.dp)),
        contentAlignment = Alignment.Center
      ) {
        Icon(
          imageVector = icon,
          contentDescription = title,
          tint = accentColor,
          modifier = Modifier.size(20.dp)
        )
      }

      Spacer(modifier = Modifier.width(11.dp))

      Column(modifier = Modifier.weight(1f)) {
        Text(
          text = title,
          color = TextPrimary,
          fontSize = 13.sp,
          fontWeight = FontWeight.Bold,
          letterSpacing = 0.5.sp,
          maxLines = 1,
          overflow = TextOverflow.Ellipsis
        )
        Text(
          text = subtitle,
          color = TextSecondary,
          fontSize = 11.sp,
          maxLines = 1,
          overflow = TextOverflow.Ellipsis
        )
      }

      Spacer(modifier = Modifier.width(6.dp))

      if (headerTrailingExtra != null) {
        headerTrailingExtra()
        Spacer(modifier = Modifier.width(4.dp))
      } else {
        Surface(
          shape = RoundedCornerShape(7.dp),
          color = accentColor.copy(alpha = 0.13f),
          border = BorderStroke(0.6.dp, accentColor.copy(alpha = 0.45f))
        ) {
          Text(
            text = summaryBadge,
            color = accentColor,
            fontSize = 9.5.sp,
            fontWeight = FontWeight.Bold,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.padding(horizontal = 7.dp, vertical = 3.dp)
          )
        }
        Spacer(modifier = Modifier.width(4.dp))
      }

      Icon(
        imageVector = Icons.Default.KeyboardArrowDown,
        contentDescription = if (expanded) tr("Tutup", "Collapse") else tr("Buka", "Expand"),
        tint = if (expanded) accentColor else TextSecondary,
        modifier = Modifier
          .size(20.dp)
          .rotate(chevronRotation)
      )
    }

    AnimatedVisibility(
      visible = expanded,
      enter = expandVertically(animationSpec = tween(220)) + fadeIn(animationSpec = tween(180)),
      exit = shrinkVertically(animationSpec = tween(200)) + fadeOut(animationSpec = tween(150))
    ) {
      Column(
        modifier = Modifier
          .fillMaxWidth()
          .padding(top = 12.dp)
      ) {
        HorizontalDivider(
          thickness = 0.6.dp,
          color = BorderGlow.copy(alpha = 0.7f),
          modifier = Modifier.padding(bottom = 12.dp)
        )
        content()
      }
    }
  }
}

@Composable
private fun SettingsHeaderBanner(
  selectedTheme: AppThemeId,
  selectedLanguage: AppLanguage
) {
  Surface(
    shape = RoundedCornerShape(14.dp),
    color = CyberSurface,
    border = BorderStroke(1.dp, GlassHighlight),
    modifier = Modifier.fillMaxWidth()
  ) {
    Row(
      modifier = Modifier
        .fillMaxWidth()
        .background(
          Brush.horizontalGradient(
            listOf(
              NeonCyan.copy(alpha = 0.14f),
              NeonPurple.copy(alpha = 0.08f),
              Color.Transparent
            )
          )
        )
        .padding(horizontal = 14.dp, vertical = 12.dp),
      verticalAlignment = Alignment.CenterVertically
    ) {
      Box(
        modifier = Modifier
          .size(40.dp)
          .clip(RoundedCornerShape(11.dp))
          .background(NeonCyan.copy(alpha = 0.16f))
          .border(1.dp, NeonCyan.copy(alpha = 0.55f), RoundedCornerShape(11.dp)),
        contentAlignment = Alignment.Center
      ) {
        Icon(
          imageVector = Icons.Default.Tune,
          contentDescription = tr("Pengaturan", "Settings"),
          tint = NeonCyan,
          modifier = Modifier.size(21.dp)
        )
      }
      Spacer(modifier = Modifier.width(12.dp))
      Column(modifier = Modifier.weight(1f)) {
        Text(
          text = tr("PENGATURAN APLIKASI", "APP SETTINGS"),
          color = TextPrimary,
          fontSize = 14.sp,
          fontWeight = FontWeight.ExtraBold,
          letterSpacing = 0.6.sp
        )
        Text(
          text = tr(
            id = "Ketuk menu di bawah untuk membuka atau menutup pengaturan",
            en = "Tap any item below to expand or collapse settings"
          ),
          color = TextSecondary,
          fontSize = 11.sp,
          maxLines = 1,
          overflow = TextOverflow.Ellipsis
        )
      }
      Spacer(modifier = Modifier.width(8.dp))
      Row(horizontalArrangement = Arrangement.spacedBy(5.dp)) {
        Surface(
          shape = RoundedCornerShape(7.dp),
          color = NeonCyan.copy(alpha = 0.14f),
          border = BorderStroke(0.7.dp, NeonCyan.copy(alpha = 0.45f))
        ) {
          Text(
            text = selectedLanguage.shortCode,
            color = NeonCyan,
            fontSize = 9.5.sp,
            fontWeight = FontWeight.Bold,
            fontFamily = FontFamily.Monospace,
            modifier = Modifier.padding(horizontal = 6.dp, vertical = 3.dp)
          )
        }
        Surface(
          shape = RoundedCornerShape(7.dp),
          color = LaserGreen.copy(alpha = 0.14f),
          border = BorderStroke(0.7.dp, LaserGreen.copy(alpha = 0.45f))
        ) {
          Text(
            text = selectedTheme.title,
            color = LaserGreen,
            fontSize = 9.5.sp,
            fontWeight = FontWeight.Bold,
            maxLines = 1,
            modifier = Modifier.padding(horizontal = 6.dp, vertical = 3.dp)
          )
        }
      }
    }
  }
}

@Composable
private fun LanguageSelectorCard(
  selectedLanguage: AppLanguage,
  expanded: Boolean,
  onToggleExpand: () -> Unit,
  onSelectLanguage: (AppLanguage) -> Unit
) {
  CollapsibleSettingsCard(
    icon = Icons.Default.Language,
    accentColor = LaserGreen,
    title = tr("BAHASA APLIKASI", "APP LANGUAGE"),
    subtitle = tr("Pilih bahasa antarmuka aplikasi", "Choose interface language"),
    summaryBadge = selectedLanguage.shortCode,
    expanded = expanded,
    testTagKey = "language",
    onToggleExpand = onToggleExpand
  ) {
    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
      AppLanguage.entries.forEach { language ->
        LanguageOptionItem(
          language = language,
          isSelected = selectedLanguage == language,
          onClick = { onSelectLanguage(language) }
        )
      }
    }
  }
}

@Composable
private fun LanguageOptionItem(
  language: AppLanguage,
  isSelected: Boolean,
  onClick: () -> Unit
) {
  val borderColor by animateColorAsState(
    targetValue = if (isSelected) LaserGreen else BorderGlow,
    animationSpec = tween(220),
    label = "lang_border"
  )
  val containerBg by animateColorAsState(
    targetValue = if (isSelected) LaserGreen.copy(alpha = 0.11f) else CyberSurfaceElevated.copy(alpha = 0.45f),
    animationSpec = tween(220),
    label = "lang_bg"
  )

  Surface(
    shape = RoundedCornerShape(13.dp),
    color = containerBg,
    border = BorderStroke(if (isSelected) 1.5.dp else 1.dp, borderColor),
    modifier = Modifier
      .fillMaxWidth()
      .heightIn(min = 56.dp)
      .clip(RoundedCornerShape(13.dp))
      .testTag("language_option_${language.storageKey}")
      .clickable { onClick() }
  ) {
    Row(
      modifier = Modifier
        .fillMaxWidth()
        .padding(horizontal = 12.dp, vertical = 10.dp),
      verticalAlignment = Alignment.CenterVertically
    ) {
      Box(
        modifier = Modifier
          .size(38.dp)
          .clip(RoundedCornerShape(10.dp))
          .background(
            if (isSelected) LaserGreen.copy(alpha = 0.2f) else CyberSurfaceVariant
          )
          .border(
            1.dp,
            if (isSelected) LaserGreen.copy(alpha = 0.7f) else BorderGlow,
            RoundedCornerShape(10.dp)
          ),
        contentAlignment = Alignment.Center
      ) {
        Text(
          text = language.shortCode,
          color = if (isSelected) LaserGreen else TextSecondary,
          fontSize = 12.5.sp,
          fontWeight = FontWeight.Black,
          fontFamily = FontFamily.Monospace
        )
      }

      Spacer(modifier = Modifier.width(12.dp))

      Column(modifier = Modifier.weight(1f)) {
        Row(
          verticalAlignment = Alignment.CenterVertically,
          horizontalArrangement = Arrangement.spacedBy(6.dp)
        ) {
          Text(
            text = language.nativeName,
            color = TextPrimary,
            fontSize = 13.sp,
            fontWeight = FontWeight.Bold,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis
          )
          Surface(
            shape = RoundedCornerShape(6.dp),
            color = NeonCyan.copy(alpha = 0.14f),
            border = BorderStroke(0.6.dp, NeonCyan.copy(alpha = 0.45f))
          ) {
            Text(
              text = language.localizedBadge(),
              color = NeonCyan,
              fontSize = 8.5.sp,
              fontWeight = FontWeight.Bold,
              letterSpacing = 0.4.sp,
              maxLines = 1,
              modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp)
            )
          }
        }
        Spacer(modifier = Modifier.height(2.dp))
        Text(
          text = language.localizedSubtitle(),
          color = TextSecondary,
          fontSize = 11.sp,
          maxLines = 1,
          overflow = TextOverflow.Ellipsis
        )
      }

      Spacer(modifier = Modifier.width(8.dp))

      Box(
        modifier = Modifier
          .size(24.dp)
          .clip(CircleShape)
          .background(if (isSelected) LaserGreen else Color.Transparent)
          .border(
            width = 1.5.dp,
            color = if (isSelected) LaserGreen else TextTertiary,
            shape = CircleShape
          ),
        contentAlignment = Alignment.Center
      ) {
        if (isSelected) {
          Icon(
            imageVector = Icons.Default.Check,
            contentDescription = tr("Bahasa aktif", "Active language"),
            tint = if (AppThemeState.currentTheme.isLight) Color.White else CyberVoid,
            modifier = Modifier.size(15.dp)
          )
        }
      }
    }
  }
}

@Composable
private fun ThemeSelectorCard(
  selectedTheme: AppThemeId,
  expanded: Boolean,
  onToggleExpand: () -> Unit,
  onSelectTheme: (AppThemeId) -> Unit
) {
  CollapsibleSettingsCard(
    icon = Icons.Default.Palette,
    accentColor = NeonCyan,
    title = tr("TEMA TAMPILAN", "APPEARANCE THEME"),
    subtitle = tr("3 tema warna (termasuk tema cerah)", "3 color themes (including light mode)"),
    summaryBadge = selectedTheme.title,
    expanded = expanded,
    testTagKey = "theme",
    onToggleExpand = onToggleExpand
  ) {
    Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
      AppThemeId.entries.forEach { theme ->
        ThemeOptionItem(
          theme = theme,
          isSelected = selectedTheme == theme,
          onClick = { onSelectTheme(theme) }
        )
      }
    }
  }
}

@Composable
private fun AmbientEffectCard(
  config: AmbientEffectConfig,
  expanded: Boolean,
  onToggleExpand: () -> Unit,
  onToggleEnabled: (Boolean) -> Unit,
  onSelectType: (BackgroundEffectType) -> Unit,
  onSpeedChange: (Float) -> Unit
) {
  val accentColor = if (config.type == BackgroundEffectType.MATRIX) LaserGreen else NeonCyan
  val speedLabel = when {
    config.speed < 0.7f -> tr("Lambat", "Slow")
    config.speed <= 1.35f -> tr("Normal", "Normal")
    config.speed <= 1.9f -> tr("Cepat", "Fast")
    else -> tr("Sangat Cepat", "Turbo")
  }
  val speedFormatted = String.format(java.util.Locale.US, "%.1fx", config.speed)
  val summaryText = if (config.enabled) {
    "${config.type.localizedTitle()} • $speedFormatted"
  } else {
    tr("Mati", "Off")
  }

  CollapsibleSettingsCard(
    icon = if (config.type == BackgroundEffectType.MATRIX) Icons.Default.Code else Icons.Default.AcUnit,
    accentColor = accentColor,
    title = tr("EFEK LATAR BELAKANG", "BACKGROUND EFFECT"),
    subtitle = tr("Salju / Matrix di belakang semua menu ($summaryText)", "Snowfall / Matrix behind all menus ($summaryText)"),
    summaryBadge = summaryText,
    expanded = expanded,
    testTagKey = "ambient_effect",
    onToggleExpand = onToggleExpand,
    headerTrailingExtra = {
      Switch(
        checked = config.enabled,
        onCheckedChange = onToggleEnabled,
        modifier = Modifier.testTag("ambient_effect_switch"),
        colors = SwitchDefaults.colors(
          checkedThumbColor = if (AppThemeState.currentTheme.isLight) Color.White else CyberVoid,
          checkedTrackColor = accentColor,
          uncheckedThumbColor = TextSecondary,
          uncheckedTrackColor = CyberSurfaceElevated,
          uncheckedBorderColor = BorderGlow
        )
      )
    }
  ) {
    // Style Selector: Salju (Snow) vs Matrix
    Row(
      modifier = Modifier.fillMaxWidth(),
      horizontalArrangement = Arrangement.spacedBy(8.dp)
    ) {
      BackgroundEffectType.entries.forEach { effectType ->
        val isSelected = config.type == effectType
        val itemAccent = if (effectType == BackgroundEffectType.MATRIX) LaserGreen else NeonCyan
        val activeBorder = if (isSelected && config.enabled) itemAccent else if (isSelected) itemAccent.copy(alpha = 0.55f) else BorderGlow
        val activeBg = if (isSelected && config.enabled) itemAccent.copy(alpha = 0.14f) else CyberSurfaceElevated.copy(alpha = 0.45f)

        Surface(
          shape = RoundedCornerShape(12.dp),
          color = activeBg,
          border = BorderStroke(if (isSelected) 1.4.dp else 1.dp, activeBorder),
          modifier = Modifier
            .weight(1f)
            .heightIn(min = 58.dp)
            .clip(RoundedCornerShape(12.dp))
            .testTag("effect_type_${effectType.storageKey}")
            .clickable { onSelectType(effectType) }
        ) {
          Row(
            modifier = Modifier
              .fillMaxWidth()
              .padding(horizontal = 10.dp, vertical = 10.dp),
            verticalAlignment = Alignment.CenterVertically
          ) {
            Box(
              modifier = Modifier
                .size(34.dp)
                .clip(RoundedCornerShape(9.dp))
                .background(itemAccent.copy(alpha = if (isSelected) 0.22f else 0.10f)),
              contentAlignment = Alignment.Center
            ) {
              Icon(
                imageVector = if (effectType == BackgroundEffectType.MATRIX) Icons.Default.Code else Icons.Default.AcUnit,
                contentDescription = effectType.localizedTitle(),
                tint = if (isSelected) itemAccent else TextSecondary,
                modifier = Modifier.size(18.dp)
              )
            }
            Spacer(modifier = Modifier.width(8.dp))
            Column(modifier = Modifier.weight(1f)) {
              Text(
                text = effectType.localizedTitle(),
                color = if (isSelected) TextPrimary else TextSecondary,
                fontSize = 12.5.sp,
                fontWeight = FontWeight.Bold,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
              )
              Text(
                text = if (effectType == BackgroundEffectType.SNOW) {
                  tr("Salju turun", "Soft snow")
                } else {
                  tr("Kode hujan", "Code rain")
                },
                color = TextTertiary,
                fontSize = 10.sp,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
              )
            }
          }
        }
      }
    }

    Spacer(modifier = Modifier.height(12.dp))

    // Speed Control Section
    Surface(
      shape = RoundedCornerShape(12.dp),
      color = CyberSurfaceElevated.copy(alpha = 0.5f),
      border = BorderStroke(0.8.dp, BorderGlow),
      modifier = Modifier.fillMaxWidth()
    ) {
      Column(
        modifier = Modifier
          .fillMaxWidth()
          .padding(horizontal = 12.dp, vertical = 10.dp)
      ) {
        Row(
          modifier = Modifier.fillMaxWidth(),
          horizontalArrangement = Arrangement.SpaceBetween,
          verticalAlignment = Alignment.CenterVertically
        ) {
          Row(verticalAlignment = Alignment.CenterVertically) {
            Icon(
              imageVector = Icons.Default.Speed,
              contentDescription = null,
              tint = if (config.enabled) accentColor else TextTertiary,
              modifier = Modifier.size(16.dp)
            )
            Spacer(modifier = Modifier.width(6.dp))
            Text(
              text = tr("Kecepatan Turun", "Fall Speed"),
              color = TextPrimary,
              fontSize = 12.sp,
              fontWeight = FontWeight.SemiBold
            )
          }
          Surface(
            shape = RoundedCornerShape(6.dp),
            color = accentColor.copy(alpha = 0.14f),
            border = BorderStroke(0.6.dp, accentColor.copy(alpha = 0.45f))
          ) {
            Text(
              text = "$speedFormatted • $speedLabel",
              color = accentColor,
              fontSize = 10.sp,
              fontWeight = FontWeight.Bold,
              fontFamily = FontFamily.Monospace,
              modifier = Modifier.padding(horizontal = 7.dp, vertical = 3.dp)
            )
          }
        }

        Slider(
          value = config.speed,
          onValueChange = onSpeedChange,
          valueRange = 0.3f..2.5f,
          enabled = config.enabled,
          modifier = Modifier
            .fillMaxWidth()
            .testTag("ambient_effect_speed_slider"),
          colors = SliderDefaults.colors(
            thumbColor = accentColor,
            activeTrackColor = accentColor,
            inactiveTrackColor = BorderGlow,
            disabledThumbColor = TextTertiary,
            disabledActiveTrackColor = TextTertiary.copy(alpha = 0.4f)
          )
        )

        Row(
          modifier = Modifier.fillMaxWidth(),
          horizontalArrangement = Arrangement.spacedBy(6.dp)
        ) {
          val presets = listOf(
            0.5f to tr("0.5x Lambat", "0.5x Slow"),
            1.0f to tr("1.0x Normal", "1.0x Normal"),
            1.6f to tr("1.6x Cepat", "1.6x Fast"),
            2.2f to tr("2.2x Turbo", "2.2x Turbo")
          )
          presets.forEach { (presetValue, presetLabel) ->
            val isNear = kotlin.math.abs(config.speed - presetValue) < 0.12f
            Box(
              modifier = Modifier
                .weight(1f)
                .clip(RoundedCornerShape(7.dp))
                .background(
                  if (isNear && config.enabled) accentColor.copy(alpha = 0.20f) else CyberSurface.copy(alpha = 0.75f)
                )
                .border(
                  width = 0.8.dp,
                  color = if (isNear && config.enabled) accentColor else BorderGlow,
                  shape = RoundedCornerShape(7.dp)
                )
                .clickable(enabled = config.enabled) { onSpeedChange(presetValue) }
                .padding(vertical = 5.dp),
              contentAlignment = Alignment.Center
            ) {
              Text(
                text = presetLabel,
                color = if (isNear && config.enabled) accentColor else TextSecondary,
                fontSize = 9.5.sp,
                fontWeight = if (isNear && config.enabled) FontWeight.Bold else FontWeight.Medium,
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
private fun BackgroundSleepModeCard(
  context: Context,
  expanded: Boolean,
  onToggleExpand: () -> Unit
) {
  var isUnrestricted by remember {
    mutableStateOf(OperationTaskTracker.isIgnoringBatteryOptimizations(context))
  }
  val lifecycleOwner = androidx.lifecycle.compose.LocalLifecycleOwner.current
  DisposableEffect(lifecycleOwner) {
    val observer = androidx.lifecycle.LifecycleEventObserver { _, event ->
      if (event == androidx.lifecycle.Lifecycle.Event.ON_RESUME) {
        isUnrestricted = OperationTaskTracker.isIgnoringBatteryOptimizations(context)
      }
    }
    lifecycleOwner.lifecycle.addObserver(observer)
    onDispose { lifecycleOwner.lifecycle.removeObserver(observer) }
  }

  val accentColor = if (isUnrestricted) LaserGreen else NeonCyan

  CollapsibleSettingsCard(
    icon = Icons.Default.Bedtime,
    accentColor = accentColor,
    title = tr("Mode Sleep & Lock Screen", "Sleep & Lock Screen Mode"),
    subtitle = tr(
      "Tetap proses saat layar mati / terkunci",
      "Keep processes running when screen is off / locked"
    ),
    summaryBadge = if (isUnrestricted) tr("OPTIMAL", "OPTIMAL") else tr("AKTIF", "ACTIVE"),
    expanded = expanded,
    testTagKey = "background_sleep",
    onToggleExpand = onToggleExpand
  ) {
    Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
      Surface(
        shape = RoundedCornerShape(12.dp),
        color = LaserGreen.copy(alpha = 0.08f),
        border = BorderStroke(1.dp, LaserGreen.copy(alpha = 0.35f)),
        modifier = Modifier.fillMaxWidth()
      ) {
        Row(
          modifier = Modifier.padding(12.dp),
          verticalAlignment = Alignment.Top,
          horizontalArrangement = Arrangement.spacedBy(10.dp)
        ) {
          Icon(
            imageVector = Icons.Default.CheckCircle,
            contentDescription = null,
            tint = LaserGreen,
            modifier = Modifier.size(18.dp)
          )
          Column(verticalArrangement = Arrangement.spacedBy(3.dp)) {
            Text(
              text = tr("CPU & Wi-Fi WakeLock Otomatis Aktif", "Auto CPU & Wi-Fi WakeLock Active"),
              color = TextPrimary,
              fontSize = 12.sp,
              fontWeight = FontWeight.Bold
            )
            Text(
              text = tr(
                "Saat proses flash, upload, download, atau install berjalan, CPU dan Wi-Fi tetap aktif meski layar dimatikan/terkunci dan otomatis dilepas kembali saat proses selesai.",
                "While flashing, uploading, downloading, or installing, CPU and Wi-Fi stay awake even when the screen turns off or locks, and release automatically when done."
              ),
              color = TextSecondary,
              fontSize = 11.sp,
              lineHeight = 15.sp
            )
          }
        }
      }

      Surface(
        shape = RoundedCornerShape(12.dp),
        color = CyberSurfaceElevated.copy(alpha = 0.55f),
        border = BorderStroke(
          1.dp,
          if (isUnrestricted) LaserGreen.copy(alpha = 0.4f) else PlasmaAmber.copy(alpha = 0.45f)
        ),
        modifier = Modifier.fillMaxWidth()
      ) {
        Column(
          modifier = Modifier.padding(12.dp),
          verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
          Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
          ) {
            Text(
              text = tr("Optimasi Baterai HP", "Battery Optimization"),
              color = TextPrimary,
              fontSize = 12.sp,
              fontWeight = FontWeight.Bold
            )
            Text(
              text = if (isUnrestricted) tr("Tanpa Batasan", "Unrestricted") else tr("Dibatasi Sistem", "Restricted"),
              color = if (isUnrestricted) LaserGreen else PlasmaAmber,
              fontSize = 11.sp,
              fontWeight = FontWeight.Bold,
              fontFamily = FontFamily.Monospace
            )
          }

          Text(
            text = if (isUnrestricted) {
              tr(
                "Aplikasi sudah bebas dari pembatasan baterai sistem. Proses panjang tetap aman berjalan saat HP dalam mode sleep.",
                "App is exempt from system battery restrictions. Long operations remain safe during sleep mode."
              )
            } else {
              tr(
                "Pada beberapa merek HP (Xiaomi, Samsung, Oppo, Vivo), disarankan memilih 'Tanpa Batasan / Jangan Optimalkan' agar sistem tidak mematikan proses panjang saat layar terkunci.",
                "On some OEMs (Xiaomi, Samsung, Oppo, Vivo), setting Battery to 'Unrestricted / Don't Optimize' is recommended so the OS doesn't kill long tasks while locked."
              )
            },
            color = TextSecondary,
            fontSize = 11.sp,
            lineHeight = 15.sp
          )

          Button(
            onClick = { OperationTaskTracker.openBatteryOptimizationSettings(context) },
            colors = ButtonDefaults.buttonColors(
              containerColor = if (isUnrestricted) CyberSurfaceElevated else NeonCyan,
              contentColor = if (isUnrestricted) TextPrimary else CyberVoid
            ),
            shape = RoundedCornerShape(10.dp),
            modifier = Modifier
              .fillMaxWidth()
              .heightIn(min = 48.dp)
              .testTag("open_battery_optimization_settings_button")
          ) {
            Icon(
              imageVector = Icons.Default.BatteryChargingFull,
              contentDescription = null,
              modifier = Modifier.size(18.dp)
            )
            Spacer(modifier = Modifier.width(8.dp))
            Text(
              text = if (isUnrestricted) {
                tr("Kelola Pengaturan Baterai", "Manage Battery Settings")
              } else {
                tr("Atur Baterai Tanpa Batasan", "Set Battery to Unrestricted")
              },
              fontSize = 12.sp,
              fontWeight = FontWeight.Bold
            )
          }
        }
      }
    }
  }
}

@Composable
private fun ThemeOptionItem(
  theme: AppThemeId,
  isSelected: Boolean,
  onClick: () -> Unit
) {
  val p = theme.palette
  val borderColor by animateColorAsState(
    targetValue = if (isSelected) NeonCyan else BorderGlow,
    animationSpec = tween(220),
    label = "theme_border"
  )
  val containerBg by animateColorAsState(
    targetValue = if (isSelected) NeonCyan.copy(alpha = 0.10f) else CyberSurfaceElevated.copy(alpha = 0.45f),
    animationSpec = tween(220),
    label = "theme_bg"
  )

  Surface(
    shape = RoundedCornerShape(14.dp),
    color = containerBg,
    border = BorderStroke(if (isSelected) 1.5.dp else 1.dp, borderColor),
    modifier = Modifier
      .fillMaxWidth()
      .heightIn(min = 64.dp)
      .clip(RoundedCornerShape(14.dp))
      .testTag("theme_option_${theme.storageKey}")
      .clickable { onClick() }
  ) {
    Row(
      modifier = Modifier
        .fillMaxWidth()
        .padding(horizontal = 12.dp, vertical = 10.dp),
      verticalAlignment = Alignment.CenterVertically
    ) {
      Box(
        modifier = Modifier
          .size(width = 56.dp, height = 44.dp)
          .clip(RoundedCornerShape(10.dp))
          .background(p.background)
          .border(1.dp, p.borderGlow, RoundedCornerShape(10.dp))
          .padding(5.dp)
      ) {
        Column(
          modifier = Modifier.fillMaxSize(),
          verticalArrangement = Arrangement.SpaceBetween
        ) {
          Row(
            modifier = Modifier
              .fillMaxWidth()
              .height(10.dp)
              .clip(RoundedCornerShape(3.dp))
              .background(p.surface)
              .padding(horizontal = 3.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(3.dp)
          ) {
            Box(
              modifier = Modifier
                .size(5.dp)
                .clip(CircleShape)
                .background(p.primary)
            )
            Box(
              modifier = Modifier
                .weight(1f)
                .height(3.dp)
                .clip(RoundedCornerShape(2.dp))
                .background(p.textSecondary.copy(alpha = 0.45f))
            )
          }
          Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(4.dp),
            verticalAlignment = Alignment.CenterVertically
          ) {
            Box(
              modifier = Modifier
                .weight(1f)
                .height(13.dp)
                .clip(RoundedCornerShape(4.dp))
                .background(p.surface)
                .border(0.6.dp, p.primary.copy(alpha = 0.7f), RoundedCornerShape(4.dp))
            )
            Box(
              modifier = Modifier
                .size(11.dp)
                .clip(CircleShape)
                .background(p.primary)
            )
            Box(
              modifier = Modifier
                .size(9.dp)
                .clip(CircleShape)
                .background(p.secondary)
            )
          }
        }
      }

      Spacer(modifier = Modifier.width(12.dp))

      Column(modifier = Modifier.weight(1f)) {
        Row(
          verticalAlignment = Alignment.CenterVertically,
          horizontalArrangement = Arrangement.spacedBy(6.dp)
        ) {
          Text(
            text = theme.title,
            color = TextPrimary,
            fontSize = 13.sp,
            fontWeight = FontWeight.Bold,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis
          )
          Surface(
            shape = RoundedCornerShape(6.dp),
            color = if (theme.isLight) PlasmaAmber.copy(alpha = 0.16f) else NeonPurple.copy(alpha = 0.16f),
            border = BorderStroke(
              0.6.dp,
              if (theme.isLight) PlasmaAmber.copy(alpha = 0.55f) else NeonPurple.copy(alpha = 0.5f)
            )
          ) {
            Text(
              text = theme.localizedBadge(),
              color = if (theme.isLight) PlasmaAmber else NeonPurple,
              fontSize = 8.5.sp,
              fontWeight = FontWeight.Bold,
              letterSpacing = 0.4.sp,
              maxLines = 1,
              modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp)
            )
          }
        }
        Spacer(modifier = Modifier.height(2.dp))
        Text(
          text = theme.localizedSubtitle(),
          color = TextSecondary,
          fontSize = 11.sp,
          lineHeight = 15.sp,
          maxLines = 2,
          overflow = TextOverflow.Ellipsis
        )
      }

      Spacer(modifier = Modifier.width(8.dp))

      Box(
        modifier = Modifier
          .size(24.dp)
          .clip(CircleShape)
          .background(if (isSelected) NeonCyan else Color.Transparent)
          .border(
            width = 1.5.dp,
            color = if (isSelected) NeonCyan else TextTertiary,
            shape = CircleShape
          ),
        contentAlignment = Alignment.Center
      ) {
        if (isSelected) {
          Icon(
            imageVector = Icons.Default.Check,
            contentDescription = tr("Tema aktif", "Active theme"),
            tint = if (AppThemeState.currentTheme.isLight) Color.White else CyberVoid,
            modifier = Modifier.size(15.dp)
          )
        }
      }
    }
  }
}

@Composable
private fun AboutApplicationCard(
  expanded: Boolean,
  onToggleExpand: () -> Unit
) {
  CollapsibleSettingsCard(
    icon = Icons.Default.Info,
    accentColor = NeonPurple,
    title = tr("TENTANG APLIKASI", "ABOUT APPLICATION"),
    subtitle = "ADB & Fastboot Tool • ${BuildConfig.APPLICATION_ID}",
    summaryBadge = "v${BuildConfig.VERSION_NAME}",
    expanded = expanded,
    testTagKey = "about",
    onToggleExpand = onToggleExpand
  ) {
    Text(
      text = tr(
        id = "ADB & Fastboot Tool adalah perangkat utilitas Android portabel yang dirancang bagi teknisi, pengembang, dan pengguna tingkat lanjut untuk mengelola, mendiagnosis, serta memelihara perangkat Android langsung dari ponsel atau tablet tanpa memerlukan PC.",
        en = "ADB & Fastboot Tool is a portable Android utility suite built for technicians, developers, and power users to manage, diagnose, and maintain Android devices directly from a phone or tablet without needing a PC."
      ),
      color = TextPrimary,
      fontSize = 12.sp,
      lineHeight = 18.sp
    )

    Spacer(modifier = Modifier.height(10.dp))

    Surface(
      shape = RoundedCornerShape(10.dp),
      color = CyberSurfaceElevated.copy(alpha = 0.6f),
      border = BorderStroke(0.8.dp, BorderGlow)
    ) {
      Row(
        modifier = Modifier
          .fillMaxWidth()
          .padding(horizontal = 12.dp, vertical = 9.dp),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically
      ) {
        Column {
          Text(
            text = tr("ID PAKET", "PACKAGE ID"),
            color = TextTertiary,
            fontSize = 9.sp,
            fontWeight = FontWeight.Bold,
            letterSpacing = 0.6.sp
          )
          Text(
            text = BuildConfig.APPLICATION_ID,
            color = TextPrimary,
            fontSize = 11.5.sp,
            fontFamily = FontFamily.Monospace,
            fontWeight = FontWeight.SemiBold
          )
        }
        Surface(
          shape = RoundedCornerShape(6.dp),
          color = NeonCyan.copy(alpha = 0.14f),
          border = BorderStroke(0.6.dp, NeonCyan.copy(alpha = 0.45f))
        ) {
          Text(
            text = "Build ${BuildConfig.VERSION_CODE}",
            color = NeonCyan,
            fontSize = 10.sp,
            fontWeight = FontWeight.Bold,
            fontFamily = FontFamily.Monospace,
            modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp)
          )
        }
      }
    }

    Spacer(modifier = Modifier.height(12.dp))

    Text(
      text = tr("FITUR UTAMA", "KEY FEATURES"),
      color = TextTertiary,
      fontSize = 10.sp,
      fontWeight = FontWeight.Bold,
      letterSpacing = 0.8.sp
    )
    Spacer(modifier = Modifier.height(8.dp))

    Column(verticalArrangement = Arrangement.spacedBy(7.dp)) {
      AboutFeatureRow(
        icon = Icons.Default.DeveloperMode,
        tint = NeonCyan,
        title = tr("ADB & Debloater Pintar", "Smart ADB & Debloater"),
        description = tr(
          id = "Kelola aplikasi, bersihkan bloatware aman, dan pasang APK via USB OTG, Wireless ADB, atau Shizuku lokal.",
          en = "Manage apps, safely remove bloatware, and install APKs over USB OTG, Wireless ADB, or local Shizuku."
        )
      )
      AboutFeatureRow(
        icon = Icons.Default.FolderOpen,
        tint = LaserGreen,
        title = tr("File Manager & Boot Manager", "File Manager & Boot Manager"),
        description = tr(
          id = "Transfer berkas dua arah antar perangkat serta navigasi cepat ke Recovery, Bootloader, FastbootD, dan EDL.",
          en = "Two-way file transfers between devices plus quick reboot shortcuts to Recovery, Bootloader, FastbootD, and EDL."
        )
      )
      AboutFeatureRow(
        icon = Icons.Default.Bolt,
        tint = NeonPurple,
        title = tr("Fastboot Flasher & Diagnostik", "Fastboot Flasher & Diagnostics"),
        description = tr(
          id = "Flashing partisi sistem (boot, init_boot, recovery, vbmeta), pergantian slot A/B, dan inspeksi spesifikasi perangkat.",
          en = "System partition flashing (boot, init_boot, recovery, vbmeta), A/B slot switching, and full target device inspection."
        )
      )
      AboutFeatureRow(
        icon = Icons.Default.Terminal,
        tint = PlasmaAmber,
        title = tr("Terminal Terpadu Real-Time", "Unified Real-Time Terminal"),
        description = tr(
          id = "Jalankan perintah ADB Shell maupun Fastboot secara langsung dengan keluaran log instan.",
          en = "Execute ADB Shell and Fastboot commands directly with instant live console output."
        )
      )
    }
  }
}

@Composable
private fun AboutFeatureRow(
  icon: ImageVector,
  tint: Color,
  title: String,
  description: String
) {
  Row(
    modifier = Modifier.fillMaxWidth(),
    verticalAlignment = Alignment.Top
  ) {
    Box(
      modifier = Modifier
        .padding(top = 2.dp)
        .size(28.dp)
        .clip(RoundedCornerShape(8.dp))
        .background(tint.copy(alpha = 0.14f)),
      contentAlignment = Alignment.Center
    ) {
      Icon(
        imageVector = icon,
        contentDescription = null,
        tint = tint,
        modifier = Modifier.size(15.dp)
      )
    }
    Spacer(modifier = Modifier.width(10.dp))
    Column(modifier = Modifier.weight(1f)) {
      Text(
        text = title,
        color = TextPrimary,
        fontSize = 12.sp,
        fontWeight = FontWeight.SemiBold
      )
      Text(
        text = description,
        color = TextSecondary,
        fontSize = 11.sp,
        lineHeight = 15.5.sp
      )
    }
  }
}

@Composable
private fun DeveloperContactCard(
  context: Context,
  expanded: Boolean,
  onToggleExpand: () -> Unit,
  onOpenQris: () -> Unit
) {
  val developerName = "ZACKA"
  val developerEmail = "tingkatdewa@gmail.com"
  val developerContact = "08881225254"
  val developerWhatsApp = "628881225254"

  CollapsibleSettingsCard(
    icon = Icons.Default.Person,
    accentColor = LaserGreen,
    title = tr("PENGEMBANG & KONTAK", "DEVELOPER & CONTACT"),
    subtitle = "$developerEmail • $developerContact",
    summaryBadge = developerName,
    expanded = expanded,
    testTagKey = "developer",
    onToggleExpand = onToggleExpand
  ) {
    Surface(
      shape = RoundedCornerShape(12.dp),
      color = CyberSurfaceElevated.copy(alpha = 0.65f),
      border = BorderStroke(0.8.dp, LaserGreen.copy(alpha = 0.4f)),
      modifier = Modifier.fillMaxWidth()
    ) {
      Row(
        modifier = Modifier
          .fillMaxWidth()
          .padding(12.dp),
        verticalAlignment = Alignment.CenterVertically
      ) {
        Box(
          modifier = Modifier
            .size(44.dp)
            .clip(CircleShape)
            .background(
              Brush.linearGradient(
                listOf(LaserGreen.copy(alpha = 0.25f), NeonCyan.copy(alpha = 0.25f))
              )
            )
            .border(1.2.dp, LaserGreen.copy(alpha = 0.7f), CircleShape),
          contentAlignment = Alignment.Center
        ) {
          Text(
            text = "Z",
            color = LaserGreen,
            fontSize = 18.sp,
            fontWeight = FontWeight.Black,
            fontFamily = FontFamily.Monospace
          )
        }
        Spacer(modifier = Modifier.width(12.dp))
        Column(modifier = Modifier.weight(1f)) {
          Text(
            text = tr("PENGEMBANG", "DEVELOPER"),
            color = TextTertiary,
            fontSize = 9.5.sp,
            fontWeight = FontWeight.Bold,
            letterSpacing = 0.8.sp
          )
          Text(
            text = developerName,
            color = TextPrimary,
            fontSize = 16.sp,
            fontWeight = FontWeight.ExtraBold,
            letterSpacing = 1.sp
          )
          Text(
            text = "Android System & Tools Developer",
            color = TextSecondary,
            fontSize = 11.sp
          )
        }
      }
    }

    Spacer(modifier = Modifier.height(10.dp))

    val emailLabel = tr("Email Pengembang", "Developer Email")
    val phoneLabel = tr("Kontak Pengembang", "Developer Contact")

    ContactActionRow(
      icon = Icons.Default.Email,
      accent = NeonCyan,
      label = "Email",
      value = developerEmail,
      actionLabel = "Email",
      testTagPrefix = "contact_email",
      onCopy = { copyToClipboard(context, emailLabel, developerEmail) },
      onAction = {
        runCatching {
          val intent = Intent(Intent.ACTION_SENDTO).apply {
            data = Uri.parse("mailto:$developerEmail")
            putExtra(
              Intent.EXTRA_SUBJECT,
              tr("ADB & Fastboot Tool - Masukan & Dukungan", "ADB & Fastboot Tool - Feedback & Support")
            )
          }
          context.startActivity(
            Intent.createChooser(intent, tr("Kirim Email ke $developerName", "Send Email to $developerName"))
          )
        }.onFailure {
          copyToClipboard(context, emailLabel, developerEmail)
        }
      }
    )

    Spacer(modifier = Modifier.height(8.dp))

    ContactActionRow(
      icon = Icons.Default.Phone,
      accent = LaserGreen,
      label = tr("Kontak / WhatsApp", "Contact / WhatsApp"),
      value = developerContact,
      actionLabel = tr("Hubungi", "Contact"),
      testTagPrefix = "contact_phone",
      onCopy = { copyToClipboard(context, phoneLabel, developerContact) },
      onAction = {
        runCatching {
          val waIntent = Intent(Intent.ACTION_VIEW, Uri.parse("https://wa.me/$developerWhatsApp"))
          context.startActivity(waIntent)
        }.onFailure {
          runCatching {
            val dialIntent = Intent(Intent.ACTION_DIAL, Uri.parse("tel:$developerContact"))
            context.startActivity(dialIntent)
          }.onFailure {
            copyToClipboard(context, phoneLabel, developerContact)
          }
        }
      }
    )

    Spacer(modifier = Modifier.height(10.dp))

    Button(
      onClick = onOpenQris,
      shape = RoundedCornerShape(11.dp),
      colors = ButtonDefaults.buttonColors(
        containerColor = PlasmaAmber.copy(alpha = 0.22f),
        contentColor = PlasmaAmber
      ),
      border = BorderStroke(1.dp, PlasmaAmber.copy(alpha = 0.65f)),
      modifier = Modifier
        .fillMaxWidth()
        .heightIn(min = 44.dp)
        .testTag("developer_open_qris_button")
    ) {
      Icon(
        imageVector = Icons.Default.LocalCafe,
        contentDescription = null,
        tint = PlasmaAmber,
        modifier = Modifier.size(17.dp)
      )
      Spacer(modifier = Modifier.width(8.dp))
      Text(
        text = tr("Traktir Kopi / Donasi via QRIS", "Buy Me a Coffee / Donate via QRIS"),
        fontSize = 12.sp,
        fontWeight = FontWeight.Bold,
        color = PlasmaAmber
      )
    }
  }
}

@Composable
private fun DonationQrisCard(
  context: Context,
  expanded: Boolean,
  onToggleExpand: () -> Unit,
  onZoomQris: () -> Unit
) {
  CollapsibleSettingsCard(
    icon = Icons.Default.LocalCafe,
    accentColor = PlasmaAmber,
    title = tr("DONASI / TRAKTIR KOPI", "DONATE / BUY COFFEE"),
    subtitle = tr("Dukung pengembang via QRIS (Semua E-Wallet & Bank)", "Support the developer via QRIS"),
    summaryBadge = "QRIS",
    expanded = expanded,
    testTagKey = "donation_qris",
    onToggleExpand = onToggleExpand
  ) {
    Column(
      modifier = Modifier.fillMaxWidth(),
      horizontalAlignment = Alignment.CenterHorizontally,
      verticalArrangement = Arrangement.spacedBy(10.dp)
    ) {
      Text(
        text = tr(
          id = "Suka dan terbantu dengan aplikasi ini? Anda dapat mendukung pengembangan & pembaruan fitur berikutnya dengan traktir kopi seikhlasnya melalui QRIS di bawah ini.",
          en = "Finding this app helpful? Support ongoing development and future updates by buying the developer a coffee using the QRIS code below."
        ),
        color = TextSecondary,
        fontSize = 11.5.sp,
        lineHeight = 17.sp,
        textAlign = TextAlign.Center
      )

      // High-contrast white QRIS container so QR scanners read effortlessly on all themes
      Surface(
        shape = RoundedCornerShape(16.dp),
        color = Color.White,
        border = BorderStroke(1.5.dp, PlasmaAmber.copy(alpha = 0.7f)),
        shadowElevation = 4.dp,
        modifier = Modifier
          .fillMaxWidth()
          .widthIn(max = 300.dp)
          .clip(RoundedCornerShape(16.dp))
          .testTag("qris_image_preview")
          .clickable { onZoomQris() }
      ) {
        Column(
          modifier = Modifier
            .fillMaxWidth()
            .padding(10.dp),
          horizontalAlignment = Alignment.CenterHorizontally
        ) {
          Image(
            painter = painterResource(id = R.drawable.qris_donation),
            contentDescription = tr("Kode QRIS Donasi OpenPays", "OpenPays QRIS Donation Code"),
            contentScale = ContentScale.FillWidth,
            modifier = Modifier
              .fillMaxWidth()
              .clip(RoundedCornerShape(10.dp))
          )
          Spacer(modifier = Modifier.height(6.dp))
          Text(
            text = tr("Ketuk gambar untuk memperbesar QRIS", "Tap image to enlarge QRIS"),
            color = Color(0xFF475569),
            fontSize = 10.sp,
            fontWeight = FontWeight.SemiBold
          )
        }
      }

      Surface(
        shape = RoundedCornerShape(10.dp),
        color = CyberSurfaceElevated.copy(alpha = 0.55f),
        border = BorderStroke(0.8.dp, BorderGlow),
        modifier = Modifier.fillMaxWidth()
      ) {
        Row(
          modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 12.dp, vertical = 8.dp),
          horizontalArrangement = Arrangement.SpaceBetween,
          verticalAlignment = Alignment.CenterVertically
        ) {
          Column {
            Text(
              text = "QRIS • OpenPays",
              color = TextPrimary,
              fontSize = 12.sp,
              fontWeight = FontWeight.Bold
            )
            Text(
              text = "NMID: ID1021059466370",
              color = TextSecondary,
              fontSize = 10.5.sp,
              fontFamily = FontFamily.Monospace
            )
          }
          Surface(
            shape = RoundedCornerShape(6.dp),
            color = LaserGreen.copy(alpha = 0.16f),
            border = BorderStroke(0.6.dp, LaserGreen.copy(alpha = 0.45f))
          ) {
            Text(
              text = "GPN / ALL E-WALLET",
              color = LaserGreen,
              fontSize = 9.sp,
              fontWeight = FontWeight.Bold,
              fontFamily = FontFamily.Monospace,
              modifier = Modifier.padding(horizontal = 7.dp, vertical = 3.dp)
            )
          }
        }
      }

      Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.spacedBy(8.dp)
      ) {
        OutlinedButton(
          onClick = onZoomQris,
          shape = RoundedCornerShape(10.dp),
          border = BorderStroke(1.dp, NeonCyan.copy(alpha = 0.65f)),
          colors = ButtonDefaults.outlinedButtonColors(contentColor = NeonCyan),
          modifier = Modifier
            .weight(1f)
            .heightIn(min = 44.dp)
            .testTag("qris_zoom_button")
        ) {
          Icon(
            imageVector = Icons.Default.ZoomIn,
            contentDescription = null,
            modifier = Modifier.size(16.dp)
          )
          Spacer(modifier = Modifier.width(5.dp))
          Text(
            text = tr("Perbesar", "Enlarge"),
            fontSize = 11.5.sp,
            fontWeight = FontWeight.Bold
          )
        }

        Button(
          onClick = { saveQrisToGallery(context) },
          shape = RoundedCornerShape(10.dp),
          colors = ButtonDefaults.buttonColors(
            containerColor = NeonYellowDark,
            contentColor = Color.White
          ),
          modifier = Modifier
            .weight(1f)
            .heightIn(min = 44.dp)
            .testTag("qris_save_gallery_button")
        ) {
          Icon(
            imageVector = Icons.Default.Download,
            contentDescription = null,
            modifier = Modifier.size(16.dp)
          )
          Spacer(modifier = Modifier.width(5.dp))
          Text(
            text = tr("Simpan QRIS", "Save QRIS"),
            fontSize = 11.5.sp,
            fontWeight = FontWeight.Bold
          )
        }
      }
    }
  }
}

@Composable
private fun QrisFullscreenDialog(
  context: Context,
  onDismiss: () -> Unit
) {
  Dialog(
    onDismissRequest = onDismiss,
    properties = DialogProperties(usePlatformDefaultWidth = false)
  ) {
    Surface(
      shape = RoundedCornerShape(20.dp),
      color = CyberSurface,
      border = BorderStroke(1.2.dp, PlasmaAmber.copy(alpha = 0.7f)),
      modifier = Modifier
        .fillMaxWidth(0.92f)
        .widthIn(max = 440.dp)
        .padding(vertical = 16.dp)
    ) {
      Column(
        modifier = Modifier
          .fillMaxWidth()
          .verticalScroll(rememberScrollState())
          .padding(16.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(12.dp)
      ) {
        Row(
          modifier = Modifier.fillMaxWidth(),
          horizontalArrangement = Arrangement.SpaceBetween,
          verticalAlignment = Alignment.CenterVertically
        ) {
          Row(verticalAlignment = Alignment.CenterVertically) {
            Icon(
              imageVector = Icons.Default.LocalCafe,
              contentDescription = null,
              tint = PlasmaAmber,
              modifier = Modifier.size(20.dp)
            )
            Spacer(modifier = Modifier.width(8.dp))
            Text(
              text = tr("Donasi / Traktir Kopi (QRIS)", "Donate / Buy Coffee (QRIS)"),
              color = TextPrimary,
              fontSize = 14.sp,
              fontWeight = FontWeight.Bold
            )
          }
          IconButton(
            onClick = onDismiss,
            modifier = Modifier.size(36.dp)
          ) {
            Icon(
              imageVector = Icons.Default.Close,
              contentDescription = tr("Tutup", "Close"),
              tint = TextSecondary
            )
          }
        }

        Surface(
          shape = RoundedCornerShape(14.dp),
          color = Color.White,
          modifier = Modifier.fillMaxWidth()
        ) {
          Image(
            painter = painterResource(id = R.drawable.qris_donation),
            contentDescription = tr("QRIS OpenPays Penuh", "Full OpenPays QRIS"),
            contentScale = ContentScale.FillWidth,
            modifier = Modifier
              .fillMaxWidth()
              .padding(8.dp)
              .clip(RoundedCornerShape(10.dp))
          )
        }

        Text(
          text = tr(
            "Scan langsung dengan GoPay, DANA, OVO, ShopeePay, LinkAja, atau Mobile Banking. Atau simpan ke Galeri untuk import gambar QRIS di HP ini.",
            "Scan with GoPay, DANA, OVO, ShopeePay, or any Indonesian Mobile Banking app, or save to Gallery to pay from this phone."
          ),
          color = TextSecondary,
          fontSize = 11.sp,
          lineHeight = 16.sp,
          textAlign = TextAlign.Center
        )

        Row(
          modifier = Modifier.fillMaxWidth(),
          horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
          OutlinedButton(
            onClick = onDismiss,
            shape = RoundedCornerShape(10.dp),
            border = BorderStroke(1.dp, BorderGlow),
            colors = ButtonDefaults.outlinedButtonColors(contentColor = TextPrimary),
            modifier = Modifier
              .weight(0.42f)
              .heightIn(min = 44.dp)
          ) {
            Text(tr("Tutup", "Close"), fontSize = 12.sp, fontWeight = FontWeight.Bold)
          }
          Button(
            onClick = { saveQrisToGallery(context) },
            shape = RoundedCornerShape(10.dp),
            colors = ButtonDefaults.buttonColors(
              containerColor = NeonYellowDark,
              contentColor = Color.White
            ),
            modifier = Modifier
              .weight(0.58f)
              .heightIn(min = 44.dp)
          ) {
            Icon(
              imageVector = Icons.Default.Download,
              contentDescription = null,
              modifier = Modifier.size(16.dp)
            )
            Spacer(modifier = Modifier.width(6.dp))
            Text(tr("Simpan ke Galeri", "Save to Gallery"), fontSize = 12.sp, fontWeight = FontWeight.Bold)
          }
        }
      }
    }
  }
}

@Composable
private fun ContactActionRow(
  icon: ImageVector,
  accent: Color,
  label: String,
  value: String,
  actionLabel: String,
  testTagPrefix: String,
  onCopy: () -> Unit,
  onAction: () -> Unit
) {
  Surface(
    shape = RoundedCornerShape(12.dp),
    color = CyberSurfaceElevated.copy(alpha = 0.45f),
    border = BorderStroke(0.8.dp, BorderGlow),
    modifier = Modifier.fillMaxWidth()
  ) {
    Row(
      modifier = Modifier
        .fillMaxWidth()
        .padding(horizontal = 12.dp, vertical = 10.dp),
      verticalAlignment = Alignment.CenterVertically
    ) {
      Box(
        modifier = Modifier
          .size(34.dp)
          .clip(RoundedCornerShape(9.dp))
          .background(accent.copy(alpha = 0.14f)),
        contentAlignment = Alignment.Center
      ) {
        Icon(
          imageVector = icon,
          contentDescription = label,
          tint = accent,
          modifier = Modifier.size(18.dp)
        )
      }
      Spacer(modifier = Modifier.width(10.dp))
      Column(modifier = Modifier.weight(1f)) {
        Text(
          text = label,
          color = TextTertiary,
          fontSize = 10.sp,
          fontWeight = FontWeight.Medium
        )
        Text(
          text = value,
          color = TextPrimary,
          fontSize = 12.5.sp,
          fontWeight = FontWeight.SemiBold,
          fontFamily = FontFamily.Monospace,
          maxLines = 1,
          overflow = TextOverflow.Ellipsis
        )
      }
      Spacer(modifier = Modifier.width(6.dp))
      IconButton(
        onClick = onCopy,
        modifier = Modifier
          .size(40.dp)
          .testTag("${testTagPrefix}_copy")
      ) {
        Icon(
          imageVector = Icons.Default.ContentCopy,
          contentDescription = tr("Salin $label", "Copy $label"),
          tint = TextSecondary,
          modifier = Modifier.size(18.dp)
        )
      }
      Spacer(modifier = Modifier.width(4.dp))
      FilledTonalButton(
        onClick = onAction,
        shape = RoundedCornerShape(9.dp),
        contentPadding = PaddingValues(horizontal = 10.dp, vertical = 0.dp),
        colors = ButtonDefaults.filledTonalButtonColors(
          containerColor = accent.copy(alpha = 0.18f),
          contentColor = accent
        ),
        modifier = Modifier
          .heightIn(min = 36.dp)
          .testTag("${testTagPrefix}_open")
      ) {
        Text(
          text = actionLabel,
          fontSize = 11.sp,
          fontWeight = FontWeight.Bold,
          maxLines = 1
        )
      }
    }
  }
}

@Composable
private fun LicenseInfoCard(
  expanded: Boolean,
  onToggleExpand: () -> Unit
) {
  CollapsibleSettingsCard(
    icon = Icons.Default.Gavel,
    accentColor = PlasmaAmber,
    title = tr("LISENSI & KETENTUAN", "LICENSE & TERMS"),
    subtitle = tr("Hak cipta, sumber terbuka & peringatan risiko", "Copyright, open-source & safety notice"),
    summaryBadge = "© ZACKA",
    expanded = expanded,
    testTagKey = "license",
    onToggleExpand = onToggleExpand
  ) {
    Surface(
      shape = RoundedCornerShape(10.dp),
      color = CyberSurfaceElevated.copy(alpha = 0.5f),
      border = BorderStroke(0.8.dp, BorderGlow),
      modifier = Modifier.fillMaxWidth()
    ) {
      Column(
        modifier = Modifier.padding(12.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp)
      ) {
        Text(
          text = tr(
            id = "© 2025–2026 ZACKA. Seluruh hak cipta dilindungi.",
            en = "© 2025–2026 ZACKA. All rights reserved."
          ),
          color = TextPrimary,
          fontSize = 12.sp,
          fontWeight = FontWeight.Bold
        )
        Text(
          text = tr(
            id = "Lisensi Penggunaan: Perangkat lunak ini didistribusikan untuk keperluan pengembangan, diagnostik, dan pemeliharaan perangkat Android secara mandiri dengan ketentuan apa adanya (AS-IS) tanpa jaminan tersurat maupun tersirat.",
            en = "Usage License: This software is distributed for independent Android development, diagnostics, and device maintenance on an \"AS-IS\" basis without express or implied warranties."
          ),
          color = TextSecondary,
          fontSize = 11.5.sp,
          lineHeight = 17.sp
        )
        Text(
          text = tr(
            id = "Komponen Sumber Terbuka: Dibangun menggunakan ekosistem Android Open Source Project (AOSP), Jetpack Compose, Material Design 3, Shizuku API (Apache License 2.0), serta protokol terbuka Android Debug Bridge (ADB) & Fastboot.",
            en = "Open-Source Components: Built on the Android Open Source Project (AOSP), Jetpack Compose, Material Design 3, Shizuku API (Apache License 2.0), and open Android Debug Bridge (ADB) & Fastboot protocols."
          ),
          color = TextSecondary,
          fontSize = 11.5.sp,
          lineHeight = 17.sp
        )
        HorizontalDivider(thickness = 0.6.dp, color = BorderGlow)
        Row(verticalAlignment = Alignment.Top) {
          Icon(
            imageVector = Icons.Default.WarningAmber,
            contentDescription = null,
            tint = PlasmaAmber,
            modifier = Modifier
              .padding(top = 1.dp)
              .size(15.dp)
          )
          Spacer(modifier = Modifier.width(7.dp))
          Text(
            text = tr(
              id = "Peringatan Risiko: Operasi flashing partisi, unlock bootloader, dan penghapusan aplikasi sistem berpotensi menyebabkan gangguan sistem atau kehilangan data apabila dijalankan secara keliru. Selalu cadangkan data penting sebelum melanjutkan.",
              en = "Risk Notice: Partition flashing, bootloader unlocking, and system package removal can cause system instability or data loss if executed improperly. Always back up important data before proceeding."
            ),
            color = TextSecondary,
            fontSize = 11.sp,
            lineHeight = 16.sp
          )
        }
      }
    }
  }
}

private fun copyToClipboard(context: Context, label: String, text: String) {
  val clipboard = context.getSystemService(Context.CLIPBOARD_SERVICE) as? ClipboardManager
  clipboard?.setPrimaryClip(ClipData.newPlainText(label, text))
  val msg = tr("$label disalin: $text", "$label copied: $text")
  Toast.makeText(context, msg, Toast.LENGTH_SHORT).show()
}

private fun saveQrisToGallery(context: Context) {
  runCatching {
    val bitmap = BitmapFactory.decodeResource(context.resources, R.drawable.qris_donation)
      ?: error("QRIS resource not found")
    val fileName = "QRIS_Donasi_ZACKA_${System.currentTimeMillis()}.jpg"
    val resolver = context.contentResolver
    val values = ContentValues().apply {
      put(MediaStore.Images.Media.DISPLAY_NAME, fileName)
      put(MediaStore.Images.Media.MIME_TYPE, "image/jpeg")
      if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
        put(MediaStore.Images.Media.RELATIVE_PATH, "${Environment.DIRECTORY_PICTURES}/ADB Fastboot Tool")
        put(MediaStore.Images.Media.IS_PENDING, 1)
      }
    }
    val uri = resolver.insert(MediaStore.Images.Media.EXTERNAL_CONTENT_URI, values)
      ?: error("Failed to create MediaStore entry")
    resolver.openOutputStream(uri)?.use { out ->
      bitmap.compress(Bitmap.CompressFormat.JPEG, 95, out)
    } ?: error("Failed to open output stream")
    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
      values.clear()
      values.put(MediaStore.Images.Media.IS_PENDING, 0)
      resolver.update(uri, values, null, null)
    }
    Toast.makeText(
      context,
      tr(
        "QRIS berhasil disimpan ke Galeri (Pictures/ADB Fastboot Tool)",
        "QRIS saved to Gallery (Pictures/ADB Fastboot Tool)"
      ),
      Toast.LENGTH_LONG
    ).show()
  }.onFailure {
    Toast.makeText(
      context,
      tr("Gagal menyimpan QRIS ke Galeri", "Failed to save QRIS to Gallery"),
      Toast.LENGTH_SHORT
    ).show()
  }
}

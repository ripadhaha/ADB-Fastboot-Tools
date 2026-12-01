package com.example.ui.screens

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.net.Uri
import android.provider.OpenableColumns
import android.widget.Toast
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.model.LogType
import com.example.model.TerminalOperationState
import com.example.model.formatFileSizeDisplay
import com.example.ui.components.TopTabChoiceBar
import com.example.ui.theme.*
import com.example.viewmodel.MainViewModel
import com.example.viewmodel.TerminalTopTab

enum class TerminalScope {
  FASTBOOT,
  ADB
}

/**
 * Unified top-level Terminal menu merging ADB & Shell Terminal and Fastboot Terminal
 * with a clean mode switcher at the top.
 */
@Composable
fun UnifiedTerminalScreen(
  viewModel: MainViewModel,
  modifier: Modifier = Modifier
) {
  val terminalTopTab by viewModel.terminalTopTab.collectAsState()

  Column(modifier = modifier.fillMaxSize()) {
    TopTabChoiceBar(
      tabs = listOf(
        Pair(tr("Terminal ADB & Shell", "ADB & Shell Terminal"), Icons.Default.DeveloperMode),
        Pair(tr("Terminal Fastboot", "Fastboot Terminal"), Icons.Default.Bolt)
      ),
      selectedIndex = if (terminalTopTab == TerminalTopTab.ADB) 0 else 1,
      activeColor = if (terminalTopTab == TerminalTopTab.ADB) NeonCyan else NeonPurple,
      onSelect = { idx ->
        viewModel.setTerminalTopTab(
          if (idx == 0) TerminalTopTab.ADB else TerminalTopTab.FASTBOOT
        )
      },
      modifier = Modifier
        .fillMaxWidth()
        .testTag("terminal_scope_tabs")
        .padding(horizontal = 16.dp, vertical = 6.dp)
    )

    TerminalScreen(
      viewModel = viewModel,
      scope = if (terminalTopTab == TerminalTopTab.ADB) TerminalScope.ADB else TerminalScope.FASTBOOT,
      modifier = Modifier
        .weight(1f)
        .fillMaxWidth()
    )
  }
}

/**
 * Dedicated, adaptive Terminal & Shell screen.
 * Places the command input bar firmly at the TOP inside a single stable composition slot
 * so the soft keyboard NEVER loses focus or auto-closes on tablets or phones in any orientation.
 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
fun TerminalScreen(
  viewModel: MainViewModel,
  scope: TerminalScope = TerminalScope.FASTBOOT,
  modifier: Modifier = Modifier
) {
  val context = LocalContext.current
  val isImeVisible = WindowInsets.isImeVisible
  val keyboardController = LocalSoftwareKeyboardController.current
  val focusManager = LocalFocusManager.current

  val logs by viewModel.logs.collectAsState()
  val terminalInput by viewModel.terminalInput.collectAsState()
  val device by viewModel.device.collectAsState()
  val terminalOp by viewModel.terminalOperationState.collectAsState()
  val attachedFileName by viewModel.terminalAttachedFileName.collectAsState()
  val attachedFileSize by viewModel.terminalAttachedFileSize.collectAsState()

  val listState = rememberLazyListState()

  // File Picker for inserting filename/path into terminal commands (supports .zip sideload, .img flash, .apk install, push)
  val terminalFilePicker = rememberLauncherForActivityResult(
    contract = ActivityResultContracts.OpenDocument()
  ) { uri: Uri? ->
    uri?.let {
      var displayName = if (scope == TerminalScope.FASTBOOT) "boot.img" else "file.zip"
      var size = 0L
      context.contentResolver.query(uri, null, null, null, null)?.use { cursor ->
        val nameIndex = cursor.getColumnIndex(OpenableColumns.DISPLAY_NAME)
        val sizeIndex = cursor.getColumnIndex(OpenableColumns.SIZE)
        if (cursor.moveToFirst()) {
          if (nameIndex != -1) displayName = cursor.getString(nameIndex) ?: displayName
          if (sizeIndex != -1) size = cursor.getLong(sizeIndex).coerceAtLeast(0L)
        }
      }
      if (size <= 0L) {
        try {
          context.contentResolver.openFileDescriptor(uri, "r")?.use { pfd ->
            if (pfd.statSize > 0L) size = pfd.statSize
          }
        } catch (_: Exception) {}
      }
      viewModel.setTerminalAttachedFile(uri, displayName, size)
      val currentInput = terminalInput.trim()
      val updatedInput = if (currentInput.isBlank()) {
        if (scope == TerminalScope.FASTBOOT) {
          if (displayName.endsWith(".img", ignoreCase = true) || displayName.endsWith(".bin", ignoreCase = true)) {
            "fastboot flash boot $displayName"
          } else {
            displayName
          }
        } else {
          when {
            displayName.endsWith(".apk", ignoreCase = true) -> "adb install -r $displayName"
            else -> "adb push $displayName /sdcard/Download/$displayName"
          }
        }
      } else {
        "$currentInput $displayName"
      }
      viewModel.setTerminalInput(updatedInput)
      Toast.makeText(
        context,
        "File: $displayName (${formatFileSizeDisplay(size)}) siap digunakan",
        Toast.LENGTH_SHORT
      ).show()
    }
  }

  // Auto-scroll logs to latest output whenever new logs arrive
  LaunchedEffect(logs.size) {
    if (logs.isNotEmpty()) {
      listState.animateScrollToItem(logs.size - 1)
    }
  }

  val quickCommands = remember(scope) {
    if (scope == TerminalScope.FASTBOOT) {
      listOf(
        "fastboot devices",
        "fastboot reboot",
        "fastboot reboot recovery",
        "fastboot reboot bootloader",
        "fastboot boot recovery.img",
        "fastboot flash recovery recovery.img",
        "fastboot getvar all",
        "fastboot getvar current-slot",
        "fastboot oem device-info",
        "fastboot flashing unlock",
        "fastboot flashing lock",
        "fastboot --set-active=a",
        "fastboot --set-active=b",
        "fastboot continue"
      )
    } else {
      listOf(
        "adb devices",
        "adb push file /sdcard/Download/",
        "adb shell getprop ro.product.model",
        "adb shell dumpsys battery",
        "adb shell pm list packages -3",
        "shizuku pm list packages -3",
        "shizuku getprop ro.build.version.release",
        "adb shell wm size",
        "adb shell wm density"
      )
    }
  }

  BoxWithConstraints(modifier = modifier.fillMaxSize()) {
    val isWide = maxWidth >= 600.dp

    // Single unified root Column: TerminalInputBar stays mounted at the TOP across IME state changes
    Column(
      modifier = Modifier
        .fillMaxSize()
        .padding(horizontal = 16.dp, vertical = 4.dp),
      verticalArrangement = Arrangement.spacedBy(8.dp)
    ) {
      // 1. Compact Header Row (Title + Connection Mode Badge + Copy / Clear / Hide Keyboard)
      Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically
      ) {
        Row(
          verticalAlignment = Alignment.CenterVertically,
          modifier = Modifier.weight(1f)
        ) {
          Text(
            text = if (scope == TerminalScope.FASTBOOT) tr("TERMINAL FASTBOOT", "FASTBOOT TERMINAL") else tr("TERMINAL ADB & SHELL", "ADB & SHELL TERMINAL"),
            color = if (scope == TerminalScope.FASTBOOT) NeonPurple else NeonCyan,
            fontSize = 13.5.sp,
            fontWeight = FontWeight.Bold,
            fontFamily = FontFamily.Monospace,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis
          )
          Spacer(modifier = Modifier.width(8.dp))
          Box(
            modifier = Modifier
              .clip(RoundedCornerShape(4.dp))
              .background(Color(device.mode.badgeColor).copy(alpha = 0.2f))
              .padding(horizontal = 6.dp, vertical = 2.dp)
          ) {
            Text(
              text = device.mode.label,
              color = Color(device.mode.badgeColor),
              fontSize = 9.sp,
              fontWeight = FontWeight.Bold,
              maxLines = 1
            )
          }
        }

        Row(verticalAlignment = Alignment.CenterVertically) {
          if (isImeVisible) {
            IconButton(
              onClick = {
                keyboardController?.hide()
                focusManager.clearFocus()
              },
              modifier = Modifier.size(34.dp)
            ) {
              Icon(
                imageVector = Icons.Default.KeyboardHide,
                contentDescription = tr("Tutup Keyboard", "Hide Keyboard"),
                tint = NeonCyan,
                modifier = Modifier.size(18.dp)
              )
            }
          }

          IconButton(
            onClick = {
              val allText = logs.joinToString("\n") { "[${it.timestamp}] ${it.text}" }
              val clipboard = context.getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
              clipboard.setPrimaryClip(ClipData.newPlainText("Terminal Logs", allText))
              Toast.makeText(context, tr("Log disalin ke clipboard", "Logs copied to clipboard"), Toast.LENGTH_SHORT).show()
            },
            modifier = Modifier.size(34.dp)
          ) {
            Icon(Icons.Default.ContentCopy, contentDescription = tr("Salin Log", "Copy Logs"), tint = NeonCyan, modifier = Modifier.size(16.dp))
          }

          IconButton(
            onClick = { viewModel.clearLogs() },
            modifier = Modifier.size(34.dp)
          ) {
            Icon(Icons.Default.DeleteOutline, contentDescription = tr("Hapus Log", "Clear Logs"), tint = TextSecondary, modifier = Modifier.size(16.dp))
          }
        }
      }

      // 2. Command Input Bar — Anchored at the TOP (never unmounted when IME opens/closes!)
      TerminalInputBar(
        scope = scope,
        terminalInput = terminalInput,
        isOperationRunning = terminalOp.isRunning && terminalOp.progress < 1f,
        onInputChange = { viewModel.setTerminalInput(it) },
        onSendCommand = {
          if (terminalInput.isNotBlank()) {
            viewModel.runTerminalCommand(terminalInput)
          }
        },
        onCancelCommand = { viewModel.cancelTerminalOperation() },
        onAttachFile = { terminalFilePicker.launch(arrayOf("*/*")) },
        onHideKeyboard = if (isImeVisible) {
          {
            keyboardController?.hide()
            focusManager.clearFocus()
          }
        } else null,
        modifier = Modifier.fillMaxWidth()
      )

      // 2B. Attached File Info Strip (shows filename + size ready for flash/sideload/push/install)
      AnimatedVisibility(visible = !attachedFileName.isNullOrBlank() && !terminalOp.isRunning) {
        Row(
          modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(8.dp))
            .background(CyberSurfaceElevated)
            .border(0.7.dp, NeonCyan.copy(alpha = 0.45f), RoundedCornerShape(8.dp))
            .padding(horizontal = 10.dp, vertical = 6.dp),
          horizontalArrangement = Arrangement.SpaceBetween,
          verticalAlignment = Alignment.CenterVertically
        ) {
          Row(
            verticalAlignment = Alignment.CenterVertically,
            modifier = Modifier.weight(1f)
          ) {
            Icon(
              imageVector = Icons.Default.AttachFile,
              contentDescription = null,
              tint = NeonCyan,
              modifier = Modifier.size(14.dp)
            )
            Spacer(modifier = Modifier.width(6.dp))
            Text(
              text = attachedFileName ?: "",
              color = TextPrimary,
              fontSize = 11.sp,
              fontWeight = FontWeight.Bold,
              maxLines = 1,
              overflow = TextOverflow.Ellipsis,
              modifier = Modifier.weight(1f, fill = false)
            )
            Spacer(modifier = Modifier.width(6.dp))
            Text(
              text = "(${formatFileSizeDisplay(attachedFileSize)})",
              color = NeonGreen,
              fontSize = 10.5.sp,
              fontWeight = FontWeight.Bold,
              fontFamily = FontFamily.Monospace
            )
          }
          IconButton(
            onClick = { viewModel.clearTerminalAttachedFile() },
            modifier = Modifier.size(26.dp)
          ) {
            Icon(
              imageVector = Icons.Default.Close,
              contentDescription = "Lepas file lampiran",
              tint = TextSecondary,
              modifier = Modifier.size(14.dp)
            )
          }
        }
      }

      // 2C. Live Terminal Operation Progress & Cancel Banner (cancelable anytime before 100%)
      AnimatedVisibility(visible = terminalOp.isRunning) {
        TerminalOperationProgressBanner(
          state = terminalOp,
          accentColor = if (scope == TerminalScope.FASTBOOT) NeonPurple else NeonCyan,
          onCancel = { viewModel.cancelTerminalOperation() }
        )
      }

      // 3. Body Below Input Bar (Adaptive 2-column on Tablet/Wide, Single-column on Compact)
      if (isWide) {
        // TABLET / LANDSCAPE MODE: 2-Column Dev Layout (Sidebar + Console)
        Row(
          modifier = Modifier
            .fillMaxWidth()
            .weight(1f)
            .padding(bottom = 6.dp),
          horizontalArrangement = Arrangement.spacedBy(14.dp)
        ) {
          // Left Sidebar: Quick Reboot Actions & Preset Chips
          Column(
            modifier = Modifier
              .width(265.dp)
              .fillMaxHeight()
              .clip(RoundedCornerShape(14.dp))
              .background(CyberSurface)
              .border(1.dp, BorderGlow, RoundedCornerShape(14.dp))
              .padding(12.dp)
              .verticalScroll(rememberScrollState()),
            verticalArrangement = Arrangement.spacedBy(10.dp)
          ) {
            Text(
              text = tr("TINDAKAN REBOOT", "REBOOT ACTIONS"),
              color = TextSecondary,
              fontSize = 10.sp,
              fontWeight = FontWeight.Bold,
              fontFamily = FontFamily.Monospace
            )

            Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
              Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                QuickActionButton(
                  modifier = Modifier.weight(1f),
                  title = "System",
                  icon = Icons.Default.RestartAlt,
                  color = NeonGreen
                ) { viewModel.rebootDevice("") }

                QuickActionButton(
                  modifier = Modifier.weight(1f),
                  title = "Recovery",
                  icon = Icons.Default.Healing,
                  color = NeonCyan
                ) { viewModel.rebootDevice("recovery") }
              }
              Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                QuickActionButton(
                  modifier = Modifier.weight(1f),
                  title = "Bootloader",
                  icon = Icons.Default.Bolt,
                  color = NeonPurple
                ) { viewModel.rebootDevice("bootloader") }

                QuickActionButton(
                  modifier = Modifier.weight(1f),
                  title = if (scope == TerminalScope.FASTBOOT) "Fastbootd" else "Battery",
                  icon = if (scope == TerminalScope.FASTBOOT) Icons.Default.FlashOn else Icons.Default.BatteryChargingFull,
                  color = NeonYellow
                ) {
                  if (scope == TerminalScope.FASTBOOT) {
                    viewModel.executeFastbootCommand("fastboot reboot fastboot")
                  } else {
                    viewModel.runTerminalCommand("adb shell dumpsys battery")
                  }
                }
              }
            }

            HorizontalDivider(color = BorderGlow.copy(alpha = 0.5f))

            Text(
              text = tr("PRESET PERINTAH CEPAT", "QUICK COMMAND PRESETS"),
              color = TextSecondary,
              fontSize = 10.sp,
              fontWeight = FontWeight.Bold,
              fontFamily = FontFamily.Monospace
            )

            Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
              quickCommands.forEach { cmd ->
                Box(
                  modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(6.dp))
                    .background(CyberSurfaceElevated)
                    .border(0.5.dp, BorderGlow, RoundedCornerShape(6.dp))
                    .clickable {
                      viewModel.setTerminalInput(cmd)
                      viewModel.runTerminalCommand(cmd)
                    }
                    .padding(horizontal = 8.dp, vertical = 6.dp)
                ) {
                  Text(
                    text = cmd,
                    color = if (cmd.startsWith("fastboot")) NeonPurple else if (cmd.startsWith("adb")) NeonCyan else NeonGreen,
                    fontSize = 10.sp,
                    fontFamily = FontFamily.Monospace,
                    fontWeight = FontWeight.Medium,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                  )
                }
              }
            }
          }

          // Right Pane: Console Output
          TerminalConsoleBox(
            logs = logs,
            listState = listState,
            scope = scope,
            modifier = Modifier
              .weight(1f)
              .fillMaxHeight()
          )
        }
      } else {
        // PORTRAIT / COMPACT MODE: Quick Actions + Preset Chips + Console Output
        Column(
          modifier = Modifier
            .fillMaxWidth()
            .weight(1f)
            .imePadding()
            .padding(bottom = 6.dp),
          verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
          AnimatedVisibility(
            visible = !isImeVisible,
            enter = fadeIn(),
            exit = fadeOut()
          ) {
            Row(
              modifier = Modifier.fillMaxWidth(),
              horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
              QuickActionButton(
                modifier = Modifier.weight(1f),
                title = "Reboot",
                icon = Icons.Default.RestartAlt,
                color = NeonGreen
              ) { viewModel.rebootDevice("") }

              QuickActionButton(
                modifier = Modifier.weight(1f),
                title = "Recovery",
                icon = Icons.Default.Healing,
                color = NeonCyan
              ) { viewModel.rebootDevice("recovery") }

              QuickActionButton(
                modifier = Modifier.weight(1f),
                title = "Bootloader",
                icon = Icons.Default.Bolt,
                color = NeonPurple
              ) { viewModel.rebootDevice("bootloader") }

              QuickActionButton(
                modifier = Modifier.weight(1f),
                title = if (scope == TerminalScope.FASTBOOT) "Fastbootd" else "Battery",
                icon = if (scope == TerminalScope.FASTBOOT) Icons.Default.FlashOn else Icons.Default.BatteryChargingFull,
                color = NeonYellow
              ) {
                if (scope == TerminalScope.FASTBOOT) {
                  viewModel.executeFastbootCommand("fastboot reboot fastboot")
                } else {
                  viewModel.runTerminalCommand("adb shell dumpsys battery")
                }
              }
            }
          }

          // Contextual Preset Command Chips
          LazyRow(
            horizontalArrangement = Arrangement.spacedBy(6.dp),
            modifier = Modifier.fillMaxWidth()
          ) {
            items(quickCommands) { cmd ->
              Box(
                modifier = Modifier
                  .clip(RoundedCornerShape(6.dp))
                  .background(CyberSurfaceElevated)
                  .border(1.dp, BorderGlow, RoundedCornerShape(6.dp))
                  .clickable {
                    viewModel.setTerminalInput(cmd)
                    viewModel.runTerminalCommand(cmd)
                  }
                  .padding(horizontal = 8.dp, vertical = 5.dp)
              ) {
                Text(
                  text = cmd,
                  color = if (cmd.startsWith("fastboot")) NeonPurple else if (cmd.startsWith("adb")) NeonCyan else NeonGreen,
                  fontSize = 10.sp,
                  fontFamily = FontFamily.Monospace,
                  fontWeight = FontWeight.Medium
                )
              }
            }
          }

          // Console Output Box
          TerminalConsoleBox(
            logs = logs,
            listState = listState,
            scope = scope,
            modifier = Modifier
              .fillMaxWidth()
              .weight(1f)
          )
        }
      }
    }
  }
}

@Composable
private fun TerminalConsoleBox(
  logs: List<com.example.model.LogEntry>,
  listState: androidx.compose.foundation.lazy.LazyListState,
  scope: TerminalScope,
  modifier: Modifier = Modifier
) {
  val consoleAlpha = if (AppThemeState.currentTheme.isLight) 0.78f else 0.64f
  Box(
    modifier = modifier
      .clip(RoundedCornerShape(12.dp))
      .background(TerminalBackground.copy(alpha = consoleAlpha))
      .border(1.dp, GlassHighlight, RoundedCornerShape(12.dp))
      .padding(8.dp)
  ) {
    if (logs.isEmpty()) {
      Column(
        modifier = Modifier.fillMaxSize(),
        verticalArrangement = Arrangement.Center,
        horizontalAlignment = Alignment.CenterHorizontally
      ) {
        Icon(Icons.Default.Terminal, contentDescription = null, tint = TextTertiary, modifier = Modifier.size(32.dp))
        Spacer(modifier = Modifier.height(4.dp))
        Text(
          text = if (scope == TerminalScope.FASTBOOT) {
            tr("Terminal Fastboot Siap", "Fastboot Terminal Ready")
          } else {
            tr("Terminal ADB / Shell Siap", "ADB / Shell Terminal Ready")
          },
          color = TextSecondary,
          fontSize = 12.sp,
          fontWeight = FontWeight.Bold,
          fontFamily = FontFamily.Monospace
        )
        Text(
          text = if (scope == TerminalScope.FASTBOOT)
            tr(
              "Ketik perintah Fastboot di kolom atas atau pilih chip perintah cepat.",
              "Type a Fastboot command above or tap a quick command chip."
            )
          else
            tr(
              "Ketik perintah ADB shell atau Shizuku lokal di kolom atas.",
              "Type an ADB shell or local Shizuku command above."
            ),
          color = TextTertiary,
          fontSize = 10.sp,
          fontFamily = FontFamily.Monospace
        )
      }
    } else {
      LazyColumn(
        state = listState,
        modifier = Modifier.fillMaxSize(),
        verticalArrangement = Arrangement.spacedBy(3.dp)
      ) {
        items(logs, key = { it.id }) { log ->
          val color = when (log.type) {
            LogType.COMMAND -> NeonCyan
            LogType.SUCCESS -> NeonGreen
            LogType.ERROR -> NeonRed
            LogType.WARNING -> NeonYellow
            LogType.INFO -> NeonPurple
            LogType.OUTPUT -> TextPrimary
          }
          Row {
            Text(
              text = "[${log.timestamp}] ",
              color = TextTertiary,
              fontSize = 11.sp,
              fontFamily = FontFamily.Monospace
            )
            Text(
              text = log.text,
              color = color,
              fontSize = 11.sp,
              fontFamily = FontFamily.Monospace,
              lineHeight = 14.sp
            )
          }
        }
      }
    }
  }
}

@Composable
private fun TerminalOperationProgressBanner(
  state: TerminalOperationState,
  accentColor: Color,
  onCancel: () -> Unit
) {
  val hasProgress = state.progress >= 0f
  val pct = if (hasProgress) (state.progress.coerceIn(0f, 1f) * 100).toInt() else -1

  Column(
    modifier = Modifier
      .fillMaxWidth()
      .clip(RoundedCornerShape(10.dp))
      .background(CyberSurfaceElevated)
      .border(1.dp, accentColor.copy(alpha = 0.65f), RoundedCornerShape(10.dp))
      .padding(horizontal = 10.dp, vertical = 8.dp),
    verticalArrangement = Arrangement.spacedBy(6.dp)
  ) {
    Row(
      modifier = Modifier.fillMaxWidth(),
      horizontalArrangement = Arrangement.SpaceBetween,
      verticalAlignment = Alignment.CenterVertically
    ) {
      Column(modifier = Modifier.weight(1f)) {
        Text(
          text = state.statusText.ifBlank { state.command },
          color = TextPrimary,
          fontSize = 11.sp,
          fontWeight = FontWeight.Bold,
          maxLines = 1,
          overflow = TextOverflow.Ellipsis
        )
        if (state.totalBytes > 0L) {
          val speedTxt = if (state.speedMBs > 0.05f) {
            String.format(java.util.Locale.US, " • %.1f MB/s", state.speedMBs)
          } else ""
          Text(
            text = "${formatFileSizeDisplay(state.bytesSent)} / ${formatFileSizeDisplay(state.totalBytes)}$speedTxt",
            color = accentColor,
            fontSize = 10.sp,
            fontFamily = FontFamily.Monospace,
            fontWeight = FontWeight.Medium
          )
        }
      }

      Spacer(modifier = Modifier.width(8.dp))

      Row(
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(8.dp)
      ) {
        if (pct >= 0) {
          Text(
            text = "$pct%",
            color = accentColor,
            fontSize = 13.sp,
            fontWeight = FontWeight.ExtraBold,
            fontFamily = FontFamily.Monospace,
            modifier = Modifier.testTag("terminal_progress_percent")
          )
        }

        if (state.canCancel && state.progress < 1f) {
          OutlinedButton(
            onClick = onCancel,
            modifier = Modifier
              .height(34.dp)
              .testTag("terminal_cancel_button"),
            shape = RoundedCornerShape(8.dp),
            contentPadding = PaddingValues(horizontal = 10.dp, vertical = 2.dp),
            colors = ButtonDefaults.outlinedButtonColors(
              containerColor = NeonRed.copy(alpha = 0.16f),
              contentColor = NeonRed
            ),
            border = androidx.compose.foundation.BorderStroke(1.dp, NeonRed.copy(alpha = 0.75f))
          ) {
            Icon(
              imageVector = Icons.Default.Cancel,
              contentDescription = "Batalkan proses terminal",
              tint = NeonRed,
              modifier = Modifier.size(14.dp)
            )
            Spacer(modifier = Modifier.width(4.dp))
            Text(
              text = tr("Batalkan", "Cancel"),
              color = NeonRed,
              fontSize = 10.5.sp,
              fontWeight = FontWeight.Bold
            )
          }
        }
      }
    }

    if (hasProgress) {
      LinearProgressIndicator(
        progress = { state.progress.coerceIn(0f, 1f) },
        modifier = Modifier
          .fillMaxWidth()
          .height(6.dp)
          .clip(RoundedCornerShape(3.dp)),
        color = accentColor,
        trackColor = CyberSurface
      )
    } else {
      LinearProgressIndicator(
        modifier = Modifier
          .fillMaxWidth()
          .height(5.dp)
          .clip(RoundedCornerShape(3.dp)),
        color = accentColor,
        trackColor = CyberSurface
      )
    }
  }
}

@Composable
private fun TerminalInputBar(
  scope: TerminalScope,
  terminalInput: String,
  isOperationRunning: Boolean,
  onInputChange: (String) -> Unit,
  onSendCommand: () -> Unit,
  onCancelCommand: () -> Unit,
  onAttachFile: () -> Unit,
  onHideKeyboard: (() -> Unit)?,
  modifier: Modifier = Modifier
) {
  Row(
    modifier = modifier,
    verticalAlignment = Alignment.CenterVertically,
    horizontalArrangement = Arrangement.spacedBy(6.dp)
  ) {
    // Attachment Picker Button
    IconButton(
      onClick = onAttachFile,
      enabled = !isOperationRunning,
      modifier = Modifier
        .size(48.dp)
        .clip(RoundedCornerShape(10.dp))
        .background(CyberSurfaceElevated)
        .border(1.dp, NeonCyan.copy(alpha = 0.5f), RoundedCornerShape(10.dp))
    ) {
      Icon(
        imageVector = Icons.Default.AttachFile,
        contentDescription = "Pilih file untuk disisipkan",
        tint = if (isOperationRunning) TextTertiary else NeonCyan,
        modifier = Modifier.size(18.dp)
      )
    }

    // Monospace Command Input Field
    OutlinedTextField(
      value = terminalInput,
      onValueChange = onInputChange,
      placeholder = {
        Text(
          text = if (scope == TerminalScope.FASTBOOT)
            tr("Ketik perintah fastboot...", "Type fastboot command...")
          else
            tr("Ketik adb push / install / shell...", "Type adb push / install / shell..."),
          fontSize = 12.sp,
          fontFamily = FontFamily.Monospace
        )
      },
      textStyle = TextStyle(
        fontFamily = FontFamily.Monospace,
        fontSize = 12.sp,
        color = TextPrimary
      ),
      modifier = Modifier
        .weight(1f)
        .testTag("terminal_command_input"),
      shape = RoundedCornerShape(10.dp),
      colors = OutlinedTextFieldDefaults.colors(
        focusedBorderColor = if (scope == TerminalScope.FASTBOOT) NeonPurple else NeonCyan,
        unfocusedBorderColor = BorderGlow,
        focusedTextColor = TextPrimary,
        unfocusedTextColor = TextPrimary,
        focusedContainerColor = CyberSurfaceElevated,
        unfocusedContainerColor = CyberSurfaceElevated
      ),
      singleLine = true,
      keyboardOptions = KeyboardOptions(
        imeAction = ImeAction.Send,
        autoCorrectEnabled = false
      ),
      keyboardActions = KeyboardActions(
        onSend = { if (!isOperationRunning) onSendCommand() }
      ),
      trailingIcon = {
        if (terminalInput.isNotEmpty()) {
          IconButton(
            onClick = { onInputChange("") },
            modifier = Modifier.size(28.dp)
          ) {
            Icon(
              imageVector = Icons.Default.Close,
              contentDescription = "Hapus Teks",
              tint = TextSecondary,
              modifier = Modifier.size(14.dp)
            )
          }
        }
      }
    )

    // Send Button OR Stop/Cancel Button when a heavy terminal process is running (< 100%)
    if (isOperationRunning) {
      Button(
        onClick = onCancelCommand,
        colors = ButtonDefaults.buttonColors(
          containerColor = NeonRedDark
        ),
        shape = RoundedCornerShape(10.dp),
        contentPadding = PaddingValues(horizontal = 14.dp, vertical = 12.dp),
        modifier = Modifier
          .height(48.dp)
          .testTag("terminal_stop_button")
      ) {
        Icon(
          Icons.Default.Stop,
          contentDescription = "Hentikan Proses Terminal",
          tint = Color.White,
          modifier = Modifier.size(20.dp)
        )
      }
    } else {
      Button(
        onClick = onSendCommand,
        colors = ButtonDefaults.buttonColors(
          containerColor = if (scope == TerminalScope.FASTBOOT) NeonPurpleDark else NeonCyanDark
        ),
        shape = RoundedCornerShape(10.dp),
        contentPadding = PaddingValues(horizontal = 14.dp, vertical = 12.dp),
        modifier = Modifier
          .height(48.dp)
          .testTag("terminal_send_button")
      ) {
        Icon(
          Icons.Default.Send,
          contentDescription = "Kirim Perintah",
          tint = Color.White,
          modifier = Modifier.size(18.dp)
        )
      }
    }

    // Dismiss Keyboard Button (when keyboard is open)
    if (onHideKeyboard != null) {
      IconButton(
        onClick = onHideKeyboard,
        modifier = Modifier
          .size(48.dp)
          .clip(RoundedCornerShape(10.dp))
          .background(CyberSurfaceElevated)
          .border(1.dp, BorderGlow, RoundedCornerShape(10.dp))
      ) {
        Icon(
          imageVector = Icons.Default.KeyboardHide,
          contentDescription = "Sembunyikan Keyboard",
          tint = TextSecondary,
          modifier = Modifier.size(18.dp)
        )
      }
    }
  }
}

@Composable
private fun QuickActionButton(
  modifier: Modifier = Modifier,
  title: String,
  icon: androidx.compose.ui.graphics.vector.ImageVector,
  color: Color,
  onClick: () -> Unit
) {
  Box(
    modifier = modifier
      .clip(RoundedCornerShape(8.dp))
      .background(CyberSurfaceElevated)
      .border(1.dp, color.copy(alpha = 0.35f), RoundedCornerShape(8.dp))
      .clickable(onClick = onClick)
      .padding(vertical = 6.dp, horizontal = 4.dp),
    contentAlignment = Alignment.Center
  ) {
    Column(
      horizontalAlignment = Alignment.CenterHorizontally,
      verticalArrangement = Arrangement.spacedBy(2.dp)
    ) {
      Icon(icon, contentDescription = null, tint = color, modifier = Modifier.size(16.dp))
      Text(
        text = title,
        color = TextPrimary,
        fontSize = 10.sp,
        fontWeight = FontWeight.Bold,
        maxLines = 1
      )
    }
  }
}

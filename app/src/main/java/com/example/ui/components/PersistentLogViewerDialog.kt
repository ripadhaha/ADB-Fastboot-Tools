package com.example.ui.components

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import android.widget.Toast
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import com.example.model.PersistentTerminalLogRecord
import com.example.ui.theme.*
import kotlinx.coroutines.launch

@Composable
fun PersistentLogViewerDialog(
  records: List<PersistentTerminalLogRecord>,
  fileSizeFormatted: String,
  onDismiss: () -> Unit,
  onRerunCommand: (String) -> Unit,
  onClearHistory: () -> Unit,
  onExportJson: suspend () -> String
) {
  val context = LocalContext.current
  val coroutineScope = rememberCoroutineScope()
  var searchQuery by remember { mutableStateOf("") }
  var filterStatus by remember { mutableStateOf("ALL") } // ALL, SUCCESS, ERROR
  var expandedRecordId by remember { mutableStateOf<String?>(null) }
  var showClearConfirm by remember { mutableStateOf(false) }

  val filteredRecords = remember(records, searchQuery, filterStatus) {
    records.filter { r ->
      val matchesSearch = searchQuery.isBlank() ||
          r.command.contains(searchQuery, ignoreCase = true) ||
          r.output.contains(searchQuery, ignoreCase = true)
      val matchesStatus = when (filterStatus) {
        "SUCCESS" -> r.status.equals("SUCCESS", true)
        "ERROR" -> r.status.equals("ERROR", true)
        else -> true
      }
      matchesSearch && matchesStatus
    }
  }

  Dialog(
    onDismissRequest = onDismiss,
    properties = DialogProperties(usePlatformDefaultWidth = false)
  ) {
    Surface(
      modifier = Modifier
        .fillMaxWidth(0.95f)
        .fillMaxHeight(0.90f),
      shape = RoundedCornerShape(16.dp),
      color = CyberSurface,
      border = androidx.compose.foundation.BorderStroke(1.dp, NeonPurple.copy(alpha = 0.7f))
    ) {
      Column(
        modifier = Modifier
          .fillMaxSize()
          .padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp)
      ) {
        // Dialog Header
        Row(
          modifier = Modifier.fillMaxWidth(),
          horizontalArrangement = Arrangement.SpaceBetween,
          verticalAlignment = Alignment.CenterVertically
        ) {
          Row(verticalAlignment = Alignment.CenterVertically) {
            Icon(
              imageVector = Icons.Default.HistoryEdu,
              contentDescription = null,
              tint = NeonPurple,
              modifier = Modifier.size(22.dp)
            )
            Spacer(modifier = Modifier.width(8.dp))
            Column {
              Text(
                text = "RIWAYAT LOG TERMINAL (JSON)",
                color = NeonPurple,
                fontSize = 13.sp,
                fontWeight = FontWeight.Bold,
                fontFamily = FontFamily.Monospace
              )
              Text(
                text = "${records.size} eksekusi tersimpan • Ukuran file: $fileSizeFormatted",
                color = TextTertiary,
                fontSize = 10.sp
              )
            }
          }

          IconButton(onClick = onDismiss, modifier = Modifier.size(28.dp)) {
            Icon(Icons.Default.Close, contentDescription = "Tutup", tint = TextSecondary)
          }
        }

        // Action Buttons Row: Export JSON & Clear
        Row(
          modifier = Modifier.fillMaxWidth(),
          horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
          Button(
            onClick = {
              coroutineScope.launch {
                val json = onExportJson()
                val clipboard = context.getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
                clipboard.setPrimaryClip(ClipData.newPlainText("Terminal Logs JSON", json))
                Toast.makeText(context, "Log JSON berhasil disalin ke clipboard!", Toast.LENGTH_SHORT).show()

                // Also trigger share sheet
                try {
                  val sendIntent = Intent().apply {
                    action = Intent.ACTION_SEND
                    putExtra(Intent.EXTRA_TEXT, json)
                    type = "application/json"
                  }
                  context.startActivity(Intent.createChooser(sendIntent, "Ekspor Log Terminal JSON"))
                } catch (_: Exception) {}
              }
            },
            modifier = Modifier.weight(1f).height(34.dp),
            colors = ButtonDefaults.buttonColors(containerColor = NeonPurple.copy(alpha = 0.25f)),
            shape = RoundedCornerShape(8.dp),
            border = androidx.compose.foundation.BorderStroke(0.8.dp, NeonPurple)
          ) {
            Icon(Icons.Default.Share, contentDescription = null, tint = NeonPurple, modifier = Modifier.size(14.dp))
            Spacer(modifier = Modifier.width(6.dp))
            Text("Ekspor / Salin JSON", color = NeonPurple, fontSize = 10.sp, fontWeight = FontWeight.Bold)
          }

          OutlinedButton(
            onClick = { showClearConfirm = true },
            modifier = Modifier.height(34.dp),
            shape = RoundedCornerShape(8.dp),
            colors = ButtonDefaults.outlinedButtonColors(contentColor = NeonRed),
            border = androidx.compose.foundation.BorderStroke(0.8.dp, NeonRed.copy(alpha = 0.5f))
          ) {
            Icon(Icons.Default.DeleteSweep, contentDescription = null, tint = NeonRed, modifier = Modifier.size(14.dp))
            Spacer(modifier = Modifier.width(4.dp))
            Text("Hapus Riwayat", fontSize = 10.sp)
          }
        }

        // Search & Filter
        OutlinedTextField(
          value = searchQuery,
          onValueChange = { searchQuery = it },
          placeholder = { Text("Cari perintah atau output...", color = TextTertiary, fontSize = 11.sp) },
          leadingIcon = { Icon(Icons.Default.Search, contentDescription = null, tint = NeonPurple, modifier = Modifier.size(16.dp)) },
          trailingIcon = {
            if (searchQuery.isNotEmpty()) {
              IconButton(onClick = { searchQuery = "" }, modifier = Modifier.size(20.dp)) {
                Icon(Icons.Default.Clear, contentDescription = "Clear", tint = TextTertiary, modifier = Modifier.size(14.dp))
              }
            }
          },
          singleLine = true,
          modifier = Modifier.fillMaxWidth().height(48.dp),
          colors = OutlinedTextFieldDefaults.colors(
            focusedTextColor = TextPrimary,
            unfocusedTextColor = TextPrimary,
            focusedBorderColor = NeonPurple,
            unfocusedBorderColor = BorderGlow
          ),
          shape = RoundedCornerShape(8.dp)
        )

        // Filter chips (ALL, SUCCESS, ERROR)
        Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
          listOf("ALL" to "Semua", "SUCCESS" to "Sukses", "ERROR" to "Gagal").forEach { (key, label) ->
            val isSelected = filterStatus == key
            Surface(
              modifier = Modifier
                .clip(RoundedCornerShape(6.dp))
                .clickable { filterStatus = key },
              shape = RoundedCornerShape(6.dp),
              color = if (isSelected) NeonPurple.copy(alpha = 0.2f) else CyberSurfaceElevated,
              border = androidx.compose.foundation.BorderStroke(
                if (isSelected) 1.dp else 0.5.dp,
                if (isSelected) NeonPurple else BorderGlow
              )
            ) {
              Text(
                text = "$label (${records.count { if (key == "ALL") true else it.status.equals(key, true) }})",
                color = if (isSelected) NeonPurple else TextSecondary,
                fontSize = 9.sp,
                fontWeight = if (isSelected) FontWeight.Bold else FontWeight.Normal,
                modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp)
              )
            }
          }
        }

        HorizontalDivider(color = BorderGlow.copy(alpha = 0.5f))

        // Records List
        if (filteredRecords.isEmpty()) {
          Box(
            modifier = Modifier
              .weight(1f)
              .fillMaxWidth(),
            contentAlignment = Alignment.Center
          ) {
            Column(horizontalAlignment = Alignment.CenterHorizontally) {
              Icon(Icons.Default.CodeOff, contentDescription = null, tint = TextTertiary, modifier = Modifier.size(32.dp))
              Spacer(modifier = Modifier.height(8.dp))
              Text("Tidak ada riwayat eksekusi ditemukan", color = TextSecondary, fontSize = 11.sp)
              Text("Perintah yang dijalankan di terminal akan disimpan di sini secara otomatis.", color = TextTertiary, fontSize = 9.5.sp)
            }
          }
        } else {
          LazyColumn(
            modifier = Modifier
              .weight(1f)
              .fillMaxWidth(),
            verticalArrangement = Arrangement.spacedBy(8.dp)
          ) {
            items(filteredRecords, key = { it.id }) { record ->
              val isExpanded = expandedRecordId == record.id
              val isSuccess = record.status.equals("SUCCESS", true)

              Surface(
                modifier = Modifier
                  .fillMaxWidth()
                  .clip(RoundedCornerShape(8.dp))
                  .clickable { expandedRecordId = if (isExpanded) null else record.id },
                shape = RoundedCornerShape(8.dp),
                color = CyberSurfaceElevated,
                border = androidx.compose.foundation.BorderStroke(
                  0.5.dp,
                  if (isSuccess) LaserGreen.copy(alpha = 0.4f) else NeonRed.copy(alpha = 0.4f)
                )
              ) {
                Column(
                  modifier = Modifier
                    .fillMaxWidth()
                    .padding(10.dp),
                  verticalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                  Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                  ) {
                    Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.weight(1f)) {
                      Surface(
                        shape = RoundedCornerShape(4.dp),
                        color = if (isSuccess) LaserGreen.copy(alpha = 0.15f) else NeonRed.copy(alpha = 0.15f)
                      ) {
                        Text(
                          text = record.status,
                          color = if (isSuccess) LaserGreen else NeonRed,
                          fontSize = 8.5.sp,
                          fontWeight = FontWeight.Bold,
                          fontFamily = FontFamily.Monospace,
                          modifier = Modifier.padding(horizontal = 5.dp, vertical = 2.dp)
                        )
                      }
                      Spacer(modifier = Modifier.width(6.dp))
                      Text(
                        text = record.timestampFormatted,
                        color = TextTertiary,
                        fontSize = 9.sp,
                        fontFamily = FontFamily.Monospace
                      )
                    }

                    Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                      // Re-run button
                      IconButton(
                        onClick = {
                          onRerunCommand(record.command)
                          onDismiss()
                        },
                        modifier = Modifier.size(24.dp)
                      ) {
                        Icon(Icons.Default.PlayArrow, contentDescription = "Jalankan", tint = NeonCyan, modifier = Modifier.size(15.dp))
                      }

                      // Copy command
                      IconButton(
                        onClick = {
                          val clip = context.getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
                          clip.setPrimaryClip(ClipData.newPlainText("Command", record.command))
                          Toast.makeText(context, "Perintah disalin!", Toast.LENGTH_SHORT).show()
                        },
                        modifier = Modifier.size(24.dp)
                      ) {
                        Icon(Icons.Default.ContentCopy, contentDescription = "Salin", tint = TextSecondary, modifier = Modifier.size(14.dp))
                      }

                      Icon(
                        imageVector = if (isExpanded) Icons.Default.ExpandLess else Icons.Default.ExpandMore,
                        contentDescription = null,
                        tint = TextTertiary,
                        modifier = Modifier.size(16.dp)
                      )
                    }
                  }

                  // Command text
                  Text(
                    text = "# ${record.command}",
                    color = NeonPurple,
                    fontSize = 11.sp,
                    fontWeight = FontWeight.Bold,
                    fontFamily = FontFamily.Monospace
                  )

                  // Output preview or expanded output
                  Surface(
                    modifier = Modifier.fillMaxWidth(),
                    shape = RoundedCornerShape(6.dp),
                    color = TerminalBackground,
                    border = androidx.compose.foundation.BorderStroke(0.5.dp, BorderGlow.copy(alpha = 0.4f))
                  ) {
                    Text(
                      text = record.output.ifBlank { "[Tidak ada output teks]" },
                      color = TerminalText,
                      fontSize = 9.5.sp,
                      fontFamily = FontFamily.Monospace,
                      maxLines = if (isExpanded) 40 else 2,
                      overflow = TextOverflow.Ellipsis,
                      modifier = Modifier.padding(8.dp)
                    )
                  }
                }
              }
            }
          }
        }
      }
    }
  }

  // Clear confirmation dialog
  if (showClearConfirm) {
    AlertDialog(
      onDismissRequest = { showClearConfirm = false },
      title = { Text("Hapus Semua Riwayat JSON?", color = NeonRed, fontWeight = FontWeight.Bold) },
      text = { Text("Semua catatan riwayat terminal yang disimpan dalam file lokal JSON akan dihapus secara permanen.", color = TextPrimary) },
      confirmButton = {
        Button(
          onClick = {
            onClearHistory()
            showClearConfirm = false
          },
          colors = ButtonDefaults.buttonColors(containerColor = NeonRed)
        ) {
          Text("Ya, Hapus Semua", fontWeight = FontWeight.Bold)
        }
      },
      dismissButton = {
        OutlinedButton(onClick = { showClearConfirm = false }) {
          Text("Batal")
        }
      },
      containerColor = CyberSurface
    )
  }
}

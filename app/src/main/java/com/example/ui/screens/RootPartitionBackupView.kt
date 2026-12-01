package com.example.ui.screens

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.model.PartitionBlockInfo
import com.example.ui.components.FuturisticCard
import com.example.ui.components.FuturisticSectionHeader
import com.example.ui.theme.*
import com.example.viewmodel.MainViewModel

/**
 * Dedicated Sub-view: Partition Backup (.img dumper directly to internal storage)
 */
@Composable
fun RootPartitionBackupView(viewModel: MainViewModel) {
  val partitions by viewModel.rootPartitionBlocks.collectAsState()
  val selectedPartition by viewModel.selectedRootPartition.collectAsState()
  val isRootAvailable by viewModel.isRootAvailable.collectAsState()
  var backupDestination by remember { mutableStateOf("/sdcard/ZackBackup") }
  var searchQuery by remember { mutableStateOf("") }
  var showConfirmBackupDialog by remember { mutableStateOf(false) }

  val filteredPartitions = remember(partitions, searchQuery) {
    if (searchQuery.isBlank()) partitions
    else partitions.filter {
      it.name.contains(searchQuery, ignoreCase = true) ||
          it.blockPath.contains(searchQuery, ignoreCase = true) ||
          it.description.contains(searchQuery, ignoreCase = true)
    }
  }

  val backupControlCard: @Composable () -> Unit = {
    FuturisticCard(borderColor = NeonCyan, cornerSize = 12.dp) {
      Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Row(
          modifier = Modifier.fillMaxWidth(),
          horizontalArrangement = Arrangement.SpaceBetween,
          verticalAlignment = Alignment.CenterVertically
        ) {
          Text(
            text = "PARTITION BACKUP & DUMP",
            color = NeonCyan,
            fontSize = 12.sp,
            fontWeight = FontWeight.Bold,
            fontFamily = FontFamily.Monospace
          )
          Surface(
            shape = RoundedCornerShape(4.dp),
            color = NeonCyan.copy(alpha = 0.15f),
            border = androidx.compose.foundation.BorderStroke(0.5.dp, NeonCyan)
          ) {
            Text(
              text = "DD EXTRACTOR",
              color = NeonCyan,
              fontSize = 9.sp,
              fontWeight = FontWeight.Bold,
              fontFamily = FontFamily.Monospace,
              modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp)
            )
          }
        }

        Text(
          text = "Ekstrak partisi internal (boot, recovery, system, vendor, persist, dll) menjadi file .img langsung ke penyimpanan lokal perangkat tanpa PC.",
          color = TextSecondary,
          fontSize = 10.sp
        )

        HorizontalDivider(color = BorderGlow, modifier = Modifier.padding(vertical = 4.dp))

        // Target Folder
        Text(
          text = "DIREKTORI PENYIMPANAN BACKUP:",
          color = TextPrimary,
          fontSize = 11.sp,
          fontWeight = FontWeight.SemiBold
        )

        OutlinedTextField(
          value = backupDestination,
          onValueChange = { backupDestination = it },
          singleLine = true,
          modifier = Modifier.fillMaxWidth(),
          colors = OutlinedTextFieldDefaults.colors(
            focusedTextColor = TextPrimary,
            unfocusedTextColor = TextPrimary,
            focusedBorderColor = NeonCyan,
            unfocusedBorderColor = BorderGlow
          ),
          textStyle = androidx.compose.ui.text.TextStyle(fontSize = 11.sp, fontFamily = FontFamily.Monospace)
        )

        // Selected Partition Banner
        Surface(
          modifier = Modifier.fillMaxWidth(),
          shape = RoundedCornerShape(8.dp),
          color = CyberSurfaceElevated,
          border = androidx.compose.foundation.BorderStroke(0.5.dp, NeonPurple.copy(alpha = 0.6f))
        ) {
          Column(
            modifier = Modifier
              .fillMaxWidth()
              .padding(10.dp),
            verticalArrangement = Arrangement.spacedBy(4.dp)
          ) {
            Row(
              modifier = Modifier.fillMaxWidth(),
              horizontalArrangement = Arrangement.SpaceBetween,
              verticalAlignment = Alignment.CenterVertically
            ) {
              Text(
                text = "PARTISI TERPILIH: ${selectedPartition?.name?.uppercase() ?: "BELUM DIPILIH"}",
                color = NeonPurple,
                fontSize = 12.sp,
                fontWeight = FontWeight.Bold,
                fontFamily = FontFamily.Monospace,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.weight(1f)
              )
              if (selectedPartition != null) {
                Spacer(modifier = Modifier.width(6.dp))
                Text(
                  text = selectedPartition!!.blockPath,
                  color = TextTertiary,
                  fontSize = 9.sp,
                  fontFamily = FontFamily.Monospace,
                  maxLines = 1,
                  overflow = TextOverflow.Ellipsis
                )
              }
            }

            if (selectedPartition?.description?.isNotBlank() == true) {
              Text(
                text = selectedPartition!!.description,
                color = TextSecondary,
                fontSize = 9.sp
              )
            }
          }
        }

        // Tombol Backup Sekarang
        Button(
          onClick = { showConfirmBackupDialog = true },
          enabled = isRootAvailable && selectedPartition != null,
          shape = RoundedCornerShape(8.dp),
          colors = ButtonDefaults.buttonColors(
            containerColor = NeonCyan,
            contentColor = CyberBackground,
            disabledContainerColor = CyberSurfaceElevated
          ),
          modifier = Modifier
            .fillMaxWidth()
            .height(44.dp)
        ) {
          Icon(Icons.Default.CloudDownload, contentDescription = null, modifier = Modifier.size(16.dp))
          Spacer(modifier = Modifier.width(6.dp))
          Text(
            text = if (selectedPartition != null) "DUMP PARTISI [${selectedPartition!!.name.uppercase()}] KE .IMG" else "PILIH PARTISI DI DAFTAR",
            fontSize = 11.sp,
            fontWeight = FontWeight.Black,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis
          )
        }
      }
    }
  }

  val partitionSearchField: @Composable () -> Unit = {
    OutlinedTextField(
      value = searchQuery,
      onValueChange = { searchQuery = it },
      placeholder = { Text("Cari partisi (boot, recovery, vbmeta, super...)", color = TextTertiary, fontSize = 11.sp) },
      leadingIcon = { Icon(Icons.Default.Search, contentDescription = null, tint = NeonCyan, modifier = Modifier.size(16.dp)) },
      trailingIcon = {
        if (searchQuery.isNotEmpty()) {
          IconButton(onClick = { searchQuery = "" }) {
            Icon(Icons.Default.Close, contentDescription = null, tint = TextSecondary, modifier = Modifier.size(14.dp))
          }
        }
      },
      singleLine = true,
      modifier = Modifier.fillMaxWidth(),
      colors = OutlinedTextFieldDefaults.colors(
        focusedTextColor = TextPrimary,
        unfocusedTextColor = TextPrimary,
        focusedBorderColor = NeonCyan,
        unfocusedBorderColor = BorderGlow
      )
    )
  }

  val partitionItemRow: @Composable (PartitionBlockInfo) -> Unit = { partition ->
    val isSelected = selectedPartition?.name == partition.name
    Surface(
      modifier = Modifier
        .fillMaxWidth()
        .clickable { viewModel.selectRootPartition(partition) },
      shape = RoundedCornerShape(8.dp),
      color = if (isSelected) NeonCyan.copy(alpha = 0.15f) else CyberSurface,
      border = androidx.compose.foundation.BorderStroke(
        if (isSelected) 1.dp else 0.5.dp,
        if (isSelected) NeonCyan else BorderGlow
      )
    ) {
      Row(
        modifier = Modifier
          .fillMaxWidth()
          .padding(horizontal = 10.dp, vertical = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.SpaceBetween
      ) {
        Row(
          verticalAlignment = Alignment.CenterVertically,
          modifier = Modifier.weight(1f)
        ) {
          Icon(
            imageVector = Icons.Default.SdStorage,
            contentDescription = null,
            tint = if (isSelected) NeonCyan else TextSecondary,
            modifier = Modifier.size(16.dp)
          )
          Spacer(modifier = Modifier.width(8.dp))
          Column {
            Row(verticalAlignment = Alignment.CenterVertically) {
              Text(
                text = partition.name,
                color = if (isSelected) NeonCyan else TextPrimary,
                fontSize = 11.sp,
                fontWeight = FontWeight.Bold,
                fontFamily = FontFamily.Monospace
              )
              if (partition.isCritical) {
                Spacer(modifier = Modifier.width(6.dp))
                Text(
                  text = "SYSTEM",
                  color = LaserGreen,
                  fontSize = 8.sp,
                  fontWeight = FontWeight.Bold,
                  modifier = Modifier
                    .clip(RoundedCornerShape(3.dp))
                    .background(LaserGreen.copy(alpha = 0.2f))
                    .padding(horizontal = 4.dp, vertical = 1.dp)
                )
              }
            }
            Text(
              text = partition.blockPath,
              color = TextTertiary,
              fontSize = 9.sp,
              fontFamily = FontFamily.Monospace,
              maxLines = 1,
              overflow = TextOverflow.Ellipsis
            )
            if (partition.description.isNotBlank()) {
              Text(
                text = partition.description,
                color = TextSecondary,
                fontSize = 9.sp
              )
            }
          }
        }

        RadioButton(
          selected = isSelected,
          onClick = { viewModel.selectRootPartition(partition) },
          colors = RadioButtonDefaults.colors(selectedColor = NeonCyan, unselectedColor = TextTertiary)
        )
      }
    }
  }

  BoxWithConstraints(modifier = Modifier.fillMaxSize()) {
    val isWide = maxWidth >= 600.dp

    if (isWide) {
      Row(
        modifier = Modifier.fillMaxSize(),
        horizontalArrangement = Arrangement.spacedBy(16.dp)
      ) {
        Column(
          modifier = Modifier
            .weight(0.45f)
            .fillMaxHeight()
            .verticalScroll(rememberScrollState()),
          verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
          backupControlCard()
        }

        Column(
          modifier = Modifier
            .weight(0.55f)
            .fillMaxHeight(),
          verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
          FuturisticSectionHeader(
            title = "PILIH PARTISI UNTUK DIBACKUP",
            subtitle = "Pilih partisi dari daftar blok perangkat",
            icon = Icons.Default.SaveAlt
          )
          partitionSearchField()
          if (filteredPartitions.isEmpty()) {
            Surface(
              modifier = Modifier.fillMaxWidth(),
              shape = RoundedCornerShape(8.dp),
              color = CyberSurface
            ) {
              Box(modifier = Modifier.padding(20.dp), contentAlignment = Alignment.Center) {
                Text(
                  text = if (isRootAvailable) "Tidak ada partisi ditemukan." else "Akses root diperlukan untuk memindai blok partisi.",
                  color = TextTertiary,
                  fontSize = 11.sp
                )
              }
            }
          } else {
            LazyColumn(
              modifier = Modifier.weight(1f),
              verticalArrangement = Arrangement.spacedBy(6.dp),
              contentPadding = PaddingValues(bottom = 16.dp)
            ) {
              items(filteredPartitions) { partition ->
                partitionItemRow(partition)
              }
            }
          }
        }
      }
    } else {
      LazyColumn(
        modifier = Modifier.fillMaxSize(),
        verticalArrangement = Arrangement.spacedBy(10.dp)
      ) {
        item { backupControlCard() }

        item {
          FuturisticSectionHeader(
            title = "PILIH PARTISI UNTUK DIBACKUP",
            subtitle = "Pilih partisi dari daftar blok perangkat di bawah",
            icon = Icons.Default.SaveAlt
          )
        }

        item { partitionSearchField() }

        if (filteredPartitions.isEmpty()) {
          item {
            Surface(
              modifier = Modifier.fillMaxWidth(),
              shape = RoundedCornerShape(8.dp),
              color = CyberSurface
            ) {
              Box(modifier = Modifier.padding(20.dp), contentAlignment = Alignment.Center) {
                Text(
                  text = if (isRootAvailable) "Tidak ada partisi ditemukan." else "Akses root diperlukan untuk memindai blok partisi.",
                  color = TextTertiary,
                  fontSize = 11.sp
                )
              }
            }
          }
        } else {
          items(filteredPartitions) { partition ->
            partitionItemRow(partition)
          }
        }
      }
    }
  }

  // Dialog Konfirmasi Backup
  if (showConfirmBackupDialog && selectedPartition != null) {
    AlertDialog(
      onDismissRequest = { showConfirmBackupDialog = false },
      title = {
        Row(verticalAlignment = Alignment.CenterVertically) {
          Icon(Icons.Default.CloudDownload, contentDescription = null, tint = NeonCyan, modifier = Modifier.size(20.dp))
          Spacer(modifier = Modifier.width(8.dp))
          Text("Konfirmasi Dump Partisi", color = NeonCyan, fontSize = 14.sp, fontWeight = FontWeight.Bold)
        }
      },
      text = {
        Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
          Text("Akan mendump partisi ${selectedPartition!!.name} ke file .img:", color = TextPrimary, fontSize = 11.sp)
          Text("Blok: ${selectedPartition!!.blockPath}", color = TextSecondary, fontSize = 10.sp, fontFamily = FontFamily.Monospace)
          Text("Tujuan: $backupDestination", color = NeonCyan, fontSize = 10.sp, fontFamily = FontFamily.Monospace)
        }
      },
      confirmButton = {
        Button(
          onClick = {
            showConfirmBackupDialog = false
            selectedPartition?.let { viewModel.backupRootPartition(it) }
          },
          colors = ButtonDefaults.buttonColors(containerColor = NeonCyan)
        ) {
          Text("Mulai Dump", color = CyberBackground, fontWeight = FontWeight.Bold)
        }
      },
      dismissButton = {
        OutlinedButton(onClick = { showConfirmBackupDialog = false }) {
          Text("Batal")
        }
      },
      containerColor = CyberSurface
    )
  }
}

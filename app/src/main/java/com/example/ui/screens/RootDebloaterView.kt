package com.example.ui.screens

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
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
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.model.AppPackage
import com.example.ui.components.FuturisticCard
import com.example.ui.components.FuturisticSectionHeader
import com.example.ui.theme.*
import com.example.viewmodel.MainViewModel

/**
 * Root Mode Debloater: Full-featured package manager and bloatware remover
 * with search, filters, batch operations, clear data, and preset profiles,
 * mirroring the ADB debloater capability with direct Root Superuser privileges.
 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
fun RootDebloaterView(viewModel: MainViewModel) {
  val isRootAvailable by viewModel.isRootAvailable.collectAsState()
  val packages by viewModel.localPackages.collectAsState()
  val isRefreshing by viewModel.isRefreshingPackages.collectAsState()

  var searchQuery by remember { mutableStateOf("") }
  var filter by remember { mutableStateOf("ALL") } // ALL, SYSTEM, USER, DISABLED
  var selectedPackages by remember { mutableStateOf(setOf<String>()) }
  var showProfilesRow by remember { mutableStateOf(false) }

  // Dialog states
  var packageToUninstall by remember { mutableStateOf<AppPackage?>(null) }
  var packageToClearData by remember { mutableStateOf<AppPackage?>(null) }
  var showBatchUninstallDialog by remember { mutableStateOf(false) }
  var showBatchClearDataDialog by remember { mutableStateOf(false) }

  val profiles = viewModel.commonBloatProfiles

  // Filtered packages
  val filteredPackages = remember(packages, searchQuery, filter) {
    packages.filter { pkg ->
      val matchesSearch = searchQuery.isBlank() ||
          pkg.appName.contains(searchQuery, ignoreCase = true) ||
          pkg.packageName.contains(searchQuery, ignoreCase = true)

      val matchesFilter = when (filter) {
        "SYSTEM" -> pkg.isSystemApp
        "USER" -> !pkg.isSystemApp
        "DISABLED" -> !pkg.isEnabled
        else -> true
      }

      matchesSearch && matchesFilter
    }
  }

  val debloaterFilterCard: @Composable () -> Unit = {
    FuturisticCard(borderColor = NeonRed, cornerSize = 12.dp) {
      Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Row(
          modifier = Modifier.fillMaxWidth(),
          horizontalArrangement = Arrangement.SpaceBetween,
          verticalAlignment = Alignment.CenterVertically
        ) {
          Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.weight(1f)) {
            Icon(Icons.Default.DeleteSweep, contentDescription = null, tint = NeonRed, modifier = Modifier.size(18.dp))
            Spacer(modifier = Modifier.width(6.dp))
            Text(
              text = "ROOT APP DEBLOATER",
              color = NeonRed,
              fontSize = 12.sp,
              fontWeight = FontWeight.Bold,
              fontFamily = FontFamily.Monospace,
              maxLines = 1,
              overflow = TextOverflow.Ellipsis
            )
          }

          Surface(
            shape = RoundedCornerShape(4.dp),
            color = if (isRootAvailable) NeonGreen.copy(alpha = 0.15f) else NeonRed.copy(alpha = 0.15f),
            border = androidx.compose.foundation.BorderStroke(0.5.dp, if (isRootAvailable) NeonGreen else NeonRed)
          ) {
            Text(
              text = if (isRootAvailable) "ROOT AKTIF" else "DITOLAK",
              color = if (isRootAvailable) NeonGreen else NeonRed,
              fontSize = 9.sp,
              fontWeight = FontWeight.Bold,
              fontFamily = FontFamily.Monospace,
              modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp)
            )
          }
        }

        Text(
          text = "Kelola dan hapus aplikasi sistem/bloatware pabrikan langsung dari HP menggunakan perintah root (pm uninstall -k --user 0 & pm clear).",
          color = TextSecondary,
          fontSize = 10.sp
        )

        // Search Field
        OutlinedTextField(
          value = searchQuery,
          onValueChange = { searchQuery = it },
          placeholder = { Text("Cari nama aplikasi atau package...", color = TextTertiary, fontSize = 11.sp) },
          leadingIcon = { Icon(Icons.Default.Search, contentDescription = null, tint = NeonRed, modifier = Modifier.size(18.dp)) },
          trailingIcon = {
            if (searchQuery.isNotEmpty()) {
              IconButton(onClick = { searchQuery = "" }, modifier = Modifier.size(24.dp)) {
                Icon(Icons.Default.Clear, contentDescription = "Clear", tint = TextTertiary, modifier = Modifier.size(16.dp))
              }
            }
          },
          singleLine = true,
          modifier = Modifier.fillMaxWidth(),
          shape = RoundedCornerShape(8.dp),
          colors = OutlinedTextFieldDefaults.colors(
            focusedTextColor = TextPrimary,
            unfocusedTextColor = TextPrimary,
            focusedBorderColor = NeonRed,
            unfocusedBorderColor = BorderGlow
          )
        )

        // Filter Chips FlowRow (never clips on narrower left panels)
        FlowRow(
          modifier = Modifier.fillMaxWidth(),
          horizontalArrangement = Arrangement.spacedBy(6.dp),
          verticalArrangement = Arrangement.spacedBy(6.dp)
        ) {
          val filterOptions = listOf(
            "ALL" to "Semua",
            "SYSTEM" to "Sistem / Bloat",
            "USER" to "Aplikasi User",
            "DISABLED" to "Dinonaktifkan"
          )

          filterOptions.forEach { (key, label) ->
            val isSelected = filter == key
            Surface(
              modifier = Modifier
                .clip(RoundedCornerShape(6.dp))
                .clickable { filter = key },
              shape = RoundedCornerShape(6.dp),
              color = if (isSelected) NeonRed.copy(alpha = 0.2f) else CyberSurfaceElevated,
              border = androidx.compose.foundation.BorderStroke(
                if (isSelected) 1.dp else 0.5.dp,
                if (isSelected) NeonRed else BorderGlow
              )
            ) {
              Text(
                text = label,
                color = if (isSelected) NeonRed else TextSecondary,
                fontSize = 9.5.sp,
                fontWeight = if (isSelected) FontWeight.Bold else FontWeight.Normal,
                modifier = Modifier.padding(horizontal = 9.dp, vertical = 6.dp)
              )
            }
          }
        }
      }
    }
  }

  val presetToggleCard: @Composable () -> Unit = {
    Surface(
      modifier = Modifier
        .fillMaxWidth()
        .clip(RoundedCornerShape(8.dp))
        .clickable { showProfilesRow = !showProfilesRow },
      shape = RoundedCornerShape(8.dp),
      color = CyberSurfaceElevated,
      border = androidx.compose.foundation.BorderStroke(0.5.dp, BorderGlow)
    ) {
      Row(
        modifier = Modifier
          .fillMaxWidth()
          .padding(horizontal = 10.dp, vertical = 9.dp),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically
      ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
          Icon(Icons.Default.Category, contentDescription = null, tint = NeonYellow, modifier = Modifier.size(16.dp))
          Spacer(modifier = Modifier.width(6.dp))
          Text("PROFIL PRESET BLOATWARE", color = NeonYellow, fontSize = 10.sp, fontWeight = FontWeight.Bold)
        }
        Icon(
          imageVector = if (showProfilesRow) Icons.Default.ExpandLess else Icons.Default.ExpandMore,
          contentDescription = null,
          tint = TextTertiary,
          modifier = Modifier.size(18.dp)
        )
      }
    }
  }

  val batchActionBar: @Composable () -> Unit = {
    Surface(
      modifier = Modifier.fillMaxWidth(),
      shape = RoundedCornerShape(8.dp),
      color = NeonRed.copy(alpha = 0.12f),
      border = androidx.compose.foundation.BorderStroke(1.dp, NeonRed)
    ) {
      Row(
        modifier = Modifier
          .fillMaxWidth()
          .padding(horizontal = 10.dp, vertical = 8.dp),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically
      ) {
        Column {
          Text(
            text = "${selectedPackages.size} DIPILIH",
            color = NeonRed,
            fontSize = 11.sp,
            fontWeight = FontWeight.Bold,
            fontFamily = FontFamily.Monospace
          )
          Text("Aksi massal paket", color = TextTertiary, fontSize = 8.5.sp)
        }

        Row(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalAlignment = Alignment.CenterVertically) {
          OutlinedButton(
            onClick = { showBatchClearDataDialog = true },
            shape = RoundedCornerShape(6.dp),
            modifier = Modifier.height(32.dp),
            contentPadding = PaddingValues(horizontal = 10.dp, vertical = 0.dp),
            colors = ButtonDefaults.outlinedButtonColors(contentColor = NeonYellow),
            border = androidx.compose.foundation.BorderStroke(0.5.dp, NeonYellow)
          ) {
            Text("Hapus Data", fontSize = 9.5.sp)
          }

          Button(
            onClick = { showBatchUninstallDialog = true },
            shape = RoundedCornerShape(6.dp),
            modifier = Modifier.height(32.dp),
            contentPadding = PaddingValues(horizontal = 10.dp, vertical = 0.dp),
            colors = ButtonDefaults.buttonColors(containerColor = NeonRed)
          ) {
            Text("Uninstall (${selectedPackages.size})", fontSize = 9.5.sp, fontWeight = FontWeight.Bold)
          }

          IconButton(onClick = { selectedPackages = emptySet() }, modifier = Modifier.size(28.dp)) {
            Icon(Icons.Default.Close, contentDescription = "Batal", tint = TextSecondary, modifier = Modifier.size(16.dp))
          }
        }
      }
    }
  }

  val packageListHeader: @Composable () -> Unit = {
    Row(
      modifier = Modifier
        .fillMaxWidth()
        .padding(horizontal = 4.dp, vertical = 2.dp),
      horizontalArrangement = Arrangement.SpaceBetween,
      verticalAlignment = Alignment.CenterVertically
    ) {
      Row(verticalAlignment = Alignment.CenterVertically) {
        Text(
          text = "DAFTAR APLIKASI (${filteredPackages.size} dari ${packages.size})",
          color = TextSecondary,
          fontSize = 10.sp,
          fontWeight = FontWeight.Bold,
          fontFamily = FontFamily.Monospace
        )
        if (isRefreshing) {
          Spacer(modifier = Modifier.width(6.dp))
          CircularProgressIndicator(color = NeonCyan, modifier = Modifier.size(12.dp), strokeWidth = 1.5.dp)
        }
      }

      Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
        TextButton(
          onClick = {
            selectedPackages = if (selectedPackages.size == filteredPackages.size) {
              emptySet()
            } else {
              filteredPackages.map { it.packageName }.toSet()
            }
          },
          contentPadding = PaddingValues(horizontal = 6.dp, vertical = 0.dp),
          modifier = Modifier.height(28.dp)
        ) {
          Text(
            text = if (selectedPackages.size == filteredPackages.size && filteredPackages.isNotEmpty()) "Batal Pilih" else "Pilih Semua",
            fontSize = 9.5.sp,
            color = NeonCyan
          )
        }

        IconButton(
          onClick = { viewModel.refreshLocalPackages() },
          modifier = Modifier.size(28.dp)
        ) {
          Icon(Icons.Default.Refresh, contentDescription = "Refresh", tint = NeonCyan, modifier = Modifier.size(16.dp))
        }
      }
    }
  }

  val packageItemRow: @Composable (AppPackage) -> Unit = { pkg ->
    val isChecked = selectedPackages.contains(pkg.packageName)

    Surface(
      modifier = Modifier
        .fillMaxWidth()
        .clip(RoundedCornerShape(8.dp)),
      shape = RoundedCornerShape(8.dp),
      color = if (isChecked) NeonRed.copy(alpha = 0.12f) else CyberSurface,
      border = androidx.compose.foundation.BorderStroke(
        if (isChecked) 1.dp else 0.5.dp,
        if (isChecked) NeonRed else BorderGlow
      )
    ) {
      Row(
        modifier = Modifier
          .fillMaxWidth()
          .padding(horizontal = 8.dp, vertical = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.SpaceBetween
      ) {
        Row(
          verticalAlignment = Alignment.CenterVertically,
          modifier = Modifier.weight(1f)
        ) {
          Checkbox(
            checked = isChecked,
            onCheckedChange = { checked ->
              selectedPackages = if (checked) {
                selectedPackages + pkg.packageName
              } else {
                selectedPackages - pkg.packageName
              }
            },
            colors = CheckboxDefaults.colors(checkedColor = NeonRed, uncheckedColor = TextTertiary),
            modifier = Modifier.size(24.dp)
          )

          Spacer(modifier = Modifier.width(8.dp))

          Column {
            Row(verticalAlignment = Alignment.CenterVertically) {
              Text(
                text = pkg.appName,
                color = if (isChecked) NeonRed else TextPrimary,
                fontSize = 11.sp,
                fontWeight = FontWeight.Bold,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
              )
              Spacer(modifier = Modifier.width(6.dp))
              Surface(
                shape = RoundedCornerShape(3.dp),
                color = if (pkg.isSystemApp) NeonRed.copy(alpha = 0.15f) else NeonCyan.copy(alpha = 0.15f)
              ) {
                Text(
                  text = if (pkg.isSystemApp) "SISTEM" else "USER",
                  color = if (pkg.isSystemApp) NeonRed else NeonCyan,
                  fontSize = 7.5.sp,
                  fontWeight = FontWeight.Bold,
                  fontFamily = FontFamily.Monospace,
                  modifier = Modifier.padding(horizontal = 4.dp, vertical = 1.dp)
                )
              }

              if (!pkg.isEnabled) {
                Spacer(modifier = Modifier.width(4.dp))
                Surface(
                  shape = RoundedCornerShape(3.dp),
                  color = NeonYellow.copy(alpha = 0.15f)
                ) {
                  Text(
                    text = "NONAKTIF",
                    color = NeonYellow,
                    fontSize = 7.5.sp,
                    fontWeight = FontWeight.Bold,
                    fontFamily = FontFamily.Monospace,
                    modifier = Modifier.padding(horizontal = 4.dp, vertical = 1.dp)
                  )
                }
              }
            }

            Text(
              text = pkg.packageName,
              color = TextTertiary,
              fontSize = 8.5.sp,
              fontFamily = FontFamily.Monospace,
              maxLines = 1,
              overflow = TextOverflow.Ellipsis
            )
          }
        }

        Row(
          verticalAlignment = Alignment.CenterVertically,
          horizontalArrangement = Arrangement.spacedBy(4.dp)
        ) {
          Switch(
            checked = pkg.isEnabled,
            onCheckedChange = { viewModel.togglePackageEnabled(pkg, it) },
            modifier = Modifier.height(20.dp),
            colors = SwitchDefaults.colors(
              checkedThumbColor = LaserGreen,
              checkedTrackColor = LaserGreen.copy(alpha = 0.3f),
              uncheckedThumbColor = TextTertiary,
              uncheckedTrackColor = CyberSurfaceElevated
            )
          )

          IconButton(
            onClick = { packageToClearData = pkg },
            modifier = Modifier.size(28.dp)
          ) {
            Icon(Icons.Default.CleaningServices, contentDescription = "Clear Data", tint = NeonYellow, modifier = Modifier.size(15.dp))
          }

          IconButton(
            onClick = { packageToUninstall = pkg },
            modifier = Modifier.size(28.dp)
          ) {
            Icon(Icons.Default.DeleteOutline, contentDescription = "Uninstall", tint = NeonRed, modifier = Modifier.size(16.dp))
          }
        }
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
        // Left Control Sidebar
        Column(
          modifier = Modifier
            .weight(0.38f)
            .fillMaxHeight()
            .verticalScroll(rememberScrollState()),
          verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
          debloaterFilterCard()
          presetToggleCard()
          if (showProfilesRow) {
            Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
              profiles.forEach { profile ->
                Surface(
                  modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(8.dp))
                    .clickable {
                      val newSet = selectedPackages.toMutableSet()
                      profile.packages.forEach { newSet.add(it.packageName) }
                      selectedPackages = newSet
                    },
                  shape = RoundedCornerShape(8.dp),
                  color = CyberSurfaceElevated,
                  border = androidx.compose.foundation.BorderStroke(0.5.dp, NeonYellow.copy(alpha = 0.5f))
                ) {
                  Row(
                    modifier = Modifier
                      .fillMaxWidth()
                      .padding(horizontal = 10.dp, vertical = 8.dp),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                  ) {
                    Text(
                      text = "+ Preset ${profile.id}",
                      color = NeonYellow,
                      fontSize = 10.sp,
                      fontWeight = FontWeight.Bold,
                      fontFamily = FontFamily.Monospace
                    )
                    Text(
                      text = "${profile.packages.size} paket",
                      color = TextTertiary,
                      fontSize = 9.sp
                    )
                  }
                }
              }
            }
          }
        }

        // Right Package List Pane
        Column(
          modifier = Modifier
            .weight(0.62f)
            .fillMaxHeight(),
          verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
          if (selectedPackages.isNotEmpty()) {
            batchActionBar()
          }
          packageListHeader()
          if (filteredPackages.isEmpty()) {
            Box(
              modifier = Modifier
                .fillMaxWidth()
                .weight(1f),
              contentAlignment = Alignment.Center
            ) {
              Column(horizontalAlignment = Alignment.CenterHorizontally) {
                Icon(Icons.Default.SearchOff, contentDescription = null, tint = TextTertiary, modifier = Modifier.size(32.dp))
                Spacer(modifier = Modifier.height(8.dp))
                Text("Tidak ada aplikasi yang cocok", color = TextSecondary, fontSize = 11.sp)
              }
            }
          } else {
            LazyColumn(
              modifier = Modifier.weight(1f),
              verticalArrangement = Arrangement.spacedBy(6.dp),
              contentPadding = PaddingValues(bottom = 16.dp)
            ) {
              items(filteredPackages, key = { it.packageName }) { pkg ->
                packageItemRow(pkg)
              }
            }
          }
        }
      }
    } else {
      LazyColumn(
        modifier = Modifier.fillMaxSize(),
        verticalArrangement = Arrangement.spacedBy(8.dp)
      ) {
        item { debloaterFilterCard() }
        item { presetToggleCard() }

        if (showProfilesRow) {
          item {
            LazyRow(
              horizontalArrangement = Arrangement.spacedBy(6.dp),
              modifier = Modifier.fillMaxWidth()
            ) {
              items(profiles) { profile ->
                Surface(
                  modifier = Modifier
                    .clip(RoundedCornerShape(8.dp))
                    .clickable {
                      val newSet = selectedPackages.toMutableSet()
                      profile.packages.forEach { newSet.add(it.packageName) }
                      selectedPackages = newSet
                    },
                  shape = RoundedCornerShape(8.dp),
                  color = CyberSurfaceElevated,
                  border = androidx.compose.foundation.BorderStroke(0.5.dp, NeonYellow.copy(alpha = 0.5f))
                ) {
                  Column(modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp)) {
                    Text(
                      text = "+ Pilih Preset ${profile.id}",
                      color = NeonYellow,
                      fontSize = 9.5.sp,
                      fontWeight = FontWeight.Bold,
                      fontFamily = FontFamily.Monospace
                    )
                    Text(
                      text = "${profile.packages.size} paket bloatware",
                      color = TextTertiary,
                      fontSize = 8.5.sp
                    )
                  }
                }
              }
            }
          }
        }

        if (selectedPackages.isNotEmpty()) {
          item { batchActionBar() }
        }

        item { packageListHeader() }

        if (filteredPackages.isEmpty()) {
          item {
            Box(
              modifier = Modifier
                .fillMaxWidth()
                .padding(32.dp),
              contentAlignment = Alignment.Center
            ) {
              Column(horizontalAlignment = Alignment.CenterHorizontally) {
                Icon(Icons.Default.SearchOff, contentDescription = null, tint = TextTertiary, modifier = Modifier.size(32.dp))
                Spacer(modifier = Modifier.height(8.dp))
                Text("Tidak ada aplikasi yang cocok", color = TextSecondary, fontSize = 11.sp)
              }
            }
          }
        }

        items(filteredPackages, key = { it.packageName }) { pkg ->
          packageItemRow(pkg)
        }
      }
    }
  }

  // Confirmation Dialog: Single Uninstall
  packageToUninstall?.let { pkg ->
    AlertDialog(
      onDismissRequest = { packageToUninstall = null },
      containerColor = CyberSurface,
      shape = RoundedCornerShape(14.dp),
      title = {
        Row(verticalAlignment = Alignment.CenterVertically) {
          Icon(Icons.Default.DeleteForever, contentDescription = null, tint = NeonRed, modifier = Modifier.size(20.dp))
          Spacer(modifier = Modifier.width(8.dp))
          Text("Debloat Aplikasi?", color = NeonRed, fontWeight = FontWeight.Bold, fontSize = 14.sp)
        }
      },
      text = {
        Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
          Text(
            text = "Aplikasi ${pkg.appName} (${pkg.packageName}) akan di-uninstall langsung dari sistem menggunakan perintah root (pm uninstall -k --user 0).",
            color = TextPrimary,
            fontSize = 11.sp
          )
          Text(
            text = "Dapat dipulihkan kapan saja dengan: cmd package install-existing ${pkg.packageName}",
            color = TextSecondary,
            fontSize = 9.5.sp
          )
        }
      },
      confirmButton = {
        Button(
          onClick = {
            viewModel.debloatPackage(pkg)
            selectedPackages = selectedPackages - pkg.packageName
            packageToUninstall = null
          },
          colors = ButtonDefaults.buttonColors(containerColor = NeonRed)
        ) {
          Text("Ya, Uninstall Sekarang", fontWeight = FontWeight.Bold)
        }
      },
      dismissButton = {
        OutlinedButton(onClick = { packageToUninstall = null }) {
          Text("Batal")
        }
      }
    )
  }

  // Confirmation Dialog: Single Clear Data
  packageToClearData?.let { pkg ->
    AlertDialog(
      onDismissRequest = { packageToClearData = null },
      containerColor = CyberSurface,
      shape = RoundedCornerShape(14.dp),
      title = {
        Row(verticalAlignment = Alignment.CenterVertically) {
          Icon(Icons.Default.CleaningServices, contentDescription = null, tint = NeonYellow, modifier = Modifier.size(20.dp))
          Spacer(modifier = Modifier.width(8.dp))
          Text("Hapus Data Aplikasi?", color = NeonYellow, fontWeight = FontWeight.Bold, fontSize = 14.sp)
        }
      },
      text = {
        Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
          Text(
            text = "Seluruh cache, data lokal, akun, dan preferensi aplikasi ${pkg.appName} (${pkg.packageName}) akan dibersihkan (pm clear).",
            color = TextPrimary,
            fontSize = 11.sp
          )
        }
      },
      confirmButton = {
        Button(
          onClick = {
            viewModel.clearAppData(pkg)
            packageToClearData = null
          },
          colors = ButtonDefaults.buttonColors(containerColor = NeonYellowDark)
        ) {
          Text("Ya, Hapus Data", fontWeight = FontWeight.Bold, color = Color.Black)
        }
      },
      dismissButton = {
        OutlinedButton(onClick = { packageToClearData = null }) {
          Text("Batal")
        }
      }
    )
  }

  // Confirmation Dialog: Batch Uninstall
  if (showBatchUninstallDialog) {
    AlertDialog(
      onDismissRequest = { showBatchUninstallDialog = false },
      containerColor = CyberSurface,
      shape = RoundedCornerShape(14.dp),
      title = {
        Row(verticalAlignment = Alignment.CenterVertically) {
          Icon(Icons.Default.DeleteSweep, contentDescription = null, tint = NeonRed, modifier = Modifier.size(20.dp))
          Spacer(modifier = Modifier.width(8.dp))
          Text("Batch Uninstall ${selectedPackages.size} Paket?", color = NeonRed, fontWeight = FontWeight.Bold, fontSize = 14.sp)
        }
      },
      text = {
        Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
          Text(
            text = "${selectedPackages.size} aplikasi yang dipilih akan di-uninstall secara berurutan menggunakan perintah root.",
            color = TextPrimary,
            fontSize = 11.sp
          )
        }
      },
      confirmButton = {
        Button(
          onClick = {
            viewModel.batchUninstallPackages(selectedPackages) {
              selectedPackages = emptySet()
            }
            showBatchUninstallDialog = false
          },
          colors = ButtonDefaults.buttonColors(containerColor = NeonRed)
        ) {
          Text("Ya, Uninstall Semua", fontWeight = FontWeight.Bold)
        }
      },
      dismissButton = {
        OutlinedButton(onClick = { showBatchUninstallDialog = false }) {
          Text("Batal")
        }
      }
    )
  }

  // Confirmation Dialog: Batch Clear Data
  if (showBatchClearDataDialog) {
    AlertDialog(
      onDismissRequest = { showBatchClearDataDialog = false },
      containerColor = CyberSurface,
      shape = RoundedCornerShape(14.dp),
      title = {
        Row(verticalAlignment = Alignment.CenterVertically) {
          Icon(Icons.Default.CleaningServices, contentDescription = null, tint = NeonYellow, modifier = Modifier.size(20.dp))
          Spacer(modifier = Modifier.width(8.dp))
          Text("Batch Hapus Data ${selectedPackages.size} Aplikasi?", color = NeonYellow, fontWeight = FontWeight.Bold, fontSize = 14.sp)
        }
      },
      text = {
        Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
          Text(
            text = "Seluruh cache dan penyimpanan lokal untuk ${selectedPackages.size} aplikasi yang dipilih akan dibersihkan (pm clear).",
            color = TextPrimary,
            fontSize = 11.sp
          )
        }
      },
      confirmButton = {
        Button(
          onClick = {
            viewModel.batchClearDataPackages(selectedPackages) {
              selectedPackages = emptySet()
            }
            showBatchClearDataDialog = false
          },
          colors = ButtonDefaults.buttonColors(containerColor = NeonYellowDark)
        ) {
          Text("Ya, Bersihkan Data", fontWeight = FontWeight.Bold, color = Color.Black)
        }
      },
      dismissButton = {
        OutlinedButton(onClick = { showBatchClearDataDialog = false }) {
          Text("Batal")
        }
      }
    )
  }
}

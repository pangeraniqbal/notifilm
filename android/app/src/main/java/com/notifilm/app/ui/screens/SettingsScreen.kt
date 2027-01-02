package com.notifilm.app.ui.screens

import android.Manifest
import android.content.Intent
import android.os.Build
import android.provider.Settings
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.RadioButton
import androidx.compose.material3.RadioButtonDefaults
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.LifecycleResumeEffect
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import com.notifilm.app.BuildConfig
import com.notifilm.app.R
import com.notifilm.app.domain.model.NotificationPreferenceMode
import com.notifilm.app.ui.components.NotifilmCard
import com.notifilm.app.ui.components.NotifilmFilterChip
import com.notifilm.app.ui.components.NotifilmPrimaryButton
import com.notifilm.app.ui.components.NotifilmSecondaryButton
import com.notifilm.app.ui.components.ReadyStatusLine
import com.notifilm.app.ui.theme.NotifilmColors
import com.notifilm.app.ui.theme.NotifilmRadius
import com.notifilm.app.ui.viewmodel.SettingsViewModel
import com.notifilm.app.ui.viewmodel.rememberAppContainer
import com.notifilm.app.ui.viewmodel.viewModelFactory
import com.notifilm.app.worker.NotifilmNotificationHelper
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

private val SyncIntervalOptions = listOf(3, 6, 12, 24)

@Composable
fun SettingsScreen(
    onBack: () -> Unit,
    onShowMessage: (String) -> Unit,
    modifier: Modifier = Modifier,
) {
    val container = rememberAppContainer()
    val vm: SettingsViewModel = viewModel(
        factory = viewModelFactory {
            SettingsViewModel(
                preferencesRepository = container.preferencesRepository,
                repository = container.repository,
            )
        },
    )
    val prefs by vm.preferences.collectAsStateWithLifecycle()
    val context = LocalContext.current
    val scope = rememberCoroutineScope()

    var tmdbInput by remember { mutableStateOf("") }
    var notificationsEnabled by remember {
        mutableStateOf(NotifilmNotificationHelper.canPostNotifications(context))
    }
    var permissionRequestedOnce by remember { mutableStateOf(false) }

    LifecycleResumeEffect(Unit) {
        notificationsEnabled = NotifilmNotificationHelper.canPostNotifications(context)
        onPauseOrDispose {}
    }

    val notificationPermissionLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.RequestPermission(),
    ) { granted ->
        permissionRequestedOnce = true
        notificationsEnabled = granted || NotifilmNotificationHelper.canPostNotifications(context)
        if (notificationsEnabled) {
            onShowMessage("Notifikasi Notifilm aktif")
        } else {
            onShowMessage("Izin notifikasi belum aktif — ketuk lagi untuk buka Pengaturan")
        }
    }
    LaunchedEffect(prefs.customTmdbApiKey) {
        if (tmdbInput.isEmpty() && prefs.customTmdbApiKey.isNotEmpty()) {
            tmdbInput = prefs.customTmdbApiKey
        }
    }

    val exportLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.CreateDocument("application/json"),
    ) { uri ->
        if (uri == null) return@rememberLauncherForActivityResult
        vm.exportBackup { json ->
            scope.launch {
                val result = withContext(Dispatchers.IO) {
                    runCatching {
                        context.contentResolver.openOutputStream(uri)?.use { out ->
                            out.write(json.toByteArray(Charsets.UTF_8))
                        } ?: error("Tidak bisa menulis file")
                    }
                }
                if (result.isSuccess) {
                    onShowMessage("Cadangan koleksi berhasil disimpan")
                } else {
                    onShowMessage("Gagal menyimpan cadangan")
                }
            }
        }
    }

    val importLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.OpenDocument(),
    ) { uri ->
        if (uri == null) return@rememberLauncherForActivityResult
        scope.launch {
            val raw = withContext(Dispatchers.IO) {
                runCatching {
                    context.contentResolver.openInputStream(uri)?.bufferedReader(Charsets.UTF_8)?.use { it.readText() }
                }.getOrNull()
            }
            if (raw.isNullOrBlank()) {
                onShowMessage("File cadangan tidak bisa dibaca")
                return@launch
            }
            vm.importBackup(raw) { importResult ->
                importResult.onSuccess { count ->
                    onShowMessage("$count judul berhasil dipulihkan")
                }.onFailure { err ->
                    onShowMessage(err.message ?: "Format cadangan tidak valid")
                }
            }
        }
    }

    LazyColumn(
        modifier = modifier
            .fillMaxSize()
            .statusBarsPadding()
            .navigationBarsPadding(),
        contentPadding = PaddingValues(
            start = 20.dp,
            end = 20.dp,
            top = 10.dp,
            bottom = 36.dp,
        ),
        verticalArrangement = Arrangement.spacedBy(14.dp),
    ) {
        item {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                modifier = Modifier.fillMaxWidth(),
            ) {
                IconButton(onClick = onBack) {
                    Icon(
                        imageVector = Icons.AutoMirrored.Rounded.ArrowBack,
                        contentDescription = stringResource(R.string.action_back),
                        tint = NotifilmColors.TextPrimary,
                    )
                }
                Text(
                    text = stringResource(R.string.action_settings),
                    style = MaterialTheme.typography.headlineMedium,
                    color = NotifilmColors.TextPrimary,
                )
            }
        }

        // Notification status & sample test
        item {
            NotifilmCard {
                Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    Text(
                        text = "Status Notifikasi",
                        style = MaterialTheme.typography.titleSmall,
                        color = NotifilmColors.TextPrimary,
                    )
                    if (notificationsEnabled) {
                        ReadyStatusLine(text = "Notifikasi rilis aktif di perangkat ini")
                        NotifilmSecondaryButton(
                            text = "Kirim contoh notifikasi",
                            onClick = {
                                scope.launch {
                                    val sent = NotifilmNotificationHelper.showSampleTestNotification(context)
                                    onShowMessage(
                                        if (sent) "Contoh notifikasi dikirim" else "Aktifkan izin notifikasi terlebih dahulu",
                                    )
                                }
                            },
                        )
                    } else {
                        Text(
                            text = "Aktifkan agar Notifilm bisa mengabari begitu lanjutan rilis.",
                            style = MaterialTheme.typography.bodySmall,
                            color = NotifilmColors.TextSecondary,
                        )
                        NotifilmPrimaryButton(
                            text = "Aktifkan notifikasi",
                            onClick = {
                                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU && !permissionRequestedOnce) {
                                    notificationPermissionLauncher.launch(Manifest.permission.POST_NOTIFICATIONS)
                                } else {
                                    val intent = Intent(Settings.ACTION_APP_NOTIFICATION_SETTINGS).apply {
                                        putExtra(Settings.EXTRA_APP_PACKAGE, context.packageName)
                                    }
                                    runCatching { context.startActivity(intent) }
                                }
                            },
                        )
                    }
                }
            }
        }

        // Notification readiness preference
        item {
            NotifilmCard {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text(
                        text = "Kapan serial dianggap siap?",
                        style = MaterialTheme.typography.titleSmall,
                        color = NotifilmColors.TextPrimary,
                    )
                    NotificationModeOption(
                        label = "Saat 1 season lengkap",
                        selected = prefs.notificationMode == NotificationPreferenceMode.WHEN_SEASON_COMPLETE,
                        onClick = { vm.setNotificationMode(NotificationPreferenceMode.WHEN_SEASON_COMPLETE) },
                    )
                    NotificationModeOption(
                        label = "Saat episode 1 mulai tayang",
                        selected = prefs.notificationMode == NotificationPreferenceMode.WHEN_FIRST_EPISODE_AIRS,
                        onClick = { vm.setNotificationMode(NotificationPreferenceMode.WHEN_FIRST_EPISODE_AIRS) },
                    )
                    NotificationModeOption(
                        label = "Setiap episode baru",
                        selected = prefs.notificationMode == NotificationPreferenceMode.EVERY_NEW_EPISODE,
                        onClick = { vm.setNotificationMode(NotificationPreferenceMode.EVERY_NEW_EPISODE) },
                    )
                }
            }
        }

        // Extra alert switches
        item {
            NotifilmCard {
                Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    SettingsToggleRow(
                        title = "Kabar sekuel baru diumumkan",
                        checked = prefs.notifyOnSequelAnnounced,
                        onCheckedChange = vm::setNotifyOnSequelAnnounced,
                    )
                    SettingsToggleRow(
                        title = "Pengingat H-1 sebelum rilis",
                        checked = prefs.notifyDayBefore,
                        onCheckedChange = vm::setNotifyDayBefore,
                    )
                }
            }
        }

        // Sync cadence
        item {
            NotifilmCard {
                Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    Text(
                        text = "Cek rilis otomatis setiap",
                        style = MaterialTheme.typography.titleSmall,
                        color = NotifilmColors.TextPrimary,
                    )
                    LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        items(SyncIntervalOptions) { hours ->
                            NotifilmFilterChip(
                                label = "$hours jam",
                                selected = prefs.syncIntervalHours == hours,
                                onClick = { vm.setSyncIntervalHours(context, hours) },
                            )
                        }
                    }
                }
            }
        }

        // Multi-source status + Optional TMDB key
        item {
            val tmdbActive = vm.hasBuiltInTmdbKey || prefs.customTmdbApiKey.isNotBlank()
            NotifilmCard {
                Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    Text(
                        text = "Sumber Data Multi-Source",
                        style = MaterialTheme.typography.titleSmall,
                        color = NotifilmColors.TextPrimary,
                    )
                    ReadyStatusLine(
                        text = "AniList · MyAnimeList · Kitsu · IMDb · TVMaze · Cinemeta · Wikidata",
                        maxLines = 3,
                    )
                    Text(
                        text = if (tmdbActive) {
                            "TMDB tambahan: Aktif"
                        } else {
                            "TMDB API Key (opsional — tanpa key aplikasi tetap bekerja penuh)"
                        },
                        style = MaterialTheme.typography.bodySmall,
                        color = NotifilmColors.TextSecondary,
                    )
                    BasicTextField(
                        value = tmdbInput,
                        onValueChange = { tmdbInput = it },
                        singleLine = true,
                        textStyle = MaterialTheme.typography.bodyMedium.copy(
                            color = NotifilmColors.TextPrimary,
                        ),
                        cursorBrush = SolidColor(NotifilmColors.Primary),
                        decorationBox = { inner ->
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .height(48.dp)
                                    .clip(RoundedCornerShape(NotifilmRadius.Small))
                                    .background(NotifilmColors.SurfaceElevated)
                                    .padding(horizontal = 14.dp),
                            ) {
                                if (tmdbInput.isEmpty()) {
                                    Text(
                                        text = "Tempel TMDB API Key (opsional)…",
                                        style = MaterialTheme.typography.bodyMedium,
                                        color = NotifilmColors.TextMuted,
                                    )
                                }
                                inner()
                            }
                        },
                    )
                    NotifilmSecondaryButton(
                        text = "Simpan TMDB Key",
                        onClick = {
                            vm.saveCustomTmdbApiKey(tmdbInput) {
                                onShowMessage(
                                    if (tmdbInput.isBlank()) "TMDB Key dikosongkan" else "TMDB Key disimpan",
                                )
                            }
                        },
                    )
                }
            }
        }

        // Offline Backup & Restore
        item {
            NotifilmCard {
                Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    Text(
                        text = "Cadangan Koleksi",
                        style = MaterialTheme.typography.titleSmall,
                        color = NotifilmColors.TextPrimary,
                    )
                    Text(
                        text = "Simpan atau pulihkan daftar tontonanmu tanpa perlu akun.",
                        style = MaterialTheme.typography.bodySmall,
                        color = NotifilmColors.TextSecondary,
                    )
                    NotifilmPrimaryButton(
                        text = "Ekspor cadangan (.json)",
                        onClick = { exportLauncher.launch("notifilm-backup.json") },
                    )
                    NotifilmSecondaryButton(
                        text = "Impor cadangan (.json)",
                        onClick = { importLauncher.launch(arrayOf("application/json", "*/*")) },
                    )
                }
            }
        }

        item {
            NotifilmCard {
                Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    Text(
                        text = stringResource(R.string.app_name),
                        style = MaterialTheme.typography.titleSmall,
                        color = NotifilmColors.TextPrimary,
                    )
                    Text(
                        text = "Versi ${BuildConfig.VERSION_NAME}",
                        style = MaterialTheme.typography.bodyMedium,
                        color = NotifilmColors.TextSecondary,
                    )
                }
            }
        }
    }
}

@Composable
private fun NotificationModeOption(
    label: String,
    selected: Boolean,
    onClick: () -> Unit,
) {
    Row(
        verticalAlignment = Alignment.CenterVertically,
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(NotifilmRadius.Small))
            .clickable(onClick = onClick)
            .padding(vertical = 2.dp),
    ) {
        RadioButton(
            selected = selected,
            onClick = onClick,
            colors = RadioButtonDefaults.colors(
                selectedColor = NotifilmColors.Primary,
                unselectedColor = NotifilmColors.TextSecondary,
            ),
        )
        Text(
            text = label,
            style = MaterialTheme.typography.bodyMedium,
            color = NotifilmColors.TextPrimary,
        )
    }
}

@Composable
private fun SettingsToggleRow(
    title: String,
    checked: Boolean,
    onCheckedChange: (Boolean) -> Unit,
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clickable { onCheckedChange(!checked) },
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.SpaceBetween,
    ) {
        Text(
            text = title,
            style = MaterialTheme.typography.bodyMedium,
            color = NotifilmColors.TextPrimary,
            modifier = Modifier.weight(1f),
        )
        Spacer(modifier = Modifier.width(12.dp))
        Switch(
            checked = checked,
            onCheckedChange = onCheckedChange,
            colors = SwitchDefaults.colors(
                checkedThumbColor = NotifilmColors.OnPrimary,
                checkedTrackColor = NotifilmColors.Primary,
                uncheckedThumbColor = NotifilmColors.TextSecondary,
                uncheckedTrackColor = NotifilmColors.SurfaceElevated,
            ),
        )
    }
}

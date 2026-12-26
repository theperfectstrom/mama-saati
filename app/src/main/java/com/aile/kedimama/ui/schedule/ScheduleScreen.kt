package com.aile.kedimama.ui.schedule

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FloatingActionButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TimePicker
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.rememberTimePickerState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalLifecycleOwner
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.aile.kedimama.core.TimeFormat
import com.aile.kedimama.data.model.FeedingSchedule
import com.aile.kedimama.ui.theme.StatusUnsynced

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ScheduleScreen(
    onBack: () -> Unit,
    viewModel: ScheduleViewModel = hiltViewModel(),
) {
    val state by viewModel.uiState.collectAsStateWithLifecycle()
    val snackbarHost = remember { SnackbarHostState() }
    var showAddDialog by remember { mutableStateOf(false) }
    var editing by remember { mutableStateOf<FeedingSchedule?>(null) }

    LaunchedEffect(state.snackbar) {
        state.snackbar?.let {
            snackbarHost.showSnackbar(it)
            viewModel.onSnackbarShown()
        }
    }
    LaunchedEffect(state.error) {
        state.error?.let {
            snackbarHost.showSnackbar(it)
            viewModel.clearError()
        }
    }

    // Uygulama ön plana döndüğünde kesin alarm izni durumunu tazele.
    val lifecycleOwner = LocalLifecycleOwner.current
    DisposableEffect(lifecycleOwner) {
        val observer = LifecycleEventObserver { _, event ->
            if (event == Lifecycle.Event.ON_RESUME) {
                viewModel.refreshExactAlarmGranted()
            }
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose { lifecycleOwner.lifecycle.removeObserver(observer) }
    }

    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text("Mama Saatleri") },
                navigationIcon = {
                    IconButton(onClick = onBack) {
                        Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "Geri")
                    }
                },
            )
        },
        snackbarHost = { SnackbarHost(snackbarHost) },
        floatingActionButton = {
            FloatingActionButton(onClick = { showAddDialog = true }) {
                Icon(Icons.Filled.Add, contentDescription = "Mama saati ekle")
            }
        },
    ) { padding ->
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(padding),
        ) {
            if (!state.exactAlarmGranted) {
                ExactAlarmCard(
                    onClick = viewModel::openExactAlarmSettings,
                    modifier = Modifier.padding(16.dp),
                )
            }

            if (state.loading) {
                Text("Yükleniyor…", modifier = Modifier.padding(32.dp))
                return@Column
            }
            if (state.familyId == null) {
                Text("Aile bulunamadı.", modifier = Modifier.padding(16.dp))
                return@Column
            }

            LazyColumn(
                contentPadding = androidx.compose.foundation.layout.PaddingValues(16.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                item {
                    Text(
                        "Her gün tekrar eden mama saatleri. Yeni saat eklendiğinde öğünler otomatik oluşturulur.",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
                if (state.schedules.isEmpty()) {
                    item {
                        Text(
                            "Henüz mama saati yok. Sağ alttaki + ile ekleyin.",
                            style = MaterialTheme.typography.bodyMedium,
                            modifier = Modifier.padding(8.dp),
                        )
                    }
                }
                items(state.schedules, key = { it.id }) { schedule ->
                    ScheduleRow(
                        schedule = schedule,
                        onToggle = { viewModel.toggleSchedule(schedule) },
                        onEdit = { editing = schedule },
                        onDelete = { viewModel.deleteSchedule(schedule.id) },
                    )
                }
            }
        }
    }

    if (showAddDialog) {
        ScheduleDialog(
            title = "Mama saati ekle",
            confirmText = "Ekle",
            initialHour = 8,
            initialMinute = 0,
            initialLabel = "",
            showHint = state.schedules.isEmpty(),
            onDismiss = { showAddDialog = false },
            onConfirm = { hour, minute, label ->
                showAddDialog = false
                viewModel.addSchedule(hour, minute, label)
            },
        )
    }

    editing?.let { schedule ->
        ScheduleDialog(
            title = "Mama saatini düzenle",
            confirmText = "Kaydet",
            initialHour = schedule.hour,
            initialMinute = schedule.minute,
            initialLabel = schedule.label,
            showHint = false,
            onDismiss = { editing = null },
            onConfirm = { hour, minute, label ->
                editing = null
                viewModel.editSchedule(schedule.id, hour, minute, label)
            },
        )
    }
}

@Composable
private fun ExactAlarmCard(onClick: () -> Unit, modifier: Modifier = Modifier) {
    Card(
        colors = CardDefaults.cardColors(containerColor = StatusUnsynced.copy(alpha = 0.15f)),
        modifier = modifier.fillMaxWidth(),
    ) {
        Column(Modifier.padding(14.dp)) {
            Text("🔔 Kesin alarm izni gerekli", style = MaterialTheme.typography.titleSmall)
            Spacer(Modifier.height(4.dp))
            Text(
                "Mama saatlerinde bildirim zamanında ulaşsın diye cihaz ayarlarından kesin alarm izni verin. " +
                    "Vermezseniz hatırlatmalar yaklaşık zamanda gösterilir.",
                style = MaterialTheme.typography.bodySmall,
            )
            Spacer(Modifier.height(10.dp))
            Button(onClick = onClick) { Text("İzin ver (Ayarlar)") }
        }
    }
}

@Composable
private fun ScheduleRow(
    schedule: FeedingSchedule,
    onToggle: () -> Unit,
    onEdit: () -> Unit,
    onDelete: () -> Unit,
) {
    Card(modifier = Modifier.fillMaxWidth()) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 14.dp, vertical = 6.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Column(Modifier.weight(1f)) {
                Text(
                    TimeFormat.time(schedule.hour, schedule.minute),
                    style = MaterialTheme.typography.titleLarge,
                    fontWeight = FontWeight.Bold,
                    color = if (schedule.enabled) MaterialTheme.colorScheme.onSurface
                    else MaterialTheme.colorScheme.onSurfaceVariant,
                )
                Text(
                    schedule.label,
                    style = MaterialTheme.typography.bodyMedium,
                    color = if (schedule.enabled) MaterialTheme.colorScheme.onSurfaceVariant
                    else MaterialTheme.colorScheme.outline,
                )
            }
            Switch(checked = schedule.enabled, onCheckedChange = { onToggle() })
            IconButton(onClick = onEdit) {
                Icon(
                    Icons.Filled.Edit,
                    contentDescription = "Düzenle",
                    tint = MaterialTheme.colorScheme.primary,
                )
            }
            IconButton(onClick = onDelete) {
                Icon(
                    Icons.Filled.Delete,
                    contentDescription = "Sil",
                    tint = MaterialTheme.colorScheme.error,
                )
            }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun ScheduleDialog(
    title: String,
    confirmText: String,
    initialHour: Int,
    initialMinute: Int,
    initialLabel: String,
    showHint: Boolean,
    onDismiss: () -> Unit,
    onConfirm: (hour: Int, minute: Int, label: String) -> Unit,
) {
    val timeState = rememberTimePickerState(
        initialHour = initialHour,
        initialMinute = initialMinute,
        is24Hour = true,
    )
    var label by remember { mutableStateOf(initialLabel) }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(title) },
        text = {
            Column {
                TimePicker(state = timeState)
                Spacer(Modifier.height(8.dp))
                OutlinedTextField(
                    value = label,
                    onValueChange = { label = it },
                    label = { Text("Etiket (ör. \"Sabah maması\")") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth(),
                )
                if (showHint) {
                    Text(
                        "İlk saat Sabah 08:00, ikinci saat Akşam 20:00 önerilir. " +
                            "00:00 gibi gece saatleri o gecenin sonuna sayılır.",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.padding(top = 6.dp),
                    )
                }
            }
        },
        confirmButton = {
            Button(onClick = { onConfirm(timeState.hour, timeState.minute, label) }) {
                Text(confirmText)
            }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text("Vazgeç") } },
    )
}
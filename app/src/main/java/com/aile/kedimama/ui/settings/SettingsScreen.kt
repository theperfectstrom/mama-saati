package com.aile.kedimama.ui.settings

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.aile.kedimama.BuildConfig
import com.aile.kedimama.data.model.PetSpecies
import com.aile.kedimama.ui.components.SpeciesSelector
import com.aile.kedimama.ui.theme.StatusUnsynced

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun SettingsScreen(
    onBack: () -> Unit,
    onOpenIntro: () -> Unit,
    onSignedOut: () -> Unit,
    onRequestNotificationsPermission: () -> Unit,
    viewModel: SettingsViewModel = hiltViewModel(),
) {
    val state by viewModel.uiState.collectAsStateWithLifecycle()
    val snackbarHost = remember { SnackbarHostState() }
    var name by remember { mutableStateOf("") }
    var cat by remember { mutableStateOf("") }
    var species by remember { mutableStateOf(PetSpecies.DEFAULT) }
    var myName by remember { mutableStateOf("") }
    var confirmSignOut by remember { mutableStateOf(false) }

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
    LaunchedEffect(state.familyName, state.catName, state.species) {
        if (!state.loading && state.familyId != null) {
            name = state.familyName
            cat = state.catName
            species = state.species
        }
    }
    LaunchedEffect(state.myName) {
        if (!state.loading) myName = state.myName
    }
    LaunchedEffect(state.familyId) {
        if (state.familyId == null && !state.loading) onSignedOut()
    }

    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text("Ayarlar") },
                navigationIcon = {
                    IconButton(onClick = onBack) {
                        Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "Geri")
                    }
                },
            )
        },
        snackbarHost = { SnackbarHost(snackbarHost) },
    ) { padding ->
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(padding)
                .verticalScroll(rememberScrollState())
                .padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp),
        ) {
            if (!state.isCloud) {
                Card(
                    colors = CardDefaults.cardColors(
                        containerColor = StatusUnsynced.copy(alpha = 0.15f)
                    ),
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    Text(
                        "⚠️ ${state.configNote}",
                        style = MaterialTheme.typography.bodySmall,
                        modifier = Modifier.padding(12.dp),
                    )
                }
            }

            NotificationHealthCard(
                species = state.species,
                familyNotificationsEnabled = state.myNotificationsEnabled,
            )

            Card(modifier = Modifier.fillMaxWidth()) {
                Column(Modifier.padding(16.dp)) {
                    Text("Profilim", style = MaterialTheme.typography.titleMedium)
                    Spacer(Modifier.height(4.dp))
                    Text(
                        "Adın; üye listesinde, mama verenin adında ve bildirimlerde görünür.",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                    Spacer(Modifier.height(10.dp))
                    OutlinedTextField(
                        value = myName,
                        onValueChange = { myName = it },
                        label = { Text("Adın") },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth(),
                    )
                    Spacer(Modifier.height(10.dp))
                    Button(
                        onClick = { viewModel.updateMyName(myName) },
                        enabled = myName.isNotBlank() && myName.trim() != state.myName,
                    ) { Text("İsmi Kaydet") }
                }
            }

            Card(modifier = Modifier.fillMaxWidth()) {
                Column(Modifier.padding(16.dp)) {
                    Text("Aile Bilgisi", style = MaterialTheme.typography.titleMedium)
                    Spacer(Modifier.height(10.dp))
                    OutlinedTextField(
                        value = name,
                        onValueChange = { name = it },
                        label = { Text("Aile adı") },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth(),
                    )
                    Spacer(Modifier.height(8.dp))
                    OutlinedTextField(
                        value = cat,
                        onValueChange = { cat = it },
                        label = { Text("Evcil hayvanın adı") },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth(),
                    )
                    Spacer(Modifier.height(12.dp))
                    Text("Evcil hayvan türü", style = MaterialTheme.typography.labelLarge)
                    Spacer(Modifier.height(6.dp))
                    SpeciesSelector(selected = species, onSelect = { species = it })
                    Spacer(Modifier.height(12.dp))
                    Button(
                        onClick = { viewModel.updateFamilyInfo(name, cat, species) },
                        enabled = name.isNotBlank() && cat.isNotBlank(),
                    ) { Text("Kaydet") }
                }
            }

            Card(modifier = Modifier.fillMaxWidth()) {
                Column(Modifier.padding(16.dp)) {
                    Text("Bildirimler", style = MaterialTheme.typography.titleMedium)
                    Spacer(Modifier.height(4.dp))
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                    ) {
                        Column(Modifier.weight(1f)) {
                            Text("Aile bildirimleri", style = MaterialTheme.typography.bodyLarge)
                            Text(
                                "Başka biri \"MAMA VERİLDİ\" işaretlediğinde bildirim al.",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        }
                        Switch(
                            checked = state.myNotificationsEnabled,
                            onCheckedChange = viewModel::setMyNotifications,
                        )
                    }
                    Spacer(Modifier.height(10.dp))
                    OutlinedButton(
                        onClick = onRequestNotificationsPermission,
                        modifier = Modifier.fillMaxWidth(),
                    ) {
                        Text("Bildirim izni iste")
                    }
                }
            }

            if (state.isOwner) {
                Card(modifier = Modifier.fillMaxWidth()) {
                    Column(Modifier.padding(16.dp)) {
                        Text("Test bildirimi", style = MaterialTheme.typography.titleMedium)
                        Spacer(Modifier.height(4.dp))
                        Text(
                            "Tüm aile üyelerinin telefonuna deneme bildirimi göndererek bildirimlerin çalıştığını doğrula (sen dahil).",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                        Spacer(Modifier.height(10.dp))
                        OutlinedButton(
                            onClick = viewModel::sendTestNotification,
                            enabled = state.isCloud,
                            modifier = Modifier.fillMaxWidth(),
                        ) { Text("🔔 Test bildirimi gönder") }
                    }
                }
            }

            Text(
                "İzinler: bildirimler uygulama kapalıyken de gelir; kesin alarm izni \"Mama Saatleri\" ekranından verilir.",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )

            Text(
                "Mama Saati sürüm ${BuildConfig.VERSION_NAME} (${BuildConfig.VERSION_CODE})",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )

            OutlinedButton(
                onClick = onOpenIntro,
                modifier = Modifier.fillMaxWidth(),
            ) { Text("🐾 Nasıl çalışır?") }

            OutlinedButton(
                onClick = { confirmSignOut = true },
                modifier = Modifier.fillMaxWidth(),
            ) { Text("Çıkış Yap") }
        }
    }

    if (confirmSignOut) {
        AlertDialog(
            onDismissRequest = { confirmSignOut = false },
            title = { Text("Çıkış yap") },
            text = { Text("Bu cihazda oturumu kapatmak istediğinize emin misiniz? Mama verileri aile grubunda kalır.") },
            confirmButton = {
                TextButton(
                    onClick = {
                        confirmSignOut = false
                        viewModel.signOut()
                    },
                ) { Text("Çıkış Yap", color = MaterialTheme.colorScheme.error) }
            },
            dismissButton = { TextButton(onClick = { confirmSignOut = false }) { Text("Vazgeç") } },
        )
    }
}

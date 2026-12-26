package com.aile.kedimama.ui.family

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.aile.kedimama.data.model.PetSpecies
import com.aile.kedimama.ui.components.SpeciesSelector
import com.aile.kedimama.ui.theme.StatusUnsynced

@Composable
fun FamilyScreen(
    onDone: () -> Unit,
    onOpenHome: () -> Unit,
    viewModel: FamilyViewModel = hiltViewModel(),
) {
    val state by viewModel.uiState.collectAsStateWithLifecycle()
    viewModel.onDone(onDone)

    var showCreate by remember { mutableStateOf(false) }
    var showJoin by remember { mutableStateOf(false) }

    Surface(Modifier.fillMaxSize()) {
        if (state.loading) {
            Column(
                Modifier.fillMaxSize(),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.Center,
            ) {
                CircularProgressIndicator()
                Spacer(Modifier.height(12.dp))
                Text("Hazırlanıyor…")
            }
            return@Surface
        }

        Column(
            modifier = Modifier
                .fillMaxSize()
                .verticalScroll(rememberScrollState())
                .padding(24.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            Spacer(Modifier.height(40.dp))
            Text("🐾", style = MaterialTheme.typography.displayLarge)
            Text("Aile Grubu", style = MaterialTheme.typography.headlineLarge)

            if (!state.isCloud) {
                Spacer(Modifier.height(16.dp))
                Card(
                    colors = CardDefaults.cardColors(
                        containerColor = StatusUnsynced.copy(alpha = 0.15f)
                    ),
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    Text(
                        "⚠️ ${state.configNote}\nBu modda yalnızca bu cihazda takip yapılır.",
                        style = MaterialTheme.typography.bodySmall,
                        modifier = Modifier.padding(12.dp),
                    )
                }
            }

            Spacer(Modifier.height(32.dp))
            Text(
                "Bir aile oluşturun ve davet koduyla herkesi ekleyin. " +
                        "\"MAMA VERİLDİ\" işaretini aile üyeleri gerçek zamanlı görür.",
                style = MaterialTheme.typography.bodyMedium,
                textAlign = TextAlign.Center,
            )

            Spacer(Modifier.height(24.dp))
            Button(
                onClick = { showCreate = true },
                enabled = !state.loading,
                modifier = Modifier.fillMaxWidth(),
            ) { Text("Yeni Aile Oluştur") }
            Spacer(Modifier.height(8.dp))
            OutlinedButton(
                onClick = { showJoin = true },
                enabled = !state.loading && state.isCloud,
                modifier = Modifier.fillMaxWidth(),
            ) { Text(if (state.isCloud) "Davet Koduyla Katıl" else "Davet kodu bulut modda çalışır") }

            if (state.hasFamily) {
                Spacer(Modifier.height(24.dp))
                TextButton(onClick = onOpenHome) { Text("Mevcut aileme dön →") }
            }

            state.error?.let { error ->
                Spacer(Modifier.height(16.dp))
                Text(error, color = MaterialTheme.colorScheme.error)
                TextButton(onClick = viewModel::clearError) { Text("Tamam") }
            }
        }
    }

    if (showCreate) {
        CreateFamilyDialog(
            onDismiss = { showCreate = false },
            onConfirm = { name, cat, species ->
                showCreate = false
                viewModel.createFamily(name, cat, species)
            },
        )
    }

    if (showJoin) {
        JoinFamilyDialog(
            onDismiss = { showJoin = false },
            onConfirm = { code ->
                showJoin = false
                viewModel.joinByCode(code)
            },
        )
    }
}

@Composable
private fun CreateFamilyDialog(
    onDismiss: () -> Unit,
    onConfirm: (familyName: String, catName: String, species: PetSpecies) -> Unit,
) {
    var familyName by remember { mutableStateOf("") }
    var catName by remember { mutableStateOf("") }
    var species by remember { mutableStateOf(PetSpecies.DEFAULT) }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Yeni aile") },
        text = {
            Column {
                OutlinedTextField(
                    value = familyName,
                    onValueChange = { familyName = it },
                    label = { Text("Aile adı") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth(),
                )
                Spacer(Modifier.height(12.dp))
                Text("Evcil hayvan türü", style = MaterialTheme.typography.labelLarge)
                Spacer(Modifier.height(6.dp))
                SpeciesSelector(selected = species, onSelect = { species = it })
                Spacer(Modifier.height(12.dp))
                OutlinedTextField(
                    value = catName,
                    onValueChange = { catName = it },
                    label = { Text("Evcil hayvanın adı") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth(),
                )
            }
        },
        confirmButton = {
            Button(
                onClick = {
                    if (familyName.isNotBlank() && catName.isNotBlank()) {
                        onConfirm(familyName.trim(), catName.trim(), species)
                    }
                },
                enabled = familyName.isNotBlank() && catName.isNotBlank(),
            ) { Text("Oluştur") }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text("Vazgeç") } },
    )
}

@Composable
private fun JoinFamilyDialog(
    onDismiss: () -> Unit,
    onConfirm: (code: String) -> Unit,
) {
    var code by remember { mutableStateOf("") }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Davet koduyla katıl") },
        text = {
            OutlinedTextField(
                value = code,
                onValueChange = { code = it.uppercase() },
                label = { Text("Davet kodu") },
                singleLine = true,
                keyboardOptions = KeyboardOptions(capitalization = KeyboardCapitalization.Characters),
                modifier = Modifier.fillMaxWidth(),
            )
        },
        confirmButton = {
            Button(
                onClick = { onConfirm(code.trim()) },
                enabled = code.isNotBlank(),
            ) { Text("Katıl") }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text("Vazgeç") } },
    )
}
package com.aile.kedimama.ui.meal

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
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.Undo
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.unit.dp
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.aile.kedimama.core.TimeFormat
import com.aile.kedimama.core.TurkishText
import com.aile.kedimama.data.model.AckStatusRow
import com.aile.kedimama.data.model.MealStatus
import com.aile.kedimama.data.model.MealWithAcks
import com.aile.kedimama.data.model.PetSpecies
import com.aile.kedimama.ui.common.StatusChip
import com.aile.kedimama.ui.theme.StatusFed
import com.aile.kedimama.ui.theme.StatusFedContainer
import java.time.Instant
import java.time.ZoneId

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun MealDetailScreen(
    onBack: () -> Unit,
    viewModel: MealDetailViewModel = hiltViewModel(),
) {
    val state by viewModel.uiState.collectAsStateWithLifecycle()
    val snackbarHost = remember { SnackbarHostState() }

    LaunchedEffect(state.snackbar) {
        state.snackbar?.let {
            snackbarHost.showSnackbar(it)
            viewModel.onSnackbarShown()
        }
    }

    val zone = remember { ZoneId.systemDefault() }
    val now = Instant.now()

    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text("Öğün Detayı") },
                navigationIcon = {
                    IconButton(onClick = onBack) {
                        Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "Geri")
                    }
                },
            )
        },
        snackbarHost = { SnackbarHost(snackbarHost) },
    ) { padding ->
        val mealWithAcks = state.meal
        if (mealWithAcks == null) {
            Column(
                Modifier.fillMaxSize().padding(padding),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.Center,
            ) {
                Text("🐾", style = MaterialTheme.typography.displaySmall)
                Spacer(Modifier.height(8.dp))
                Text(
                    "Bu öğün bulunamadı. Mama saati eklenmedi veya aile değiştirilmiş olabilir.",
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
            return@Scaffold
        }

        LazyColumn(
            modifier = Modifier
                .fillMaxSize()
                .padding(padding),
            contentPadding = androidx.compose.foundation.layout.PaddingValues(16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            item { MealDetailCard(mealWithAcks, now, zone, state.currentUid, state.species, state.petName) }

            item {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    val meal = mealWithAcks.meal
                    val status = meal.effectiveStatus(now)
                    val ackedByCurrentUser =
                        mealWithAcks.acks.any { it.uid == state.currentUid }
                    if (status == MealStatus.FED) {
                        // Mamayı veren üye zaten görmüş sayılır; "Gördüm" işaretlemesi istemeyiz.
                        val fedByCurrentUser = meal.fedByUid != null && meal.fedByUid == state.currentUid
                        if (!fedByCurrentUser) {
                            FilledTonalButton(
                                onClick = viewModel::acknowledge,
                                enabled = !ackedByCurrentUser,
                                modifier = Modifier.weight(1f),
                            ) {
                                Icon(Icons.Filled.Check, contentDescription = null)
                                Spacer(Modifier.width(6.dp))
                                Text(
                                    (if (ackedByCurrentUser) "Gördünüz ✓ (" else "Gördüm ✓ (") +
                                        "${mealWithAcks.acks.size})"
                                )
                            }
                        }
                        if (viewModel.canUndo()) {
                            FilledTonalButton(
                                onClick = viewModel::undoFed,
                                modifier = Modifier.weight(1f),
                            ) {
                                Icon(Icons.Filled.Undo, contentDescription = null)
                                Spacer(Modifier.width(6.dp))
                                Text("Geri Al")
                            }
                        }
                    } else {
                        Button(
                            onClick = viewModel::markFed,
                            modifier = Modifier.weight(1f),
                            colors = androidx.compose.material3.ButtonDefaults.buttonColors(
                                containerColor = StatusFed
                            ),
                        ) {
                            Text("MAMA VERİLDİ")
                        }
                        FilledTonalButton(
                            onClick = viewModel::acknowledge,
                            enabled = !ackedByCurrentUser,
                        ) {
                            Text(if (ackedByCurrentUser) "OK ✓" else "OK")
                        }
                    }
                }
            }

            if (mealWithAcks.acks.isNotEmpty() || state.ackStatus.any { it.isFeeder }) {
                item {
                    Text("Gördüm durumu", style = MaterialTheme.typography.titleMedium)
                }
                items(state.ackStatus, key = { it.uid }) { row ->
                    AckRow(row)
                }
            } else {
                item {
                    Text("Henüz kimse OK vermedi.", style = MaterialTheme.typography.bodyMedium)
                }
            }
        }
    }
}

@Composable
private fun MealDetailCard(
    mealWithAcks: MealWithAcks,
    now: Instant,
    zone: ZoneId,
    currentUid: String,
    species: PetSpecies,
    petName: String,
) {
    val meal = mealWithAcks.meal
    val status = meal.effectiveStatus(now)

    Card(
        colors = CardDefaults.cardColors(
            containerColor = if (status == MealStatus.FED) StatusFedContainer.copy(alpha = 0.5f)
            else MaterialTheme.colorScheme.surfaceVariant
        ),
        modifier = Modifier.fillMaxWidth(),
    ) {
        Column(Modifier.padding(16.dp)) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Column {
                    Text(
                        TimeFormat.time(meal.plannedAt, zone),
                        style = MaterialTheme.typography.headlineMedium,
                        fontWeight = FontWeight.Bold,
                    )
                    Text(
                        TimeFormat.day(meal.date),
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
                StatusChip(status, meal.pendingSync)
            }

            when (status) {
                MealStatus.FED -> {
                    Spacer(Modifier.height(10.dp))
                    Text(
                        buildAnnotatedString {
                            append("${species.emoji} ")
                            withStyle(SpanStyle(fontWeight = FontWeight.Bold)) {
                                append(TurkishText.possessive(petName))
                            }
                            append(" maması ")
                            withStyle(SpanStyle(fontWeight = FontWeight.Bold)) {
                                append(meal.fedByName ?: "bir aile üyesi")
                            }
                            append(" tarafından verildi")
                            meal.fedAt?.let { append(" · ${TimeFormat.time(it, zone)}") }
                        },
                        style = MaterialTheme.typography.bodyMedium,
                    )
                }
                MealStatus.LATE -> {
                    Spacer(Modifier.height(10.dp))
                    Text(
                        "⏰ Bu öğün henüz verilmedi ve planlanan saat geçti (${meal.lateMinutes(now, zone)} dk).",
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.error,
                    )
                }
                MealStatus.PENDING -> {
                    Spacer(Modifier.height(10.dp))
                    Text(
                        "🕐 Bu öğün henüz verilmedi. Saati gelince \"MAMA VERİLDİ\" diye işaretleyin.",
                        style = MaterialTheme.typography.bodyMedium,
                    )
                }
            }
        }
    }
}

@Composable
private fun AckRow(row: AckStatusRow) {
    Surface(
        color = if (row.acknowledged) StatusFedContainer else MaterialTheme.colorScheme.surfaceVariant,
        shape = MaterialTheme.shapes.medium,
        modifier = Modifier.fillMaxWidth(),
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 14.dp, vertical = 10.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text(
                if (row.acknowledged) "✓" else "○",
                style = MaterialTheme.typography.titleMedium,
                color = if (row.acknowledged) StatusFed else MaterialTheme.colorScheme.onSurfaceVariant,
            )
            Spacer(Modifier.width(10.dp))
            Column {
                Text(row.displayName, style = MaterialTheme.typography.bodyLarge)
                Text(
                    when {
                        row.isFeeder -> "Mamayı verdi"
                        row.acknowledged -> "Gördüğünü bildirdi"
                        else -> "Henüz görmedi"
                    },
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        }
    }
}
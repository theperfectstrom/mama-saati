package com.aile.kedimama.ui.history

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
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.aile.kedimama.core.TimeFormat
import com.aile.kedimama.data.model.Meal
import com.aile.kedimama.data.model.MealStatus
import com.aile.kedimama.ui.common.StatusChip
import com.aile.kedimama.ui.theme.StatusFed
import com.aile.kedimama.ui.theme.StatusFedContainer
import com.aile.kedimama.ui.theme.StatusLate
import com.aile.kedimama.ui.theme.StatusLateContainer
import com.aile.kedimama.ui.theme.StatusPending
import com.aile.kedimama.ui.theme.StatusPendingContainer
import kotlinx.coroutines.delay
import java.time.LocalDate

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun HistoryScreen(
    onBack: () -> Unit,
    viewModel: HistoryViewModel = hiltViewModel(),
) {
    val state by viewModel.uiState.collectAsStateWithLifecycle()

    LaunchedEffect(state.familyId) {
        state.familyId?.let(viewModel::onEntered)
    }
    LaunchedEffect(Unit) {
        while (true) {
            viewModel.tick()
            delay(30_000)
        }
    }

    val zone = remember { java.time.ZoneId.systemDefault() }
    val byDate = state.meals.groupBy { it.date }.toSortedMap(compareByDescending { it })

    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text("Geçmiş ve Raporlar") },
                navigationIcon = {
                    IconButton(onClick = onBack) {
                        Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "Geri")
                    }
                },
            )
        },
    ) { padding ->
        LazyColumn(
            modifier = Modifier
                .fillMaxSize()
                .padding(padding),
            contentPadding = androidx.compose.foundation.layout.PaddingValues(16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            item {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    HistoryPeriod.entries.forEach { period ->
                        FilterChip(
                            selected = state.period == period,
                            onClick = { viewModel.setPeriod(period) },
                            label = { Text(period.label) },
                        )
                    }
                }
            }

            if (state.loading) {
                item { Text("Yükleniyor…", modifier = Modifier.padding(24.dp)) }
                return@LazyColumn
            }
            if (state.familyId == null) {
                item { Text("Aile bulunamadı.", modifier = Modifier.padding(16.dp)) }
                return@LazyColumn
            }

            item { StatsRow(state.stats) }

            if (state.meals.isEmpty()) {
                item {
                    Text(
                        "Bu aralıkta kayıtlı öğün yok. Öğünler uygulamayı açtığınız günlerde otomatik oluşturulur.",
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.padding(8.dp),
                    )
                }
                return@LazyColumn
            }

            val byDate = state.meals.groupBy { it.date }.toSortedMap(compareByDescending { it })
            byDate.forEach { (date, meals) ->
                item(key = "header_$date") {
                    Text(
                        TimeFormat.day(date),
                        style = MaterialTheme.typography.titleMedium,
                        fontWeight = FontWeight.SemiBold,
                        modifier = Modifier.padding(top = 4.dp),
                    )
                }
                item(key = "list_$date") {
                    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        meals.forEach { meal ->
                            HistoryMealRow(
                                meal = meal,
                                zone = zone,
                                label = state.scheduleLabels[meal.scheduleId].orEmpty()
                                    .ifBlank { "Öğün" },
                            )
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun StatsRow(stats: HistoryStats) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        StatCard("Verildi", stats.fed, StatusFedContainer, StatusFed, Modifier.weight(1f))
        StatCard("Gecikti", stats.late, StatusLateContainer, StatusLate, Modifier.weight(1f))
        StatCard(
            "Bekliyor",
            stats.pending,
            StatusPendingContainer,
            StatusPending,
            Modifier.weight(1f),
        )
    }
}

@Composable
private fun StatCard(
    label: String,
    value: Int,
    container: androidx.compose.ui.graphics.Color,
    content: androidx.compose.ui.graphics.Color,
    modifier: Modifier = Modifier,
) {
    Card(
        colors = CardDefaults.cardColors(containerColor = container.copy(alpha = 0.55f)),
        modifier = modifier,
    ) {
        Column(Modifier.padding(12.dp)) {
            Text(
                value.toString(),
                style = MaterialTheme.typography.headlineMedium,
                fontWeight = FontWeight.Bold,
                color = content,
            )
            Text(
                label,
                style = MaterialTheme.typography.labelMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
    }
}

@Composable
private fun HistoryMealRow(meal: Meal, zone: java.time.ZoneId, label: String) {
    val now = java.time.Instant.now()
    val status = meal.effectiveStatus(now)
    Surface(
        color = MaterialTheme.colorScheme.surfaceVariant,
        shape = MaterialTheme.shapes.medium,
        modifier = Modifier.fillMaxWidth(),
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 14.dp, vertical = 10.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Column(Modifier.weight(1f)) {
                Text(
                    "${TimeFormat.time(meal.plannedAt, zone)} · $label",
                    style = MaterialTheme.typography.bodyLarge,
                    fontWeight = FontWeight.Medium,
                )
                if (meal.status == MealStatus.FED) {
                    Text(
                        "${meal.fedByName ?: "Bir üye"} verdi" +
                            (meal.fedAt?.let { " · ${TimeFormat.time(it, zone)}" } ?: ""),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                } else if (status == MealStatus.LATE) {
                    Text(
                        "Henüz verilmedi (${meal.lateMinutes(now, zone)} dk gecikme)",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }
            Spacer(Modifier.width(8.dp))
            StatusChip(status, meal.pendingSync)
        }
    }
}
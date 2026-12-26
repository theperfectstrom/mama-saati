package com.aile.kedimama.ui.home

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
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.Group
import androidx.compose.material.icons.filled.History
import androidx.compose.material.icons.filled.Schedule
import androidx.compose.material.icons.filled.Settings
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
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.pulltorefresh.PullToRefreshBox
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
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
import com.aile.kedimama.data.model.MealStatus
import com.aile.kedimama.data.model.MealWithAcks
import com.aile.kedimama.data.model.PetSpecies
import com.aile.kedimama.ui.common.OfflineBanner
import com.aile.kedimama.ui.common.StatusChip
import com.aile.kedimama.ui.common.SummaryCard
import com.aile.kedimama.ui.theme.StatusLateContainer
import com.aile.kedimama.ui.theme.StatusPendingContainer
import kotlinx.coroutines.delay
import java.time.Instant
import java.time.ZoneId

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun HomeScreen(
    onOpenSchedule: () -> Unit,
    onOpenHistory: () -> Unit,
    onOpenMembers: () -> Unit,
    onOpenSettings: () -> Unit,
    onOpenMeal: (String, String) -> Unit,
    viewModel: HomeViewModel = hiltViewModel(),
) {
    val state by viewModel.uiState.collectAsStateWithLifecycle()
    val snackbarHost = remember { SnackbarHostState() }

    val familyId = state.familyId
    LaunchedEffect(familyId) {
        familyId?.let(viewModel::onEntered)
    }
    LaunchedEffect(state.snackbar) {
        state.snackbar?.let {
            snackbarHost.showSnackbar(it)
            viewModel.onSnackbarShown()
        }
    }

    val zone = remember { ZoneId.systemDefault() }
    var nowMillis by remember { mutableLongStateOf(System.currentTimeMillis()) }
    LaunchedEffect(Unit) {
        while (true) {
            nowMillis = System.currentTimeMillis()
            delay(30_000)
        }
    }
    val now = Instant.ofEpochMilli(nowMillis)

    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text("Mama Saati 🐾") },
                actions = {
                    IconButton(onClick = onOpenSchedule) {
                        Icon(Icons.Filled.Schedule, contentDescription = "Mama saatleri")
                    }
                    IconButton(onClick = onOpenHistory) {
                        Icon(Icons.Filled.History, contentDescription = "Geçmiş")
                    }
                    IconButton(onClick = onOpenMembers) {
                        Icon(Icons.Filled.Group, contentDescription = "Üyeler")
                    }
                    IconButton(onClick = onOpenSettings) {
                        Icon(Icons.Filled.Settings, contentDescription = "Ayarlar")
                    }
                },
            )
        },
        snackbarHost = { SnackbarHost(snackbarHost) },
    ) { padding ->
        // Aşağı çekerek yenile: nested scroll sayesinde LazyColumn ile uyumludur.
        PullToRefreshBox(
            isRefreshing = state.isRefreshing,
            onRefresh = { viewModel.refresh() },
            modifier = Modifier
                .fillMaxSize()
                .padding(padding),
        ) {
            LazyColumn(
                modifier = Modifier.fillMaxSize(),
                contentPadding = androidx.compose.foundation.layout.PaddingValues(16.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                item { OfflineBanner(show = !state.online) }

                if (state.loading) {
                    item { Text("Yükleniyor…", modifier = Modifier.padding(32.dp)) }
                    return@LazyColumn
                }
                if (state.familyId == null) {
                    item { Text("Aile bulunamadı. Lütfen aile ekranından yeniden girin.") }
                    return@LazyColumn
                }

                item {
                    SummaryCard(
                        catName = state.catName.ifBlank { state.species.label },
                        familyName = state.familyName.ifBlank { "Ailem" },
                        memberCount = state.members.size.coerceAtLeast(1),
                        species = state.species,
                    )
                }

                if (state.pendingSyncCount > 0) {
                    item {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = 8.dp),
                        ) {
                            Text("⏳", style = MaterialTheme.typography.titleMedium)
                            Spacer(Modifier.width(8.dp))
                            Text(
                                "${state.pendingSyncCount} bekleyen işlem — internet gelince otomatik senkronlanacak.",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        }
                    }
                }

                item { NextMealCard(state.meals, now, zone, state.scheduleLabels) }

                item {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Text("Bugünün Öğünleri", style = MaterialTheme.typography.titleLarge)
                    }
                }

                if (state.meals.isEmpty()) {
                    item { Text("Henüz mama saati eklenmedi — Saatler ekranından ekleyin.") }
                }

                items(state.meals, key = { it.meal.id }) { mealWithAcks ->
                    MealCard(
                        mealWithAcks = mealWithAcks,
                        now = now,
                        zone = zone,
                        species = state.species,
                        petName = state.catName.ifBlank { state.species.label },
                        scheduleLabel = state.scheduleLabels[mealWithAcks.meal.scheduleId].orEmpty(),
                        canUndo = viewModel.canUndo(mealWithAcks.meal),
                        fedByCurrentUser = mealWithAcks.meal.fedByUid != null &&
                            mealWithAcks.meal.fedByUid == state.currentUid,
                        ackedByCurrentUser = mealWithAcks.acks.any { it.uid == state.currentUid },
                        claimControls = { MealClaimControls(
                            mealWithAcks.meal,state.claims.items[mealWithAcks.meal.id],state.currentUid,state.isCloud,
                            state.online && state.claims.serverConfirmed,mealWithAcks.meal.id in state.claimBusy,nowMillis,
                            onClaim={viewModel.claimMeal(mealWithAcks.meal.id)},
                            onRelease={viewModel.claimMeal(mealWithAcks.meal.id,true)},
                        ) },
                        onMarkFed = { viewModel.markFedById(mealWithAcks.meal.id) },
                        onUndo = { viewModel.undoFedById(mealWithAcks.meal.id) },
                        onAck = { viewModel.acknowledgeById(mealWithAcks.meal.id) },
                        onOpen = { onOpenMeal(state.familyId!!, mealWithAcks.meal.id) },
                    )
                }
            }
        }
    }
}

/** Sonraki öğün için geri sayım kartı. */
@Composable
private fun NextMealCard(meals: List<MealWithAcks>, now: Instant, zone: ZoneId, labels: Map<String, String>) {
    val next = meals
        .filter { it.meal.effectiveStatus(now) != MealStatus.FED }
        .filter { it.meal.plannedAt.isAfter(now) }
        .minByOrNull { it.meal.plannedAt }

    Card(
        colors = CardDefaults.cardColors(
            containerColor = MaterialTheme.colorScheme.surfaceVariant
        ),
        modifier = Modifier.fillMaxWidth(),
    ) {
        Column(Modifier.padding(16.dp)) {
            if (next == null) {
                // Buraya gelinmesi üç durumda olur:
                // (0) hiç öğün/mama saati yok,
                // (1) tüm öğünler verildi ya da
                // (2) gelecekte bir öğün yok ama geçmişte verilmemiş (gecikmiş) öğün var.
                // (0) ve (2)'de "tamamlandı" demek yanıltıcı olur.
                val notFed = meals.filter { it.meal.effectiveStatus(now) != MealStatus.FED }
                when {
                    meals.isEmpty() -> {
                        Text("🐾 Henüz öğün yok", style = MaterialTheme.typography.titleMedium)
                        Spacer(Modifier.height(4.dp))
                        Text(
                            "Mama saatleri ekleyince öğünler burada görünecek.",
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                    notFed.isEmpty() -> Text(
                        "🎉 Bugün tüm öğünler tamamlandı",
                        style = MaterialTheme.typography.titleMedium,
                    )
                    else -> {
                        Text(
                            "⏰ Gecikmiş öğün var",
                            style = MaterialTheme.typography.titleMedium,
                            color = MaterialTheme.colorScheme.error,
                        )
                        Spacer(Modifier.height(4.dp))
                        Text(
                            notFed.sortedBy { it.meal.plannedAt }
                                .joinToString(" · ") { TimeFormat.time(it.meal.plannedAt, zone) },
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                }
                return@Column
            }
            val remaining = java.time.Duration.between(now, next.meal.plannedAt)
            Text("Sonraki öğün", style = MaterialTheme.typography.labelLarge)
            Spacer(Modifier.height(4.dp))
            Text(
                "${TimeFormat.time(next.meal.plannedAt, zone)} · ${labelOr(next.meal.scheduleId, labels)}",
                style = MaterialTheme.typography.titleMedium,
            )
            Spacer(Modifier.height(4.dp))
            Text(
                "Kalan süre: ${formatDuration(remaining)}",
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
    }
}

private fun labelOr(scheduleId: String, labels: Map<String, String>): String =
    labels[scheduleId]?.ifBlank { null } ?: "Öğün"

@Composable
private fun MealCard(
    mealWithAcks: MealWithAcks,
    now: Instant,
    zone: ZoneId,
    species: PetSpecies,
    petName: String,
    scheduleLabel: String,
    canUndo: Boolean,
    fedByCurrentUser: Boolean,
    ackedByCurrentUser: Boolean,
    claimControls: @Composable () -> Unit,
    onMarkFed: () -> Unit,
    onUndo: () -> Unit,
    onAck: () -> Unit,
    onOpen: () -> Unit,
) {
    val meal = mealWithAcks.meal
    val status = meal.effectiveStatus(now)
    val lateMinutes = meal.lateMinutes(now, zone)

    Card(
        onClick = onOpen,
        colors = CardDefaults.cardColors(
            containerColor = when (status) {
                MealStatus.FED -> com.aile.kedimama.ui.theme.StatusFedContainer
                MealStatus.LATE -> StatusLateContainer
                MealStatus.PENDING -> StatusPendingContainer
            }.copy(alpha = 0.45f)
        ),
        modifier = Modifier.fillMaxWidth(),
    ) {
        Column(Modifier.padding(14.dp)) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Column {
                    Text(
                        TimeFormat.time(meal.plannedAt, zone),
                        style = MaterialTheme.typography.titleLarge,
                        fontWeight = FontWeight.Bold,
                    )
                    Text(
                        scheduleLabel.ifBlank { "Öğün" },
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
                StatusChip(status, meal.pendingSync, lateMinutes.takeIf { status == MealStatus.LATE })
            }

            if (status == MealStatus.FED) {
                Spacer(Modifier.height(8.dp))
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
                // "Gördüm" işaretleri herkese (mamayı veren dahil) görünür.
                val ackNames = mealWithAcks.acks.map { it.byName }.distinct()
                Spacer(Modifier.height(4.dp))
                Text(
                    if (ackNames.isEmpty()) "👀 Henüz kimse görmedi"
                    else "👀 Gördü: " + ackNames.joinToString(", "),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }

            claimControls()
            Spacer(Modifier.height(10.dp))
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                if (status == MealStatus.FED) {
                    // Mamayı veren üye zaten görmüş sayılır; "Gördüm" işaretlemesi istemeyiz.
                    if (!fedByCurrentUser) {
                        FilledTonalButton(
                            onClick = onAck,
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
                    if (canUndo) {
                        FilledTonalButton(onClick = onUndo, modifier = Modifier.weight(1f)) {
                            Icon(Icons.Filled.Undo, contentDescription = null)
                            Spacer(Modifier.width(6.dp))
                            Text("Geri Al")
                        }
                    }
                } else {
                    Button(
                        onClick = onMarkFed,
                        modifier = Modifier.weight(1f),
                        colors = androidx.compose.material3.ButtonDefaults.buttonColors(
                            containerColor = com.aile.kedimama.ui.theme.StatusFed
                        ),
                    ) {
                        Text("MAMA VERİLDİ")
                    }
                    FilledTonalButton(onClick = onAck, enabled = !ackedByCurrentUser) {
                        Text(if (ackedByCurrentUser) "OK ✓" else "OK")
                    }
                }
            }
        }
    }
}

private fun formatDuration(d: java.time.Duration): String {
    val minutes = d.toMinutes().coerceAtLeast(0)
    val hours = minutes / 60
    val rest = minutes % 60
    return when {
        hours > 0 && rest > 0 -> "$hours sa $rest dk"
        hours > 0 -> "$hours saat"
        minutes <= 0 -> "1 dakikanın altında"
        else -> "$rest dk"
    }
}

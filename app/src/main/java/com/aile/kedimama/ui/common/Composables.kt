package com.aile.kedimama.ui.common

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.WifiOff
import androidx.compose.material3.AssistChip
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.aile.kedimama.data.model.MealStatus
import com.aile.kedimama.data.model.PetSpecies
import com.aile.kedimama.ui.theme.StatusFed
import com.aile.kedimama.ui.theme.StatusFedContainer
import com.aile.kedimama.ui.theme.StatusLate
import com.aile.kedimama.ui.theme.StatusLateContainer
import com.aile.kedimama.ui.theme.StatusPending
import com.aile.kedimama.ui.theme.StatusPendingContainer
import com.aile.kedimama.ui.theme.StatusUnsynced

/** Üst bant: çevrimdışıysanız sarı uyarı kutusu. */
@Composable
fun OfflineBanner(show: Boolean, modifier: Modifier = Modifier) {
    if (!show) return
    Surface(
        color = StatusUnsynced.copy(alpha = 0.18f),
        contentColor = Color(0xFF5F3F00),
        modifier = modifier.fillMaxWidth(),
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 16.dp, vertical = 8.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            androidx.compose.material3.Icon(
                Icons.Filled.WifiOff,
                contentDescription = null,
                tint = Color(0xFF5F3F00),
            )
            Spacer(Modifier.width(8.dp))
            Text(
                "Çevrimdışı — değişiklikler bu cihazda bekliyor, internet gelince senkronlanacak.",
                style = MaterialTheme.typography.bodySmall,
            )
        }
    }
}

/** Durum rozeti: Bekliyor (nötr) / Verildi (yeşil) / Gecikti (turuncu) / Senkronize edilmedi (sarı). */
@Composable
fun StatusChip(status: MealStatus, pendingSync: Boolean, lateMinutes: Long? = null) {
    val (label, container, content) = when (status) {
        MealStatus.FED -> Triple("Verildi", StatusFedContainer, StatusFed)
        MealStatus.LATE -> Triple("Gecikti", StatusLateContainer, StatusLate)
        MealStatus.PENDING -> Triple("Bekliyor", StatusPendingContainer, StatusPending)
    }
    val text = when {
        pendingSync -> "Senkronize edilmedi"
        lateMinutes != null && status == MealStatus.LATE -> "Gecikti · ${lateMinutes} dk"
        else -> label
    }
    val color = if (pendingSync) StatusUnsynced else content
    val bg = if (pendingSync) StatusUnsynced.copy(alpha = 0.2f) else container
    Surface(color = bg, contentColor = color, shape = MaterialTheme.shapes.small) {
        Text(
            text = text,
            style = MaterialTheme.typography.labelMedium,
            fontWeight = FontWeight.SemiBold,
            modifier = Modifier.padding(horizontal = 10.dp, vertical = 4.dp),
        )
    }
}

/** Rol/üye bilgisi için küçük etiket. */
@Composable
fun RoleChip(text: String, isOwner: Boolean) {
    AssistChip(
        onClick = {},
        label = { Text(text) },
        enabled = false,
        colors = androidx.compose.material3.AssistChipDefaults.assistChipColors(
            containerColor = if (isOwner) StatusFedContainer else MaterialTheme.colorScheme.surfaceVariant,
        ),
    )
}

/** Boş liste durumu. */
@Composable
fun EmptyState(text: String, modifier: Modifier = Modifier) {
    Column(
        modifier = modifier.fillMaxWidth().padding(32.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.Center,
    ) {
        Text("🐾", style = MaterialTheme.typography.displaySmall)
        Spacer(Modifier.height(8.dp))
        Text(
            text,
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            textAlign = androidx.compose.ui.text.style.TextAlign.Center,
        )
    }
}

/** Aile/kedi bilgisi özet kartı. */
@Composable
fun SummaryCard(
    catName: String,
    familyName: String,
    memberCount: Int,
    modifier: Modifier = Modifier,
    species: PetSpecies = PetSpecies.DEFAULT,
) {
    Card(
        modifier = modifier.fillMaxWidth(),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.primaryContainer),
    ) {
        Column(Modifier.padding(16.dp)) {
            Text("${species.emoji} $catName", style = MaterialTheme.typography.headlineSmall)
            Spacer(Modifier.height(4.dp))
            Text(
                "$familyName · $memberCount üye",
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onPrimaryContainer,
            )
        }
    }
}
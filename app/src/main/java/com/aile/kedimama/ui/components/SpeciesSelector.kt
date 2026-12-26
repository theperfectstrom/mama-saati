package com.aile.kedimama.ui.components

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import com.aile.kedimama.data.model.PetSpecies

/**
 * Evcil hayvan türü seçici. Hem ilk kurulumdaki "Yeni aile" penceresinde hem de
 * Ayarlar ekranında ortak kullanılır; seçenekler [PetSpecies] listesinden üretilir.
 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
fun SpeciesSelector(
    selected: PetSpecies,
    onSelect: (PetSpecies) -> Unit,
    modifier: Modifier = Modifier,
) {
    FlowRow(
        modifier = modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.spacedBy(8.dp),
        verticalArrangement = Arrangement.spacedBy(4.dp),
    ) {
        PetSpecies.entries.forEach { species ->
            FilterChip(
                selected = species == selected,
                onClick = { onSelect(species) },
                label = { Text("${species.emoji} ${species.label}") },
            )
        }
    }
}

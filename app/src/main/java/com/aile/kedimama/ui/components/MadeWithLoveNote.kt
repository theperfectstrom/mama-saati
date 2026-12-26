package com.aile.kedimama.ui.components

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp

/**
 * Açılış ve tanıtım ekranlarındaki sevgi notu.
 *
 * Turuncu gradyan zemin üzerinde daha dikkat çekmesi için yarı saydam beyaz,
 * ince çerçeveli bir kapsül (rozet) içinde kalın yazıyla gösterilir; kalpler
 * metnin alt satırında yer alır. Türden bağımsız, tüm evcil hayvanlar için
 * geçerli bir nottur.
 */
@Composable
fun MadeWithLoveNote(modifier: Modifier = Modifier) {
    val shape = RoundedCornerShape(percent = 50)
    Box(
        modifier = modifier
            .background(Color.White.copy(alpha = 0.20f), shape)
            .border(1.dp, Color.White.copy(alpha = 0.45f), shape)
            .padding(horizontal = 20.dp, vertical = 9.dp),
    ) {
        Text(
            text = "🐾 Karnı doyar, kalbi de doyar\n❤️❤️❤️",
            style = MaterialTheme.typography.titleMedium,
            fontWeight = FontWeight.Bold,
            color = Color.White,
            textAlign = TextAlign.Center,
        )
    }
}

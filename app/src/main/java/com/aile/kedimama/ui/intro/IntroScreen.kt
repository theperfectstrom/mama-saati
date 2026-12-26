package com.aile.kedimama.ui.intro

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.aile.kedimama.ui.components.MadeWithLoveNote
import com.aile.kedimama.ui.theme.CatOrange
import com.aile.kedimama.ui.theme.CatOrangeDark

/**
 * Tanıtım ekranı: uygulamanın ne işe yaradığını anlatır.
 *
 * - [isFirstRun] = true → ilk kurulumda splash'ten hemen sonra gösterilir; düğme
 *   "Başlayalım" olur ve tanıtım "görüldü" olarak işaretlenir.
 * - [isFirstRun] = false → Ayarlar'dan ("Nasıl çalışır?") açılır; düğme "Kapat" olur.
 */
@Composable
fun IntroScreen(
    isFirstRun: Boolean,
    onDone: () -> Unit,
    onRequestNotificationsPermission: () -> Unit = {},
    viewModel: IntroViewModel = hiltViewModel(),
) {
    val permissionAsked by viewModel.notificationPermissionAsked.collectAsStateWithLifecycle()
    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(Brush.verticalGradient(listOf(CatOrange, CatOrangeDark))),
    ) {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 28.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            Spacer(Modifier.height(48.dp))
            Text(text = "🐾", fontSize = 64.sp)
            Spacer(Modifier.height(6.dp))
            Text(
                text = "Mama Saati",
                style = MaterialTheme.typography.headlineLarge,
                color = Color.White,
                fontWeight = FontWeight.ExtraBold,
            )
            Spacer(Modifier.height(4.dp))
            Text(
                text = "Mama saati geldi mi? Pati aç kalmasın!",
                style = MaterialTheme.typography.titleMedium,
                color = Color.White.copy(alpha = 0.95f),
                textAlign = TextAlign.Center,
            )

            Spacer(Modifier.height(24.dp))

            InfoRow(
                emoji = "⏰",
                title = "Mama saatlerini sen belirle",
                body = "Sabah, öğle, akşam... kaç öğün istersen. Mama saati gelince telefon seni uyarır.",
            )
            InfoRow(
                emoji = "🍽️",
                title = "Tek dokunuşla işaretle",
                body = "Mamayı verince \"MAMA VERİLDİ\" de; tüm aile anında görsün.",
            )
            InfoRow(
                emoji = "🔔",
                title = "Herkes haberdar olsun",
                body = "Bir üye mama verince ya da \"gördüm\" işaretleyince diğerlerine bildirim gider.",
            )

            Spacer(Modifier.height(18.dp))
            MadeWithLoveNote()
            Spacer(Modifier.height(22.dp))

            Button(
                onClick = {
                    if (isFirstRun) {
                        viewModel.markSeen()
                        // Bildirim izni ilk açılışta bir kez sorulur.
                        if (!permissionAsked) {
                            viewModel.markNotificationPermissionAsked()
                            onRequestNotificationsPermission()
                        }
                    }
                    onDone()
                },
                colors = ButtonDefaults.buttonColors(
                    containerColor = Color.White,
                    contentColor = CatOrangeDark,
                ),
                modifier = Modifier
                    .fillMaxWidth()
                    .height(52.dp),
            ) {
                Text(
                    text = if (isFirstRun) "Başlayalım 🐾" else "Kapat",
                    fontWeight = FontWeight.Bold,
                    fontSize = 17.sp,
                )
            }

            Spacer(Modifier.height(28.dp))
        }
    }
}

@Composable
private fun InfoRow(emoji: String, title: String, body: String) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(vertical = 8.dp),
        verticalAlignment = Alignment.Top,
    ) {
        Text(text = emoji, fontSize = 28.sp)
        Spacer(Modifier.width(14.dp))
        Column {
            Text(
                text = title,
                style = MaterialTheme.typography.titleMedium,
                color = Color.White,
                fontWeight = FontWeight.SemiBold,
            )
            Spacer(Modifier.height(2.dp))
            Text(
                text = body,
                style = MaterialTheme.typography.bodyMedium,
                color = Color.White.copy(alpha = 0.9f),
            )
        }
    }
}

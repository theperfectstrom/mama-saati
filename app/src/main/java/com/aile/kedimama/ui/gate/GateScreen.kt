package com.aile.kedimama.ui.gate

import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.scale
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
import kotlinx.coroutines.delay

/**
 * Açılış (splash) ekranı: uygulama adı + slogan gösterilir, yönlendirme
 * oturum/aile durumuna göre yapılır. Sloganın görülebilmesi için en az
 * [MIN_SPLASH_MS] kadar beklenir. Ortada "kalp atışı" gibi nabız gibi büyüyüp
 * küçülen bir kalp (K3) ve en altta sevgi notu yer alır.
 */
@Composable
fun GateScreen(
    onNavigate: (GateViewModel.Destination) -> Unit,
    viewModel: GateViewModel = hiltViewModel(),
) {
    val state by viewModel.uiState.collectAsStateWithLifecycle()
    var minElapsed by remember { mutableStateOf(false) }

    // K3 – kalp atışı: yumuşak nabız animasyonu.
    val heartBeat = rememberInfiniteTransition(label = "splash")
    val heartScale by heartBeat.animateFloat(
        initialValue = 0.82f,
        targetValue = 1.18f,
        animationSpec = infiniteRepeatable(
            animation = tween(durationMillis = 900, easing = FastOutSlowInEasing),
            repeatMode = RepeatMode.Reverse,
        ),
        label = "heartScale",
    )

    LaunchedEffect(Unit) {
        delay(MIN_SPLASH_MS)
        minElapsed = true
    }

    LaunchedEffect(state.destination, minElapsed) {
        if (minElapsed) state.destination?.let(onNavigate)
    }

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(Brush.verticalGradient(listOf(CatOrange, CatOrangeDark))),
    ) {
        Column(
            modifier = Modifier.fillMaxSize(),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.Center,
        ) {
            Text(text = "🐾", fontSize = 72.sp)
            Spacer(Modifier.height(8.dp))

            Text(
                text = "Mama Saati",
                style = MaterialTheme.typography.headlineLarge,
                color = Color.White,
                fontWeight = FontWeight.ExtraBold,
            )

            Spacer(Modifier.height(18.dp))

            Text(
                text = "❤️",
                fontSize = 46.sp,
                modifier = Modifier.scale(heartScale),
            )

            Spacer(Modifier.height(18.dp))

            Text(
                text = "Mama saati geldi mi?",
                style = MaterialTheme.typography.titleLarge,
                color = Color.White.copy(alpha = 0.95f),
                textAlign = TextAlign.Center,
            )
            Text(
                text = "Pati aç kalmasın!",
                style = MaterialTheme.typography.headlineMedium,
                color = Color.White,
                fontWeight = FontWeight.Bold,
                textAlign = TextAlign.Center,
            )

            Spacer(Modifier.height(32.dp))

            CircularProgressIndicator(
                color = Color.White,
                strokeWidth = 2.dp,
                modifier = Modifier.size(22.dp),
            )
        }

        MadeWithLoveNote(
            modifier = Modifier
                .align(Alignment.BottomCenter)
                .padding(horizontal = 24.dp)
                .padding(bottom = 30.dp),
        )
    }
}

private const val MIN_SPLASH_MS = 1800L

package com.aile.kedimama.ui.update

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.compose.LifecycleResumeEffect
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.aile.kedimama.data.update.AppUpdateInfo
import com.aile.kedimama.ui.theme.CatOrange
import com.aile.kedimama.ui.theme.CatOrangeDark

/**
 * Uygulamanın en dış kabuğu: içeriği çizer ve gerekirse üzerine güncelleme
 * ekranını/pencereyi bindirir. Zorunlu güncellemede içerik kullanılamaz hâle gelir.
 */
@Composable
fun UpdateCoordinator(
    modifier: Modifier = Modifier,
    viewModel: UpdateViewModel = hiltViewModel(),
    content: @Composable () -> Unit,
) {
    val state by viewModel.state.collectAsStateWithLifecycle()

    // Açılışta ve her öne gelişte sürüm denetlenir (zorunlu güncellemeyi yakalar).
    LifecycleResumeEffect(Unit) {
        viewModel.onResume()
        onPauseOrDispose { }
    }

    val forcedFlow = when (val s = state) {
        is UpdateViewModel.State.Forced -> true
        is UpdateViewModel.State.Downloading -> s.forced
        is UpdateViewModel.State.Ready -> s.forced
        is UpdateViewModel.State.Failed -> s.forced
        else -> false
    }
    val isUpdateUi = state is UpdateViewModel.State.Forced ||
        state is UpdateViewModel.State.Downloading ||
        state is UpdateViewModel.State.Ready ||
        state is UpdateViewModel.State.Failed

    Box(modifier.fillMaxSize()) {
        content()

        when {
            state is UpdateViewModel.State.Optional -> {
                val info = (state as UpdateViewModel.State.Optional).info
                UpdateAvailableDialog(
                    info = info,
                    onUpdate = { viewModel.startDownload() },
                    onLater = { viewModel.dismiss() },
                )
            }
            isUpdateUi && forcedFlow -> ForceUpdateScreen(state = state, viewModel = viewModel)
            isUpdateUi -> UpdateProgressDialog(state = state, viewModel = viewModel)
        }
    }
}

@Composable
private fun ForceUpdateScreen(state: UpdateViewModel.State, viewModel: UpdateViewModel) {
    val info = infoOf(state) ?: return
    // Zorunlu güncelleme: sistem geri tuşu yutulur.
    BackHandler(enabled = true) { }

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(Brush.verticalGradient(listOf(CatOrange, CatOrangeDark)))
            // Altta kalan uygulamaya dokunma geçmesini engelle: tüm işaretçi
            // olayları yutulur (düğmeler Main geçişinde önce çalışmaya devam eder).
            .pointerInput(Unit) {
                awaitPointerEventScope {
                    while (true) {
                        awaitPointerEvent(PointerEventPass.Main).changes.forEach { it.consume() }
                    }
                }
            },
        contentAlignment = Alignment.Center,
    ) {
        // İçerik (özellikle uzun sürüm notları) büyük ekran boyutu/yazı tipinde
        // ekrana sığmayabilir. Kaydırılabilir yaparak "Şimdi kur" düğmesinin her
        // cihazda erişilebilir olmasını garanti ediyoruz.
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 28.dp, vertical = 24.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            Text("🐾", fontSize = 56.sp)
            Spacer(Modifier.height(8.dp))
            Text(
                text = "Güncelleme gerekli",
                color = Color.White,
                fontSize = 26.sp,
                fontWeight = FontWeight.Bold,
                textAlign = TextAlign.Center,
            )
            Spacer(Modifier.height(10.dp))
            Text(
                text = "Mama Saati'yi kullanmaya devam etmek için lütfen yeni sürüme güncelleyin.",
                color = Color.White.copy(alpha = 0.92f),
                textAlign = TextAlign.Center,
            )
            Spacer(Modifier.height(18.dp))
            Surface(
                shape = RoundedCornerShape(16.dp),
                color = Color.White.copy(alpha = 0.15f),
            ) {
                Column(
                    modifier = Modifier.padding(horizontal = 18.dp, vertical = 14.dp),
                    horizontalAlignment = Alignment.CenterHorizontally,
                ) {
                    Text(
                        text = "Sürüm ${viewModel.installedVersionName}  →  ${info.versionName}",
                        color = Color.White,
                        fontWeight = FontWeight.SemiBold,
                    )
                    info.notes?.let {
                        Spacer(Modifier.height(6.dp))
                        Text(
                            text = it,
                            color = Color.White.copy(alpha = 0.9f),
                            textAlign = TextAlign.Center,
                            maxLines = 8,
                            overflow = TextOverflow.Ellipsis,
                        )
                    }
                }
            }
            Spacer(Modifier.height(24.dp))

            when (state) {
                is UpdateViewModel.State.Downloading -> {
                    LinearProgressIndicator(
                        progress = { state.progress / 100f },
                        modifier = Modifier.fillMaxWidth(),
                        color = Color.White,
                        trackColor = Color.White.copy(alpha = 0.30f),
                    )
                    Spacer(Modifier.height(10.dp))
                    Text(text = "İndiriliyor… %${state.progress}", color = Color.White)
                }

                is UpdateViewModel.State.Ready -> {
                    if (state.needsPermission) {
                        Text(
                            text = "Kurulum için uygulamaya 'bilinmeyen kaynak' izni vermeniz gerekiyor.",
                            color = Color.White.copy(alpha = 0.92f),
                            textAlign = TextAlign.Center,
                        )
                        Spacer(Modifier.height(12.dp))
                    }
                    Button(
                        onClick = { viewModel.install() },
                        colors = ButtonDefaults.buttonColors(
                            containerColor = Color.White,
                            contentColor = CatOrangeDark,
                        ),
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(52.dp),
                    ) {
                        Text(
                            text = if (state.needsPermission) "İzin ver ve kur" else "Şimdi kur",
                            fontWeight = FontWeight.Bold,
                            fontSize = 16.sp,
                        )
                    }
                }

                is UpdateViewModel.State.Failed -> {
                    Text(state.message, color = Color.White, textAlign = TextAlign.Center)
                    Spacer(Modifier.height(12.dp))
                    Button(
                        onClick = { viewModel.startDownload() },
                        colors = ButtonDefaults.buttonColors(
                            containerColor = Color.White,
                            contentColor = CatOrangeDark,
                        ),
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(52.dp),
                    ) {
                        Text("Tekrar dene", fontWeight = FontWeight.Bold, fontSize = 16.sp)
                    }
                }

                else -> CircularProgressIndicator(color = Color.White)
            }
        }
    }
}

@Composable
private fun UpdateAvailableDialog(
    info: AppUpdateInfo,
    onUpdate: () -> Unit,
    onLater: () -> Unit,
) {
    AlertDialog(
        onDismissRequest = onLater,
        icon = { Text("🐾", fontSize = 32.sp) },
        title = { Text("Yeni sürüm hazır") },
        text = {
            Column {
                Text("Sürüm ${info.versionName} yayında. Güncelleyip yeni özelliklerden yararlanabilirsiniz.")
                info.notes?.let {
                    Spacer(Modifier.height(8.dp))
                    Text(it)
                }
            }
        },
        confirmButton = { TextButton(onClick = onUpdate) { Text("Güncelle") } },
        dismissButton = { TextButton(onClick = onLater) { Text("Sonra") } },
    )
}

@Composable
private fun UpdateProgressDialog(state: UpdateViewModel.State, viewModel: UpdateViewModel) {
    val info = infoOf(state) ?: return
    AlertDialog(
        onDismissRequest = { if (state !is UpdateViewModel.State.Downloading) viewModel.dismiss() },
        icon = { Text("🐾", fontSize = 32.sp) },
        title = { Text("Güncelleniyor") },
        text = {
            Column {
                when (state) {
                    is UpdateViewModel.State.Downloading -> {
                        Text("Yeni sürüm indiriliyor… %${state.progress}")
                        Spacer(Modifier.height(10.dp))
                        LinearProgressIndicator(
                            progress = { state.progress / 100f },
                            modifier = Modifier.fillMaxWidth(),
                        )
                    }

                    is UpdateViewModel.State.Ready ->
                        Text("Sürüm ${info.versionName} indirildi. Kurmak için devam edin.")

                    is UpdateViewModel.State.Failed -> Text(state.message)

                    else -> Text("Sürüm ${info.versionName}")
                }
            }
        },
        confirmButton = {
            when (state) {
                is UpdateViewModel.State.Ready ->
                    TextButton(onClick = { viewModel.install() }) { Text("Kur") }

                is UpdateViewModel.State.Failed ->
                    TextButton(onClick = { viewModel.startDownload() }) { Text("Tekrar dene") }

                else -> Unit
            }
        },
        dismissButton = {
            if (state !is UpdateViewModel.State.Downloading) {
                TextButton(onClick = { viewModel.dismiss() }) { Text("Kapat") }
            }
        },
    )
}

private fun infoOf(state: UpdateViewModel.State): AppUpdateInfo? = when (state) {
    is UpdateViewModel.State.Forced -> state.info
    is UpdateViewModel.State.Downloading -> state.info
    is UpdateViewModel.State.Ready -> state.info
    is UpdateViewModel.State.Failed -> state.info
    else -> null
}

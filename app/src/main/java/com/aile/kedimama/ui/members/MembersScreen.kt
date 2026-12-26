package com.aile.kedimama.ui.members

import android.content.Intent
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
import androidx.compose.material.icons.filled.ContentCopy
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Share
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.aile.kedimama.data.model.Member
import com.aile.kedimama.ui.common.RoleChip
import com.aile.kedimama.ui.theme.StatusUnsynced

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun MembersScreen(
    onBack: () -> Unit,
    onLeftFamily: () -> Unit,
    viewModel: MembersViewModel = hiltViewModel(),
) {
    val state by viewModel.uiState.collectAsStateWithLifecycle()
    val snackbarHost = remember { SnackbarHostState() }
    val clipboard = LocalClipboardManager.current
    val context = LocalContext.current
    var confirmLeave by remember { mutableStateOf(false) }
    var deleteTarget by remember { mutableStateOf<Member?>(null) }

    LaunchedEffect(state.snackbar) {
        state.snackbar?.let {
            snackbarHost.showSnackbar(it)
            viewModel.onSnackbarShown()
        }
    }
    LaunchedEffect(state.error) {
        state.error?.let {
            snackbarHost.showSnackbar(it)
            viewModel.clearError()
        }
    }
    // Ayrılma tamamlanınca aile ekranına dön (Gate zaten yönlendirir).
    LaunchedEffect(state.familyId) {
        if (state.familyId == null && !state.loading) onLeftFamily()
    }

    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text("Üyeler") },
                navigationIcon = {
                    IconButton(onClick = onBack) {
                        Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "Geri")
                    }
                },
            )
        },
        snackbarHost = { SnackbarHost(snackbarHost) },
    ) { padding ->
        LazyColumn(
            modifier = Modifier
                .fillMaxSize()
                .padding(padding),
            contentPadding = androidx.compose.foundation.layout.PaddingValues(16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            if (!state.isCloud) {
                item {
                    Card(
                        colors = CardDefaults.cardColors(
                            containerColor = StatusUnsynced.copy(alpha = 0.15f)
                        ),
                        modifier = Modifier.fillMaxWidth(),
                    ) {
                        Text(
                            "⚠️ Yerel mod: davet kodu bulut (Firebase) yapılandırıldığında çalışır. " +
                                "Şu an yalnızca bu cihazda takip yapılıyor.",
                            style = MaterialTheme.typography.bodySmall,
                            modifier = Modifier.padding(12.dp),
                        )
                    }
                }
            } else {
                item {
                    InviteCodeCard(
                        inviteCode = state.inviteCode,
                        onCopy = {
                            clipboard.setText(AnnotatedString(state.inviteCode))
                        },
                        onShare = {
                            val send = Intent(Intent.ACTION_SEND).apply {
                                type = "text/plain"
                                putExtra(
                                    Intent.EXTRA_TEXT,
                                    "Mama Saati'ye katıl! Davet kodum: ${state.inviteCode}",
                                )
                            }
                            context.startActivity(Intent.createChooser(send, "Davet kodu gönder"))
                        },
                    )
                }
            }

            item {
                Text("Üyeler (${state.members.size})", style = MaterialTheme.typography.titleMedium)
            }

            items(state.members, key = { it.uid }) { member ->
                MemberRow(
                    member = member,
                    isSelf = member.uid == state.currentUid,
                    canDelete = canDeleteMember(state.isOwner, state.currentUid, member.uid),
                    onDelete = { deleteTarget = member },
                )
            }

            item {
                Spacer(Modifier.height(8.dp))
                OutlinedButton(
                    onClick = { confirmLeave = true },
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    Text("Aileden Ayrıl")
                }
            }
        }
    }

    if (confirmLeave) {
        AlertDialog(
            onDismissRequest = { confirmLeave = false },
            title = { Text("Aileden ayrıl") },
            text = { Text("Bu aileden ayrılmak istediğinize emin misiniz? Öğün kayıtları bu cihazda kalır, aile grubundan çıkarsınız.") },
            confirmButton = {
                TextButton(
                    onClick = {
                        confirmLeave = false
                        viewModel.leaveFamily()
                    },
                ) { Text("Ayrıl", color = MaterialTheme.colorScheme.error) }
            },
            dismissButton = { TextButton(onClick = { confirmLeave = false }) { Text("Vazgeç") } },
        )
    }

    deleteTarget?.let { member ->
        AlertDialog(
            onDismissRequest = { deleteTarget = null },
            title = { Text("Hesabı sil") },
            text = {
                Text(
                    "${member.displayName} adlı kullanıcının hesabı silinsin mi?\n\n" +
                        "Bu işlem geri alınamaz. Kullanıcının aile üyeliği ve " +
                        "Firebase hesabı kalıcı olarak silinir."
                )
            },
            confirmButton = {
                TextButton(
                    onClick = {
                        viewModel.deleteMember(member)
                        deleteTarget = null
                    },
                ) { Text("Hesabı sil", color = MaterialTheme.colorScheme.error) }
            },
            dismissButton = { TextButton(onClick = { deleteTarget = null }) { Text("Vazgeç") } },
        )
    }
}

@Composable
private fun InviteCodeCard(
    inviteCode: String,
    onCopy: () -> Unit,
    onShare: () -> Unit,
) {
    Card(
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.primaryContainer),
        modifier = Modifier.fillMaxWidth(),
    ) {
        Column(Modifier.padding(16.dp)) {
            Text("Davet Kodu", style = MaterialTheme.typography.labelLarge)
            Spacer(Modifier.height(4.dp))
            Text(
                inviteCode,
                style = MaterialTheme.typography.headlineMedium,
                fontWeight = FontWeight.Bold,
            )
            Spacer(Modifier.height(4.dp))
            Text(
                "Aile üyeleri bu kodu \"Davet Koduyla Katıl\" bölümünde girerek gruba katılabilir.",
                style = MaterialTheme.typography.bodySmall,
            )
            Spacer(Modifier.height(10.dp))
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                OutlinedButton(onClick = onCopy) {
                    Icon(Icons.Filled.ContentCopy, contentDescription = null)
                    Spacer(Modifier.width(6.dp))
                    Text("Kopyala")
                }
                OutlinedButton(onClick = onShare) {
                    Icon(Icons.Filled.Share, contentDescription = null)
                    Spacer(Modifier.width(6.dp))
                    Text("Paylaş")
                }
            }
        }
    }
}

@Composable
private fun MemberRow(
    member: Member,
    isSelf: Boolean,
    canDelete: Boolean,
    onDelete: () -> Unit,
) {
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
                    buildString {
                        append(member.displayName)
                        if (isSelf) append(" (sen)")
                    },
                    style = MaterialTheme.typography.bodyLarge,
                    fontWeight = FontWeight.Medium,
                )
                RoleChip(if (member.isOwner) "Sahip" else "Üye", member.isOwner)
            }
            if (canDelete) {
                IconButton(onClick = onDelete) {
                    Icon(
                        Icons.Filled.Delete,
                        contentDescription = "Hesabı sil",
                        tint = MaterialTheme.colorScheme.error,
                    )
                }
            }
        }
    }
}

/**
 * "Hesabı sil" düğmesinin gösterilip gösterilmeyeceği: yalnızca aile sahibi ve
 * **kendisi dışındaki** üyeler için. Sahip kendi hesabını bu yolla silemez.
 *
 * Bu yalnızca arayüz kolaylığıdır; asıl yetki sunucuda (callable Cloud Function)
 * ve Firestore güvenlik kurallarında doğrulanır.
 */
internal fun canDeleteMember(isOwner: Boolean, currentUid: String, memberUid: String): Boolean =
    isOwner && memberUid != currentUid
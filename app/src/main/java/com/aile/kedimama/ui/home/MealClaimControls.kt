package com.aile.kedimama.ui.home

import androidx.compose.foundation.layout.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import com.aile.kedimama.data.model.Meal
import com.aile.kedimama.data.model.MealClaim
import com.aile.kedimama.data.model.MealStatus

@Composable
fun MealClaimControls(meal:Meal,claim:MealClaim?,currentUid:String,cloud:Boolean,fresh:Boolean,busy:Boolean,nowMillis:Long,onClaim:()->Unit,onRelease:()->Unit) {
    if(meal.status==MealStatus.FED)return
    val active=claim?.takeIf { it.active(nowMillis,meal) }
    var confirm by remember(meal.id) { mutableStateOf(false) }
    Column(verticalArrangement=Arrangement.spacedBy(4.dp)) {
        Spacer(Modifier.height(8.dp))
        when {
            !cloud -> Text("Ortak üstlenme için bulut bağlantısı gerekir.",style=MaterialTheme.typography.bodySmall)
            !fresh -> Text("Üstlenme bilgisi doğrulanıyor · internet bağlantısı gerekir.",style=MaterialTheme.typography.bodySmall)
            active!=null -> {
                Text((if(active.uid==currentUid)"Sen üstlendin" else "${active.name} üstlendi")+" · yaklaşık ${active.minutesRemaining(nowMillis)} dk kaldı",style=MaterialTheme.typography.bodyMedium)
                if(active.uid==currentUid)OutlinedButton(onClick=onRelease,enabled=!busy) { Text(if(busy)"Bekleyin…" else "Üstlenmeyi bırak") }
                else Text("Mama vermeden önce üstlenen kişiyle kontrol edin.",style=MaterialTheme.typography.bodySmall)
            }
        }
        if(active==null)OutlinedButton(onClick={confirm=true},enabled=cloud && fresh && !busy && !meal.pendingSync,modifier=Modifier.fillMaxWidth()) {
            Text(if(busy)"Sunucu onayı bekleniyor…" else "Mamayı ben vereceğim · 10 dk")
        }
    }
    if(confirm)AlertDialog(onDismissRequest={confirm=false},title={Text("Bu öğünü üstlen?")},
        text={Text("10 dakika boyunca üstlendiğin ailede görünür. Bu işlem mama verildi sayılmaz. Aile üyelerinin güncel sürümü kullanması gerekir.")},
        confirmButton={TextButton(onClick={confirm=false;onClaim()}){Text("Üstlen")}},
        dismissButton={TextButton(onClick={confirm=false}){Text("Vazgeç")}})
}

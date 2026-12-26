package com.aile.kedimama.ui.settings

import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.Build
import android.provider.Settings
import androidx.compose.foundation.layout.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import com.aile.kedimama.data.model.PetSpecies
import com.aile.kedimama.notify.ChannelHealth
import com.aile.kedimama.notify.NotificationHealth

@Composable
fun NotificationHealthCard(species:PetSpecies,familyNotificationsEnabled:Boolean) {
    val context=LocalContext.current
    val lifecycle=LocalLifecycleOwner.current.lifecycle
    var snapshot by remember(species) { mutableStateOf(NotificationHealth.read(context,species)) }
    var message by remember { mutableStateOf<String?>(null) }
    fun refresh() { snapshot=NotificationHealth.read(context,species) }
    fun open(intent:Intent) {
        message=null
        try { context.startActivity(intent) }
        catch (_:Exception) {
            try { context.startActivity(Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS,Uri.parse("package:${context.packageName}"))) }
            catch (_:Exception) { message="Telefon ayarlarını açıp Mama Saati izinlerini kontrol edin." }
        }
    }
    fun appSettings()=Intent(Settings.ACTION_APP_NOTIFICATION_SETTINGS).putExtra(Settings.EXTRA_APP_PACKAGE,context.packageName)
    DisposableEffect(lifecycle,species) {
        val observer=LifecycleEventObserver { _,event -> if(event==Lifecycle.Event.ON_RESUME)refresh() }
        lifecycle.addObserver(observer)
        onDispose { lifecycle.removeObserver(observer) }
    }
    Card(Modifier.fillMaxWidth()) {
        Column(Modifier.padding(16.dp),verticalArrangement=Arrangement.spacedBy(10.dp)) {
            Text("Bildirim sağlık kontrolü",style=MaterialTheme.typography.titleMedium)
            Text("Bu telefonun ayarları kontrol edilir. Açık izinler, internetten bildirim teslim edildiği anlamına gelmez.",style=MaterialTheme.typography.bodySmall)
            HealthLine("Bildirim izni",if(snapshot.appAllowed)"Açık" else "Kapalı",snapshot.appAllowed)
            OutlinedButton(onClick={open(appSettings())},modifier=Modifier.fillMaxWidth()) { Text("Bildirim ayarlarını aç") }
            HealthLine("Aile bildirim tercihi",if(familyNotificationsEnabled)"Açık" else "Kapalı · aşağıdan açabilirsiniz",familyNotificationsEnabled)
            snapshot.channels.forEach { row ->
                val status=when(row.state) {
                    ChannelHealth.READY -> "Kanal açık · ses tanımlı"
                    ChannelHealth.SILENT -> "Kanal sessiz veya düşük öncelikli"
                    ChannelHealth.BLOCKED -> "Kanal kapalı"
                    ChannelHealth.MISSING -> "Kanal bulunamadı"
                    ChannelHealth.APP_BLOCKED -> "Uygulama bildirim izni kapalı"
                }
                HealthLine(row.label,status,row.state==ChannelHealth.READY)
                TextButton(onClick={open(Intent(Settings.ACTION_CHANNEL_NOTIFICATION_SETTINGS)
                    .putExtra(Settings.EXTRA_APP_PACKAGE,context.packageName).putExtra(Settings.EXTRA_CHANNEL_ID,row.id))}) {
                    Text("${row.label} kanalını aç")
                }
            }
            HealthLine("Kesin alarm",if(snapshot.exactAlarmAllowed)"İzin açık" else "İzin kapalı · hatırlatmalar gecikebilir",snapshot.exactAlarmAllowed)
            if(Build.VERSION.SDK_INT>=31 && !snapshot.exactAlarmAllowed) {
                OutlinedButton(onClick={open(Intent(Settings.ACTION_REQUEST_SCHEDULE_EXACT_ALARM,Uri.parse("package:${context.packageName}")))},modifier=Modifier.fillMaxWidth()) { Text("Alarm iznini aç") }
            }
            HealthLine("Pil optimizasyonu",if(snapshot.batteryUnrestricted)"Kısıtlama dışında" else "Optimizasyona tabi · arka planı etkileyebilir",snapshot.batteryUnrestricted)
            OutlinedButton(onClick={open(Intent(Settings.ACTION_IGNORE_BATTERY_OPTIMIZATION_SETTINGS))},modifier=Modifier.fillMaxWidth()) { Text("Pil ayarlarını aç") }
            HealthLine("Bildirim ses düzeyi",if(snapshot.notificationVolume>0)"Sıfırdan büyük" else "Sessizde",snapshot.notificationVolume>0)
            HealthLine("Rahatsız etmeyin",if(snapshot.doNotDisturb)"Etkin · sesi sınırlayabilir" else "Kapalı",!snapshot.doNotDisturb)
            Text("Üreticinin otomatik başlatma kısıtlaması ayrıca kontrol edilmelidir; uygulama bu ayarı kesin olarak okuyamaz.",style=MaterialTheme.typography.bodySmall)
            OutlinedButton(onClick={open(Intent(Settings.ACTION_SOUND_SETTINGS))},modifier=Modifier.fillMaxWidth()) { Text("Ses ayarlarını aç") }
            Button(onClick={message=NotificationHealth.test(context,species);refresh()},modifier=Modifier.fillMaxWidth()) { Text("Bu telefonda test et") }
            Text("Bu test yalnız bu telefonda çalışır. Aileye ulaşmayı sınamak için mevcut aile testi kullanılır.",style=MaterialTheme.typography.bodySmall)
            message?.let { Text(it,style=MaterialTheme.typography.bodySmall) }
            TextButton(onClick={refresh();message=null}) { Text("Durumu yeniden kontrol et") }
        }
    }
}

@Composable
private fun HealthLine(title:String,status:String,ready:Boolean) {
    Column {
        Text(title,style=MaterialTheme.typography.labelLarge)
        Text((if(ready)"✓ " else "• ")+status,style=MaterialTheme.typography.bodySmall,
            color=if(ready)MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant)
    }
}

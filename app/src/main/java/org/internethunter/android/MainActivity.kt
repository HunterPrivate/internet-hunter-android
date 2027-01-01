package org.internethunter.android

import android.Manifest
import android.content.Intent
import android.net.VpnService
import android.os.Build
import android.os.Bundle
import android.widget.Toast
import androidx.activity.ComponentActivity
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.compose.setContent
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Download
import androidx.compose.material.icons.filled.FolderOpen
import androidx.compose.material.icons.filled.Lock
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Security
import androidx.compose.material.icons.filled.SignalCellularAlt
import androidx.compose.material.icons.filled.Stop
import androidx.compose.material.icons.filled.WifiTethering
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Divider
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.content.ContextCompat
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.withContext
import kotlinx.coroutines.launch
import org.internethunter.android.profiles.ProfileConfigParser
import org.internethunter.android.profiles.ProfileRecord
import org.internethunter.android.vpn.HunterVpnService
import java.io.ByteArrayOutputStream

private val Night = Color(0xFF07110E)
private val Panel = Color(0xFF102019)
private val Panel2 = Color(0xFF142820)
private val Mint = Color(0xFF69F0AE)
private val TextMain = Color(0xFFE7F3EC)
private val TextSoft = Color(0xFF9AB4A5)
private val Danger = Color(0xFFFF7B72)

class MainActivity : ComponentActivity() {
    private var pendingProfileId: String? = null

    private val vpnPermission = registerForActivityResult(ActivityResultContracts.StartActivityForResult()) { result ->
        val id = pendingProfileId
        pendingProfileId = null
        if (result.resultCode == RESULT_OK && id != null) startTunnel(id)
        else Toast.makeText(this, "مجوز VPN داده نشد", Toast.LENGTH_SHORT).show()
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        if (Build.VERSION.SDK_INT >= 33) {
            registerForActivityResult(ActivityResultContracts.RequestPermission()) {}.launch(Manifest.permission.POST_NOTIFICATIONS)
        }
        setContent { InternetHunterScreen(onConnect = ::requestConnect, onDisconnect = ::disconnect) }
    }

    private fun requestConnect(id: String) {
        val prepareIntent = VpnService.prepare(this)
        if (prepareIntent != null) {
            pendingProfileId = id
            vpnPermission.launch(prepareIntent)
        } else startTunnel(id)
    }

    private fun startTunnel(id: String) {
        val intent = Intent(this, HunterVpnService::class.java).apply {
            action = HunterVpnService.ACTION_CONNECT
            putExtra(HunterVpnService.EXTRA_PROFILE_ID, id)
        }
        ContextCompat.startForegroundService(this, intent)
    }

    private fun disconnect() {
        val intent = Intent(this, HunterVpnService::class.java).setAction(HunterVpnService.ACTION_DISCONNECT)
        startService(intent)
    }
}

@Composable
private fun InternetHunterScreen(onConnect: (String) -> Unit, onDisconnect: () -> Unit) {
    val context = LocalContext.current
    val app = context.applicationContext as InternetHunterApplication
    val store = app.profileStore
    val runtime = remember { context.getSharedPreferences(HunterVpnService.PREFS_RUNTIME, 0) }
    var profiles by remember { mutableStateOf(store.list()) }
    var selectedId by remember { mutableStateOf(profiles.firstOrNull()?.id) }
    var connected by remember { mutableStateOf(runtime.getBoolean(HunterVpnService.KEY_CONNECTED, false)) }
    var currentId by remember { mutableStateOf(runtime.getString(HunterVpnService.KEY_PROFILE_ID, null)) }
    var statusMessage by remember { mutableStateOf(runtime.getString(HunterVpnService.KEY_MESSAGE, "آماده برای اتصال") ?: "آماده برای اتصال") }
    var latency by remember { mutableStateOf(runtime.getLong(HunterVpnService.KEY_LATENCY, -1L)) }
    var showImport by remember { mutableStateOf(false) }
    var importText by remember { mutableStateOf("") }
    var importError by remember { mutableStateOf<String?>(null) }
    var isImporting by remember { mutableStateOf(false) }
    var showDeleteId by remember { mutableStateOf<String?>(null) }
    val scope = rememberCoroutineScope()

    LaunchedEffect(Unit) {
        while (true) {
            profiles = store.list()
            connected = runtime.getBoolean(HunterVpnService.KEY_CONNECTED, false)
            currentId = runtime.getString(HunterVpnService.KEY_PROFILE_ID, null)
            statusMessage = runtime.getString(HunterVpnService.KEY_MESSAGE, "آماده برای اتصال") ?: "آماده برای اتصال"
            latency = runtime.getLong(HunterVpnService.KEY_LATENCY, -1L)
            val updatedAt = runtime.getLong(HunterVpnService.KEY_UPDATED_AT, 0L)
            if ((connected || currentId != null) && System.currentTimeMillis() - updatedAt > 35_000L) {
                connected = false
                currentId = null
                statusMessage = "وضعیت سرویس قدیمی بود؛ اتصال فعال تأیید نشد"
                latency = -1L
                runtime.edit()
                    .putBoolean(HunterVpnService.KEY_CONNECTED, false)
                    .remove(HunterVpnService.KEY_PROFILE_ID)
                    .putString(HunterVpnService.KEY_MESSAGE, statusMessage)
                    .putLong(HunterVpnService.KEY_LATENCY, -1L)
                    .putLong(HunterVpnService.KEY_UPDATED_AT, System.currentTimeMillis())
                    .apply()
            }
            if (selectedId == null || profiles.none { it.id == selectedId }) selectedId = profiles.firstOrNull()?.id
            delay(1_200)
        }
    }

    val filePicker = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri != null) {
            runCatching {
                context.contentResolver.openInputStream(uri)?.use { stream ->
                    val output = ByteArrayOutputStream()
                    val chunk = ByteArray(8 * 1024)
                    var total = 0
                    while (true) {
                        val count = stream.read(chunk)
                        if (count < 0) break
                        total += count
                        require(total <= 2 * 1024 * 1024) { "فایل کانفیگ بیشتر از ۲ مگابایت است" }
                        output.write(chunk, 0, count)
                    }
                    String(output.toByteArray(), Charsets.UTF_8)
                } ?: error("فایل خوانده نشد")
            }.onSuccess { content ->
                importText = content
                showImport = true
            }.onFailure { importError = "خواندن فایل ناموفق بود" }
        }
    }

    MaterialTheme(colorScheme = MaterialTheme.colorScheme.copy(
        primary = Mint, onPrimary = Night, secondary = Color(0xFF80CBC4),
        background = Night, surface = Panel, onSurface = TextMain,
        onBackground = TextMain, error = Danger,
    )) {
        androidx.compose.runtime.CompositionLocalProvider(LocalLayoutDirection provides LayoutDirection.Rtl) {
            Surface(modifier = Modifier.fillMaxSize(), color = Night) {
                LazyColumn(
                    modifier = Modifier.fillMaxSize().background(Brush.verticalGradient(listOf(Color(0xFF10271D), Night, Night))),
                    contentPadding = androidx.compose.foundation.layout.PaddingValues(20.dp),
                    verticalArrangement = Arrangement.spacedBy(14.dp),
                ) {
                    item {
                        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.SpaceBetween, modifier = Modifier.fillMaxWidth()) {
                            Column {
                                Text("INTERNET HUNTER", color = Mint, fontSize = 12.sp, fontWeight = FontWeight.Bold, letterSpacing = 2.sp)
                                Text("مدیریت هوشمند اتصال", color = TextMain, fontSize = 23.sp, fontWeight = FontWeight.ExtraBold)
                            }
                            Box(Modifier.size(48.dp).background(Color(0xFF183B2A), CircleShape), contentAlignment = Alignment.Center) {
                                Icon(Icons.Default.Security, contentDescription = null, tint = Mint, modifier = Modifier.size(27.dp))
                            }
                        }
                    }
                    item {
                        ConnectionCard(connected, statusMessage, latency, currentId?.let { id -> profiles.firstOrNull { it.id == id }?.name })
                    }
                    item {
                        Row(horizontalArrangement = Arrangement.spacedBy(10.dp), modifier = Modifier.fillMaxWidth()) {
                            Button(
                                onClick = { selectedId?.let(onConnect) }, enabled = selectedId != null && !connected && currentId == null,
                                modifier = Modifier.weight(1f).height(52.dp), shape = RoundedCornerShape(16.dp),
                                colors = ButtonDefaults.buttonColors(containerColor = Mint, contentColor = Night),
                            ) {
                                Icon(Icons.Default.PlayArrow, contentDescription = null)
                                Text("اتصال", fontWeight = FontWeight.Bold)
                            }
                            OutlinedButton(
                                onClick = onDisconnect, enabled = connected || currentId != null,
                                modifier = Modifier.weight(1f).height(52.dp), shape = RoundedCornerShape(16.dp),
                            ) {
                                Icon(Icons.Default.Stop, contentDescription = null)
                                Text("قطع اتصال")
                            }
                        }
                    }
                    item {
                        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.SpaceBetween, modifier = Modifier.fillMaxWidth()) {
                            Column {
                                Text("پروفایل‌های اتصال", color = TextMain, fontWeight = FontWeight.Bold, fontSize = 18.sp)
                                Text("کانفیگ‌ها روی دستگاه رمزنگاری می‌شوند", color = TextSoft, fontSize = 11.sp)
                            }
                            FilledTonalButton(onClick = { showImport = true; importText = "" }) {
                                Icon(Icons.Default.Add, contentDescription = null)
                                Text("افزودن")
                            }
                        }
                    }
                    if (profiles.isEmpty()) {
                        item {
                            Card(colors = CardDefaults.cardColors(containerColor = Panel), shape = RoundedCornerShape(18.dp)) {
                                Column(Modifier.fillMaxWidth().padding(20.dp), horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(8.dp)) {
                                    Icon(Icons.Default.WifiTethering, contentDescription = null, tint = TextSoft, modifier = Modifier.size(36.dp))
                                    Text("هنوز کانفیگی اضافه نشده", color = TextMain, fontWeight = FontWeight.Bold)
                                    Text("لینک کانفیگ یا فایل JSON کامل sing-box را وارد کن.", color = TextSoft, fontSize = 12.sp)
                                    Text("برنامه سرور رایگان یا اتصال تضمینی ارائه نمی‌کند.", color = Danger, fontSize = 11.sp)
                                    OutlinedButton(onClick = { showImport = true }) { Text("وارد کردن کانفیگ") }
                                }
                            }
                        }
                    } else {
                        items(profiles, key = { it.id }) { profile ->
                            ProfileCard(
                                profile = profile,
                                selected = selectedId == profile.id,
                                active = currentId == profile.id,
                                canDelete = currentId != profile.id,
                                onSelect = { selectedId = profile.id },
                                onDelete = { showDeleteId = profile.id },
                            )
                        }
                    }
                    item {
                        Card(colors = CardDefaults.cardColors(containerColor = Panel2), shape = RoundedCornerShape(16.dp)) {
                            Column(Modifier.fillMaxWidth().padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                                Row(verticalAlignment = Alignment.CenterVertically) {
                                    Icon(Icons.Default.Lock, contentDescription = null, tint = Mint, modifier = Modifier.size(18.dp))
                                    Text("  امنیت و مسیر اضطراری", color = TextMain, fontWeight = FontWeight.Bold)
                                }
                                Text("پروفایل‌ها با کلید Android Keystore رمزنگاری می‌شوند. برای Tor Browser یا Psiphon ابتدا اتصال Internet Hunter را قطع کن؛ اندروید در هر پروفایل کاربری فقط یک VPN تمام‌دستگاه را هم‌زمان فعال می‌کند.", color = TextSoft, fontSize = 12.sp)
                                OutlinedButton(
                                    onClick = { context.startActivity(Intent(Intent.ACTION_VIEW, android.net.Uri.parse("https://support.torproject.org/fa/tor-browser/circumvention/connecting-from-censored-regions/"))) },
                                    modifier = Modifier.fillMaxWidth(),
                                ) {
                                    Icon(Icons.Default.Download, contentDescription = null)
                                    Text("راهنمای پل‌های Tor برای ایران")
                                }
                                Text("در راهنمای Tor، WebTunnel، obfs4 و Snowflake را بررسی کن. اگر Telegram در دسترس نبود، راهنمای رسمی روش درخواست پل از طریق ایمیل را هم توضیح می‌دهد.", color = TextSoft, fontSize = 11.sp)
                                OutlinedButton(
                                    onClick = { context.startActivity(Intent(Intent.ACTION_VIEW, android.net.Uri.parse("https://psiphon.ca/download.html"))) },
                                    modifier = Modifier.fillMaxWidth(),
                                ) { Text("دریافت Psiphon رسمی") }
                                Divider(color = Color(0xFF294236))
                                Text("ارتباط اضطراری بدون اینترنت عمومی", color = TextMain, fontWeight = FontWeight.Bold)
                                Text("Briar می‌تواند پیام‌ها را نزدیک‌برد از راه Bluetooth یا Wi-Fi همگام کند. این ابزار اینترنت عمومی ایجاد نمی‌کند.", color = TextSoft, fontSize = 11.sp)
                                OutlinedButton(
                                    onClick = { context.startActivity(Intent(Intent.ACTION_VIEW, android.net.Uri.parse("https://briarproject.org/"))) },
                                    modifier = Modifier.fillMaxWidth(),
                                ) { Text("Briar · پیام‌رسان اضطراری") }
                                Text("Meshtastic به رادیوی LoRa سازگار نیاز دارد؛ نصب برنامه به‌تنهایی شبکه رادیویی نمی‌سازد.", color = TextSoft, fontSize = 11.sp)
                                OutlinedButton(
                                    onClick = { context.startActivity(Intent(Intent.ACTION_VIEW, android.net.Uri.parse("https://meshtastic.org/downloads/"))) },
                                    modifier = Modifier.fillMaxWidth(),
                                ) { Text("Meshtastic · شبکه مش رادیویی") }
                            }
                        }
                    }
                    item {
                        Text("نسخه 0.1.0 · Android 8 تا 17 · یک تونل VPN فعال در هر پروفایل کاربری", color = TextSoft, fontSize = 10.sp, modifier = Modifier.fillMaxWidth())
                    }
                }
            }
        }
    }

    if (showImport) {
        AlertDialog(
            onDismissRequest = { showImport = false; importError = null },
            title = { Text("افزودن کانفیگ") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text("لینک‌های VLESS، VMess، Trojan، Hysteria2، TUIC، Shadowsocks یا JSON کامل sing-box را وارد کن.", fontSize = 12.sp)
                    OutlinedTextField(
                        value = importText,
                        onValueChange = { if (it.length <= 2 * 1024 * 1024) importText = it; importError = null },
                        modifier = Modifier.fillMaxWidth(), minLines = 4, maxLines = 8,
                        placeholder = { Text("vless://… یا { \"outbounds\": […] }") },
                    )
                    importError?.let { Text(it, color = Danger, fontSize = 12.sp) }
                    OutlinedButton(onClick = { filePicker.launch(arrayOf("application/json", "text/plain", "*/*")) }, modifier = Modifier.fillMaxWidth()) {
                        Icon(Icons.Default.FolderOpen, contentDescription = null)
                        Text("انتخاب فایل کانفیگ")
                    }
                }
            },
            confirmButton = {
                TextButton(onClick = {
                    val payload = importText
                    if (isImporting) return@TextButton
                    isImporting = true
                    scope.launch {
                        val result = runCatching {
                            withContext(Dispatchers.IO) {
                                val imported = ProfileConfigParser.parse(payload)
                                var nextPriority = (store.list().size + 1) * 10
                                imported.forEach { profile ->
                                    store.save(profile, nextPriority)
                                    nextPriority += 10
                                }
                                imported to store.list()
                            }
                        }
                        result.onSuccess { (imported, updatedProfiles) ->
                            profiles = updatedProfiles
                            selectedId = profiles.firstOrNull()?.id
                            showImport = false
                            importText = ""
                            importError = null
                            Toast.makeText(context, "${imported.size} پروفایل وارد شد", Toast.LENGTH_SHORT).show()
                        }.onFailure { importError = it.message ?: "کانفیگ معتبر نیست" }
                        isImporting = false
                    }
                }, enabled = importText.isNotBlank() && !isImporting) {
                    if (isImporting) CircularProgressIndicator(modifier = Modifier.size(16.dp), strokeWidth = 2.dp)
                    else Text("ذخیره پروفایل")
                }
            },
            dismissButton = { TextButton(onClick = { showImport = false }) { Text("انصراف") } },
            containerColor = Panel,
            titleContentColor = TextMain,
            textContentColor = TextSoft,
        )
    }

    showDeleteId?.let { id ->
        val target = profiles.firstOrNull { it.id == id }
        AlertDialog(
            onDismissRequest = { showDeleteId = null },
            title = { Text("حذف پروفایل؟") },
            text = { Text("${target?.name ?: "این پروفایل"} از دستگاه حذف می‌شود.") },
            confirmButton = { TextButton(onClick = {
                if (runtime.getString(HunterVpnService.KEY_PROFILE_ID, null) == id) {
                    Toast.makeText(context, "ابتدا اتصال این مسیر را قطع کن.", Toast.LENGTH_SHORT).show()
                } else {
                    store.delete(id)
                    profiles = store.list()
                    if (selectedId == id) selectedId = profiles.firstOrNull()?.id
                }
                showDeleteId = null
            }) { Text("حذف", color = Danger) } },
            dismissButton = { TextButton(onClick = { showDeleteId = null }) { Text("لغو") } },
            containerColor = Panel,
        )
    }
}

@Composable
private fun ConnectionCard(connected: Boolean, message: String, latency: Long, activeName: String?) {
    Card(colors = CardDefaults.cardColors(containerColor = Panel), shape = RoundedCornerShape(22.dp)) {
        Column(Modifier.fillMaxWidth().padding(18.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.SpaceBetween, modifier = Modifier.fillMaxWidth()) {
                Text("وضعیت شبکه", color = TextSoft, fontSize = 12.sp)
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    Box(Modifier.size(8.dp).background(if (connected) Mint else Color(0xFFFFC46B), CircleShape))
                    Text(if (connected) "اتصال تأییدشده" else "آفلاین / تأییدنشده", color = if (connected) Mint else Color(0xFFFFC46B), fontSize = 11.sp, fontWeight = FontWeight.Bold)
                }
            }
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(14.dp)) {
                Box(Modifier.size(66.dp).background(if (connected) Color(0xFF174B34) else Color(0xFF382B1D), CircleShape), contentAlignment = Alignment.Center) {
                    Icon(if (connected) Icons.Default.CheckCircle else Icons.Default.SignalCellularAlt,
                        contentDescription = null, tint = if (connected) Mint else Color(0xFFFFC46B), modifier = Modifier.size(34.dp))
                }
                Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    Text(message, color = TextMain, fontWeight = FontWeight.Bold, fontSize = 16.sp)
                    Text(activeName?.let { "مسیر فعال: $it" } ?: "هیچ مسیر فعالی انتخاب نشده", color = TextSoft, fontSize = 11.sp)
                }
            }
            Divider(color = Color(0xFF294236))
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.SpaceBetween, modifier = Modifier.fillMaxWidth()) {
                Text("پاسخ HTTPS", color = TextSoft, fontSize = 11.sp)
                Text(if (connected && latency >= 0) "$latency ms" else "—", color = if (connected) Mint else TextSoft, fontWeight = FontWeight.Bold)
            }
        }
    }
}

@Composable
private fun ProfileCard(profile: ProfileRecord, selected: Boolean, active: Boolean, canDelete: Boolean, onSelect: () -> Unit, onDelete: () -> Unit) {
    Card(
        modifier = Modifier.fillMaxWidth().clickable(onClick = onSelect),
        colors = CardDefaults.cardColors(containerColor = if (selected) Color(0xFF183629) else Panel),
        shape = RoundedCornerShape(16.dp),
    ) {
        Row(Modifier.fillMaxWidth().padding(14.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            Box(Modifier.size(38.dp).background(if (active) Color(0xFF245A3D) else Panel2, CircleShape), contentAlignment = Alignment.Center) {
                Icon(if (active) Icons.Default.CheckCircle else Icons.Default.WifiTethering,
                    contentDescription = null, tint = if (active) Mint else TextSoft, modifier = Modifier.size(20.dp))
            }
            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(3.dp)) {
                Text(profile.name, color = TextMain, fontWeight = FontWeight.Bold, maxLines = 1, overflow = TextOverflow.Ellipsis)
                Text("${profile.protocol.uppercase()}  ·  اولویت ${profile.priority}", color = TextSoft, fontSize = 10.sp)
            }
            if (selected) Text("انتخاب‌شده", color = Mint, fontSize = 10.sp)
            Icon(androidx.compose.material.icons.Icons.Default.Delete, contentDescription = "حذف",
                tint = if (canDelete) TextSoft else TextSoft.copy(alpha = 0.3f),
                modifier = Modifier.size(19.dp).then(if (canDelete) Modifier.clickable(onClick = onDelete) else Modifier))
        }
    }
}

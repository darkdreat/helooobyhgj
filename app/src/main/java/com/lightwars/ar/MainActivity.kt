package com.lightwars.ar

import android.Manifest
import android.content.pm.PackageManager
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.camera.core.CameraSelector
import androidx.camera.core.Preview
import androidx.camera.core.ImageAnalysis
import androidx.camera.lifecycle.ProcessCameraProvider
import androidx.camera.view.PreviewView
import androidx.compose.foundation.background
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.core.content.ContextCompat
import androidx.core.view.WindowCompat
import androidx.core.view.WindowInsetsCompat
import androidx.core.view.WindowInsetsControllerCompat
import androidx.lifecycle.compose.LocalLifecycleOwner
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import java.util.concurrent.Executors
import com.google.mlkit.vision.pose.PoseLandmark
import android.os.Handler
import android.os.Looper
import kotlin.math.roundToInt

private val Ink = Color(0xFF08090B)
private val Panel = Color(0xFF17191E)
private val Red = Color(0xFFE53945)
private val White = Color(0xFFF4F4F5)

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        requestedOrientation = android.content.pm.ActivityInfo.SCREEN_ORIENTATION_LANDSCAPE
        // Android 11+ ve targetSdk 35 için güncel tam ekran (immersive) yöntemi.
        WindowCompat.setDecorFitsSystemWindows(window, false)
        WindowInsetsControllerCompat(window, window.decorView).apply {
            hide(WindowInsetsCompat.Type.systemBars())
            systemBarsBehavior = WindowInsetsControllerCompat.BEHAVIOR_SHOW_TRANSIENT_BARS_BY_SWIPE
        }
        setContent { LightWarsApp() }
    }
}

@Composable
private fun LightWarsApp() {
    val context = LocalContext.current
    var page by remember { mutableStateOf("home") }
    var selectedMode by remember { mutableStateOf("BOT") }
    var targetPage by remember { mutableStateOf("game") }
    var lanHost by remember { mutableStateOf<LanMatchHost?>(null) }
    var cameraGranted by remember {
        mutableStateOf(ContextCompat.checkSelfPermission(context, Manifest.permission.CAMERA) == PackageManager.PERMISSION_GRANTED)
    }
    var denied by remember { mutableStateOf(false) }
    val permissionLauncher = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) {
        cameraGranted = it
        denied = !it
        if (it) page = targetPage
    }
    MaterialTheme(colorScheme = darkColorScheme(primary = Red, background = Ink, surface = Panel, onPrimary = White, onBackground = White, onSurface = White)) {
        when (page) {
            "home" -> HomeScreen(
                onPlay = { mode ->
                    selectedMode = mode
                    targetPage = if (mode == "BOT") "game" else "lan"
                    if (cameraGranted) page = targetPage else permissionLauncher.launch(Manifest.permission.CAMERA)
                },
                onSettings = { page = "settings" },
                onControls = { page = "controls" }
            )
            "settings" -> SettingsScreen(onBack = { page = "home" })
            "controls" -> ControlEditor(onBack = { page = "home" })
            "lan" -> LanLobbyScreen(mode = selectedMode, onStart = { host -> lanHost = host; page = "game" }, onBack = { page = "home" })
            else -> GameScreen(mode = selectedMode, lanHost = lanHost, onExit = { lanHost?.close(); lanHost = null; page = "home" })
        }
        if (denied) AlertDialog(
            onDismissRequest = { denied = false },
            title = { Text("KAMERA İZNİ GEREKLİ") },
            text = { Text("Kamera, yalnızca yerel oyun içi vücut pozu algılama için kullanılır. Görüntü başka cihaza gönderilmez.") },
            confirmButton = { TextButton(onClick = { denied = false; permissionLauncher.launch(Manifest.permission.CAMERA) }) { Text("TEKRAR DENE") } },
            dismissButton = { TextButton(onClick = { denied = false }) { Text("KAPAT") } }
        )
    }
}

@Composable
private fun HomeScreen(onPlay: (String) -> Unit, onSettings: () -> Unit, onControls: () -> Unit) {
    Box(Modifier.fillMaxSize().background(Ink).padding(22.dp)) {
        Column(Modifier.align(Alignment.CenterStart).width(250.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
            androidx.compose.foundation.Image(
                painter = painterResource(com.lightwars.ar.R.drawable.camera_cs_logo),
                contentDescription = "Camera CS logo",
                modifier = Modifier.fillMaxWidth().height(190.dp),
                contentScale = ContentScale.Fit
            )
            Text("LOCAL AR LASER TAG", color = Red, fontSize = 11.sp)
            Text("Aynı Wi-Fi ağında arkadaşlarınla oyna.", color = Color.LightGray, fontSize = 12.sp)
        }
        Column(Modifier.align(Alignment.Center).width(260.dp), verticalArrangement = Arrangement.spacedBy(9.dp)) {
            ModeCard("1v1", "Bire bir oda", onClick = { onPlay("1V1") })
            ModeCard("3v3", "Takım maçı", onClick = { onPlay("3V3") })
            ModeCard("HERKES TEK", "Serbest mücadele", onClick = { onPlay("FFA") })
            ModeCard("BOT", "Tek oyunculu antrenman", onClick = { onPlay("BOT") })
            OutlinedButton(onClick = onControls, modifier = Modifier.fillMaxWidth()) { Text("KONTROL DÜZENİ") }
            OutlinedButton(onClick = onSettings, modifier = Modifier.fillMaxWidth()) { Text("AYARLAR") }
        }
        Text("CAMERA CS • ANDROID", Modifier.align(Alignment.BottomEnd), color = Color.Gray, fontSize = 10.sp)
    }
}

@Composable
private fun ModeCard(title: String, sub: String, onClick: () -> Unit) {
    Card(onClick = onClick, modifier = Modifier.fillMaxWidth(), colors = CardDefaults.cardColors(containerColor = Panel), shape = RoundedCornerShape(10.dp)) {
        Row(Modifier.padding(13.dp), verticalAlignment = Alignment.CenterVertically) {
            Text(title, color = Red, fontSize = 17.sp, modifier = Modifier.width(116.dp))
            Text(sub, color = White, fontSize = 12.sp)
        }
    }
}

@Composable
private fun SettingsScreen(onBack: () -> Unit) {
    val ctx = LocalContext.current
    val prefs = remember { ctx.getSharedPreferences("lightwars_settings", 0) }
    var playerName by remember { mutableStateOf(prefs.getString("player_name", "Oyuncu") ?: "Oyuncu") }
    var master by remember { mutableFloatStateOf(prefs.getFloat("master_volume", 0.8f)) }
    var effects by remember { mutableFloatStateOf(prefs.getFloat("effects_volume", 0.85f)) }
    Column(Modifier.fillMaxSize().background(Ink).padding(24.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
        Text("AYARLAR", color = White, fontSize = 26.sp)
        Text("Oyuncu adı", color = White)
        OutlinedTextField(playerName, { playerName = it.take(18); prefs.edit().putString("player_name", playerName).apply() }, singleLine = true)
        Text("Genel ses: ${(master * 100).roundToInt()}%", color = White)
        Slider(master, { master = it; prefs.edit().putFloat("master_volume", it).apply() }, valueRange = 0f..1f)
        Text("Efekt sesi: ${(effects * 100).roundToInt()}%", color = White)
        Slider(effects, { effects = it; prefs.edit().putFloat("effects_volume", it).apply() }, valueRange = 0f..1f)
        Text("Bağlantı: Firebase yapılandırması bekleniyor", color = Color.LightGray, fontSize = 12.sp)
        Spacer(Modifier.weight(1f))
        Button(onClick = onBack) { Text("GERİ") }
    }
}

@Composable
private fun ControlEditor(onBack: () -> Unit) {
    val ctx = LocalContext.current
    val prefs = remember { ctx.getSharedPreferences("lightwars_controls", 0) }
    var scale by remember { mutableFloatStateOf(prefs.getFloat("scale", 1f)) }
    var alpha by remember { mutableFloatStateOf(prefs.getFloat("alpha", .86f)) }
    var fireX by remember { mutableFloatStateOf(prefs.getFloat("fire_x", .83f)) }
    var fireY by remember { mutableFloatStateOf(prefs.getFloat("fire_y", .78f)) }
    var reloadX by remember { mutableFloatStateOf(prefs.getFloat("reload_x", .12f)) }
    var reloadY by remember { mutableFloatStateOf(prefs.getFloat("reload_y", .78f)) }
    Column(Modifier.fillMaxSize().background(Ink).padding(18.dp)) {
        Text("KONTROL DÜZENLEYİCİ", color = White, fontSize = 22.sp)
        Box(Modifier.weight(1f).fillMaxWidth().padding(8.dp).background(Panel, RoundedCornerShape(12.dp))) {
            Text("＋", Modifier.align(Alignment.TopStart).padding(18.dp), color = Red, fontSize = 30.sp)
            DraggableControl("YENİLE", reloadX, reloadY, alpha, scale, Modifier.fillMaxSize()) { x, y ->
                reloadX = x; reloadY = y; prefs.edit().putFloat("reload_x", x).putFloat("reload_y", y).apply()
            }
            DraggableControl("ATEŞ", fireX, fireY, alpha, scale, Modifier.fillMaxSize()) { x, y ->
                fireX = x; fireY = y; prefs.edit().putFloat("fire_x", x).putFloat("fire_y", y).apply()
            }
        }
        Text("Boyut ${(scale * 100).roundToInt()}%", color = White)
        Slider(scale, { scale = it; prefs.edit().putFloat("scale", it).apply() }, valueRange = .7f..1.4f)
        Text("Saydamlık ${(alpha * 100).roundToInt()}%", color = White)
        Slider(alpha, { alpha = it; prefs.edit().putFloat("alpha", it).apply() }, valueRange = .25f..1f)
        Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            OutlinedButton(onClick = {
                fireX = .83f; fireY = .78f; reloadX = .12f; reloadY = .78f; scale = 1f; alpha = .86f
                prefs.edit().clear().apply()
            }) { Text("SIFIRLA") }
            Button(onClick = onBack) { Text("KAYDET / GERİ") }
        }
    }
}

@Composable
private fun DraggableControl(label: String, x: Float, y: Float, alpha: Float, scale: Float, parent: Modifier, onMove: (Float, Float) -> Unit) {
    BoxWithConstraints(parent) {
        val parentW = constraints.maxWidth.toFloat().coerceAtLeast(1f)
        val parentH = constraints.maxHeight.toFloat().coerceAtLeast(1f)
        var currentX by remember { mutableFloatStateOf(x) }
        var currentY by remember { mutableFloatStateOf(y) }
        LaunchedEffect(x) { currentX = x }
        LaunchedEffect(y) { currentY = y }
        val px = maxWidth * currentX
        val py = maxHeight * currentY
        Box(
            Modifier.offset { IntOffset((px - (34 * scale).dp).roundToPx(), (py - (34 * scale).dp).roundToPx()) }
                .size((68 * scale).dp)
                .background(Red.copy(alpha = alpha), RoundedCornerShape(50))
                .pointerInput(parentW, parentH) {
                    detectDragGestures { change, drag ->
                        change.consume()
                        // Sürükleme, düğmenin değil üst alanın boyutuna göre normalize edilir.
                        currentX = (currentX + drag.x / parentW).coerceIn(.06f, .94f)
                        currentY = (currentY + drag.y / parentH).coerceIn(.12f, .9f)
                        onMove(currentX, currentY)
                    }
                },
            contentAlignment = Alignment.Center
        ) { Text(label, color = White, fontSize = 10.sp) }
    }
}

/** Wi-Fi veya hotspot arayüzündeki yerel IPv4 adresi (WifiManager.connectionInfo artık güvenilir değil). */
private fun localIpv4Address(): String? = runCatching {
    java.net.NetworkInterface.getNetworkInterfaces().toList()
        .filter { it.isUp && !it.isLoopback }
        .flatMap { it.inetAddresses.toList() }
        .firstOrNull { it is java.net.Inet4Address && !it.isLoopbackAddress }
        ?.hostAddress
}.getOrNull()

@Composable
private fun LanLobbyScreen(mode: String, onStart: (LanMatchHost) -> Unit, onBack: () -> Unit) {
    var hostIp by remember { mutableStateOf("") }
    var status by remember { mutableStateOf("Aynı Wi-Fi ağına bağlanın.") }
    var hostAddress by remember { mutableStateOf("") }
    var hostReady by remember { mutableStateOf(false) }
    var connected by remember { mutableStateOf(false) }
    var room by remember { mutableStateOf<LanMatchHost?>(null) }
    Column(Modifier.fillMaxSize().background(Ink).padding(24.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
        Text("YEREL AĞ ODASI • $mode", color = White, fontSize = 24.sp)
        Text("İki telefon aynı Wi-Fi ağında olmalı. Oda kuran telefonun IP adresini arkadaşına ver.", color = Color.LightGray)
        Button(onClick = {
            val server = LanMatchHost { event ->
                Handler(Looper.getMainLooper()).post {
                    when (event) {
                        is LanEvent.PlayerJoined -> { status = "Oyuncu bağlandı: ${event.address}"; connected = true }
                        is LanEvent.Error -> status = event.message
                        else -> Unit
                    }
                }
            }
            try {
                server.startHost()
                room = server
                hostAddress = localIpv4Address() ?: "bulunamadı"
                hostReady = true
                status = "Oda açık. Arkadaşının bağlanmasını bekliyor."
            } catch (e: Exception) { status = e.message ?: "Oda açılamadı" }
        }, enabled = !hostReady) { Text("ODA OLUŞTUR") }
        if (hostReady) {
            Text("ODA IP: $hostAddress : 39872", color = Red, fontSize = 20.sp)
            Button(onClick = { room?.let(onStart) }, enabled = connected) { Text("MAÇI BAŞLAT") }
        }
        Text("VEYA ODAYA KATIL", color = Red)
        OutlinedTextField(value = hostIp, onValueChange = { hostIp = it }, label = { Text("Oda kurucusunun IP adresi") }, singleLine = true)
        Button(onClick = {
            lateinit var client: LanMatchHost
            client = LanMatchHost { event ->
                Handler(Looper.getMainLooper()).post {
                    when (event) {
                        LanEvent.Connected -> { status = "Bağlandı. Maça giriliyor…"; onStart(client) }
                        is LanEvent.Error -> status = event.message
                        else -> Unit
                    }
                }
            }
            room = client
            client.joinHost(hostIp.trim())
            status = "Bağlanılıyor…"
        }, enabled = hostIp.isNotBlank() && !hostReady) { Text("ODAYA KATIL") }
        Text(status, color = Color.LightGray)
        Spacer(Modifier.weight(1f))
        OutlinedButton(onClick = { room?.close(); onBack() }) { Text("GERİ") }
    }
}

@Composable
private fun GameScreen(mode: String, lanHost: LanMatchHost?, onExit: () -> Unit) {
    val context = LocalContext.current
    val lifecycleOwner = LocalLifecycleOwner.current
    val audio = remember { GameAudio(context.applicationContext) }
    DisposableEffect(audio) { onDispose { audio.release() } }
    val prefs = remember { context.getSharedPreferences("lightwars_controls", 0) }
    val scope = rememberCoroutineScope()
    var ammo by remember { mutableIntStateOf(8) }
    var hp by remember { mutableIntStateOf(100) }
    var score by remember { mutableIntStateOf(0) }
    var hits by remember { mutableIntStateOf(0) }
    var seconds by remember { mutableIntStateOf(180) }
    var finished by remember { mutableStateOf(false) }
    var note by remember { mutableStateOf("MAÇ BAŞLADI") }
    var reloading by remember { mutableStateOf(false) }
    var pulse by remember { mutableIntStateOf(0) }
    var damageFlash by remember { mutableIntStateOf(0) }
    var previousHp by remember { mutableIntStateOf(100) }
    var hitLabel by remember { mutableStateOf("") }
    var killFeed by remember { mutableStateOf("RAUND 01 • MAÇ DEVAM EDİYOR") }
    var lastHitWasHeadshot by remember { mutableStateOf(false) }
    var cameraError by remember { mutableStateOf<String?>(null) }
    var detectedPose by remember { mutableStateOf<PoseSnapshot?>(null) }
    var gunView by remember { mutableStateOf<FilamentGunView?>(null) }
    val analysisExecutor = remember { Executors.newSingleThreadExecutor() }
    val poseAnalyzer = remember {
        PoseHitAnalyzer { pose -> Handler(Looper.getMainLooper()).post { detectedPose = pose } }
    }
    val cameraHolder = remember { arrayOfNulls<ProcessCameraProvider>(1) }
    // Oyundan çıkınca kamerayı bırak ve ML Kit'i kapat (önceden arka planda çalışmaya devam ediyordu).
    DisposableEffect(Unit) {
        onDispose {
            cameraHolder[0]?.unbindAll()
            analysisExecutor.shutdown()
            poseAnalyzer.close()
        }
    }
    // LAN: rakibin isabetini yerel cana uygula.
    DisposableEffect(lanHost) {
        val mainHandler = Handler(Looper.getMainLooper())
        lanHost?.onEvent = { event ->
            mainHandler.post {
                when (event) {
                    is LanEvent.Hit -> {
                        hp = (hp - event.region.damage).coerceAtLeast(0)
                        note = "RAKİP İSABET ETTİ • -${event.region.damage} CAN"
                        if (hp == 0) finished = true
                    }
                    is LanEvent.Error -> note = event.message
                    else -> Unit
                }
            }
        }
        onDispose { lanHost?.onEvent = {} }
    }
    LaunchedEffect(Unit) {
        gunView?.play("Draw")
        while (seconds > 0 && !finished) { delay(1000); seconds-- }
        if (seconds == 0) finished = true
    }
    LaunchedEffect(hp) {
        if (hp < previousHp) {
            damageFlash++
        }
        previousHp = hp
    }
    LaunchedEffect(damageFlash) {
        if (damageFlash > 0) { delay(260); damageFlash = 0 }
    }
    LaunchedEffect(mode) {
        if (mode == "BOT") while (!finished) {
            delay(6500)
            if (!finished) { hp = (hp - (4..12).random()).coerceAtLeast(0); if (hp == 0) finished = true }
        }
    }
    fun reload() {
        if (!reloading && ammo < 8 && !finished) {
            reloading = true
            val wasEmpty = ammo == 0
            gunView?.play(if (wasEmpty) "ReloadEmpty" else "Reload")
            note = if (wasEmpty) "BOŞ ŞARJÖR YENİLENİYOR" else "ŞARJÖR YENİLENİYOR"
            scope.launch {
                delay(if (wasEmpty) 2200 else 1700)
                ammo = 8
                audio.playReload()
                gunView?.play("Idle")
                reloading = false
                note = "YENİLEME TAMAMLANDI"
            }
        }
    }
    Box(Modifier.fillMaxSize().background(Color.Black)) {
        AndroidView(Modifier.fillMaxSize(), factory = { ctx ->
            val preview = PreviewView(ctx).apply {
                scaleType = PreviewView.ScaleType.FILL_CENTER
                implementationMode = PreviewView.ImplementationMode.COMPATIBLE
            }
            val future = ProcessCameraProvider.getInstance(ctx)
            future.addListener({
                try {
                    val provider = future.get()
                    val request = Preview.Builder().build().also { it.surfaceProvider = preview.surfaceProvider }
                    val analysis = ImageAnalysis.Builder()
                        .setBackpressureStrategy(ImageAnalysis.STRATEGY_KEEP_ONLY_LATEST)
                        .build()
                    analysis.setAnalyzer(analysisExecutor, poseAnalyzer)
                    cameraHolder[0] = provider
                    provider.unbindAll()
                    provider.bindToLifecycle(lifecycleOwner, CameraSelector.DEFAULT_BACK_CAMERA, request, analysis)
                } catch (_: Exception) { cameraError = "KAMERA AÇILAMADI" }
            }, ContextCompat.getMainExecutor(ctx))
            preview
        })
        AndroidView(Modifier.fillMaxSize(), factory = { ctx ->
            FilamentGunView(ctx).also { gunView = it }
        })
        DisposableEffect(Unit) { onDispose { gunView?.release(); gunView = null } }
        SkeletonOverlay(detectedPose, Modifier.fillMaxSize())
        Crosshair(Modifier.align(Alignment.Center).size(54.dp), hit = hitLabel.isNotEmpty())
        Column(Modifier.align(Alignment.TopStart).padding(14.dp), verticalArrangement = Arrangement.spacedBy(3.dp)) {
            Text("CAMERA CS  /  RAUND 01", color = Red, fontSize = 10.sp)
            Text("$mode  •  ${seconds / 60}:${(seconds % 60).toString().padStart(2, '0')}", color = White, fontSize = 13.sp)
            Text("CAN $hp     SKOR $score     $ammo/8", color = White, fontSize = 12.sp)
            if (hp <= 30) Text("DÜŞÜK CAN • DİKKAT", color = Red, fontSize = 12.sp)
        }
        Text(killFeed, Modifier.align(Alignment.TopEnd).padding(top = 14.dp, end = 76.dp), color = White, fontSize = 10.sp)
        if (hitLabel.isNotEmpty()) {
            Text(hitLabel, Modifier.align(Alignment.Center).offset(y = (-54).dp), color = if (lastHitWasHeadshot) Color(0xFFFFD45C) else Color.White, fontSize = 18.sp)
        }
        Text(note, Modifier.align(Alignment.BottomCenter).padding(bottom = 12.dp).alpha(.9f), color = White, fontSize = 11.sp)
        if (hp <= 30) {
            Text("LOW HP", Modifier.align(Alignment.BottomStart).padding(14.dp), color = Red, fontSize = 13.sp)
        }
        if (damageFlash > 0) {
            Canvas(Modifier.fillMaxSize()) {
                val brush = androidx.compose.ui.graphics.Brush.radialGradient(
                    colors = listOf(Color.Transparent, Color(0xFFFF172B).copy(alpha = .42f)),
                    center = androidx.compose.ui.geometry.Offset(size.width / 2f, size.height / 2f),
                    radius = size.maxDimension * .72f
                )
                drawRect(brush)
            }
        }
        val fireX = prefs.getFloat("fire_x", .83f); val fireY = prefs.getFloat("fire_y", .78f)
        val reloadX = prefs.getFloat("reload_x", .12f); val reloadY = prefs.getFloat("reload_y", .78f)
        val scale = prefs.getFloat("scale", 1f); val alpha = prefs.getFloat("alpha", .86f)
        BoxWithConstraints(Modifier.fillMaxSize()) {
            GameControl("YENİLE", reloadX, reloadY, scale, alpha, maxWidth, maxHeight, Modifier.fillMaxSize(), onClick = { reload() })
            GameControl("ATEŞ", fireX, fireY, scale, alpha, maxWidth, maxHeight, Modifier.fillMaxSize(), primary = true, onClick = {
                if (ammo > 0 && !reloading && !finished) {
                    ammo--
                    audio.playVirtualShot()
                    gunView?.play("Fire")
                    scope.launch { delay(450); gunView?.play("Idle") }
                    pulse++
                    val region = detectedPose?.regionAtCenter()
                    if (region != null) {
                        hits++
                        score += region.damage * 4
                        lanHost?.reportHit(region)
                        lastHitWasHeadshot = region == HitRegion.HEAD
                        hitLabel = if (lastHitWasHeadshot) "HEADSHOT  +160" else "HIT  +${region.damage * 4}"
                        killFeed = if (lastHitWasHeadshot) "HEADSHOT • ${region.name}" else "İSABET • ${region.name}"
                        note = "${region.name} İSABETİ • -${region.damage} CAN"
                        scope.launch { delay(650); hitLabel = "" }
                    } else {
                        hitLabel = ""
                        note = "ISKA • HEDEF NİŞANGÂHTA DEĞİL"
                    }
                    if (ammo == 0) note = "ŞARJÖR BOŞ"
                } else if (ammo == 0) note = "YENİLE"
            })
        }
        if (cameraError != null) Text(cameraError!!, Modifier.align(Alignment.Center), color = White)
        TextButton(onClick = onExit, Modifier.align(Alignment.TopEnd).padding(8.dp)) { Text("ÇIK", color = White) }
        if (finished) AlertDialog(
            onDismissRequest = onExit,
            title = { Text("MAÇ SONUCU") },
            text = { Text("Skor: $score\nİsabet: $hits\nKalan can: $hp") },
            confirmButton = { TextButton(onClick = onExit) { Text("MENÜ") } }
        )
    }
}

@Composable
private fun SkeletonOverlay(pose: PoseSnapshot?, modifier: Modifier = Modifier) {
    if (pose == null) return
    Canvas(modifier) {
        val red = Color(0xFFFF3348).copy(alpha = .96f)
        val jointFill = Color(0xFFFF6673)
        // PreviewView FILL_CENTER önizlemeyi ortadan kırpar; analiz karesindeki normalize koordinatı ekrana buna göre eşle.
        val viewAspect = size.width / size.height.coerceAtLeast(1f)
        fun map(p: Point01): androidx.compose.ui.geometry.Offset {
            var nx = p.x
            var ny = p.y
            if (pose.aspect > viewAspect) nx = (nx - .5f) * (pose.aspect / viewAspect) + .5f
            else ny = (ny - .5f) * (viewAspect / pose.aspect) + .5f
            return androidx.compose.ui.geometry.Offset(nx * size.width, ny * size.height)
        }
        fun pt(id: Int): androidx.compose.ui.geometry.Offset? = pose.points[id]?.let(::map)
        val links = listOf(
            PoseLandmark.LEFT_SHOULDER to PoseLandmark.RIGHT_SHOULDER,
            PoseLandmark.LEFT_SHOULDER to PoseLandmark.LEFT_ELBOW,
            PoseLandmark.LEFT_ELBOW to PoseLandmark.LEFT_WRIST,
            PoseLandmark.RIGHT_SHOULDER to PoseLandmark.RIGHT_ELBOW,
            PoseLandmark.RIGHT_ELBOW to PoseLandmark.RIGHT_WRIST,
            PoseLandmark.LEFT_SHOULDER to PoseLandmark.LEFT_HIP,
            PoseLandmark.RIGHT_SHOULDER to PoseLandmark.RIGHT_HIP,
            PoseLandmark.LEFT_HIP to PoseLandmark.RIGHT_HIP,
            PoseLandmark.LEFT_HIP to PoseLandmark.LEFT_KNEE,
            PoseLandmark.LEFT_KNEE to PoseLandmark.LEFT_ANKLE,
            PoseLandmark.RIGHT_HIP to PoseLandmark.RIGHT_KNEE,
            PoseLandmark.RIGHT_KNEE to PoseLandmark.RIGHT_ANKLE,
            PoseLandmark.LEFT_ANKLE to PoseLandmark.LEFT_HEEL,
            PoseLandmark.RIGHT_ANKLE to PoseLandmark.RIGHT_HEEL,
            PoseLandmark.NOSE to PoseLandmark.LEFT_EYE,
            PoseLandmark.NOSE to PoseLandmark.RIGHT_EYE
        )
        links.forEach { (a, b) ->
            val start = pt(a); val end = pt(b)
            if (start != null && end != null) drawLine(red, start, end, strokeWidth = 3.dp.toPx(), cap = StrokeCap.Round)
        }
        pose.points.forEach { (_, p) ->
            val center = map(p)
            drawCircle(jointFill, radius = 4.dp.toPx(), center = center)
            drawCircle(red, radius = 6.dp.toPx(), center = center, style = Stroke(width = 1.5.dp.toPx()))
        }
    }
}

@Composable
private fun Crosshair(modifier: Modifier = Modifier, hit: Boolean = false) {
    Canvas(modifier) {
        val c = if (hit) Color(0xFF58F28B) else Color(0xFFFF3548)
        val center = androidx.compose.ui.geometry.Offset(size.width / 2f, size.height / 2f)
        val radius = size.minDimension * 0.19f
        val gap = size.minDimension * 0.12f
        val reach = size.minDimension * 0.46f
        drawCircle(c, radius, center, style = Stroke(width = 2.2.dp.toPx()))
        drawCircle(c, 2.2.dp.toPx(), center)
        drawLine(c, androidx.compose.ui.geometry.Offset(center.x, center.y - gap), androidx.compose.ui.geometry.Offset(center.x, center.y - reach), 2.dp.toPx(), cap = StrokeCap.Round)
        drawLine(c, androidx.compose.ui.geometry.Offset(center.x, center.y + gap), androidx.compose.ui.geometry.Offset(center.x, center.y + reach), 2.dp.toPx(), cap = StrokeCap.Round)
        drawLine(c, androidx.compose.ui.geometry.Offset(center.x - gap, center.y), androidx.compose.ui.geometry.Offset(center.x - reach, center.y), 2.dp.toPx(), cap = StrokeCap.Round)
        drawLine(c, androidx.compose.ui.geometry.Offset(center.x + gap, center.y), androidx.compose.ui.geometry.Offset(center.x + reach, center.y), 2.dp.toPx(), cap = StrokeCap.Round)
    }
}

@Composable
private fun GameControl(label: String, x: Float, y: Float, scale: Float, alpha: Float, maxWidth: androidx.compose.ui.unit.Dp, maxHeight: androidx.compose.ui.unit.Dp, parent: Modifier, primary: Boolean = false, onClick: () -> Unit) {
    val color = if (primary) Red else Color.Black
    Box(parent) {
        Button(
            onClick = onClick,
            modifier = Modifier.offset { IntOffset((maxWidth * x - (38 * scale).dp).roundToPx(), (maxHeight * y - (38 * scale).dp).roundToPx()) }
                .size((76 * scale).dp).alpha(alpha),
            shape = RoundedCornerShape(50),
            contentPadding = PaddingValues(0.dp),
            colors = ButtonDefaults.buttonColors(containerColor = color)
        ) { Text(label, color = White, fontSize = 10.sp) }
    }
}

package com.ytmusic.app

import android.Manifest
import android.content.ComponentName
import android.content.Context
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.view.ViewGroup
import android.webkit.WebView
import android.widget.Toast
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.core.app.ActivityCompat
import androidx.media3.common.MediaItem
import androidx.media3.session.MediaController
import androidx.media3.session.SessionToken
import androidx.media3.ui.PlayerView
import coil.compose.AsyncImage
import com.google.common.util.concurrent.MoreExecutors
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File

class MainActivity : ComponentActivity() {
    private lateinit var repo: MediaRepository
    private lateinit var extManager: ExtensionManager
    private lateinit var lyricsFetcher: LyricsFetcher
    private lateinit var downloadHelper: DownloadHelper
    private var controller: MediaController? = null

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        repo = MediaRepository(this)
        extManager = ExtensionManager(this)
        lyricsFetcher = LyricsFetcher()
        downloadHelper = DownloadHelper(this)

        val hiddenWebView = WebView(this).apply {
            settings.javaScriptEnabled = true
            visibility = WebView.GONE
            layoutParams = ViewGroup.LayoutParams(1, 1)
        }
        extManager.attachWebView(hiddenWebView)
        extManager.injectEnabled()

        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            if (checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED) {
                ActivityCompat.requestPermissions(this, arrayOf(Manifest.permission.POST_NOTIFICATIONS), 100)
            }
        }

        val token = SessionToken(this, ComponentName(this, PlaybackService::class.java))
        val future = MediaController.Builder(this, token).buildAsync()
        future.addListener({
            try {
                controller = future.get()
            } catch (_: Exception) {}
        }, MoreExecutors.directExecutor())

        setContent {
            MaterialTheme(
                colorScheme = darkColorScheme(
                    primary = Color(0xFFFF0000),
                    background = Color(0xFF030303),
                    surface = Color(0xFF1A1A1A),
                    surfaceVariant = Color(0xFF222222),
                    onBackground = Color.White,
                    onSurface = Color.White
                )
            ) {
                YTMusicScreen()
            }
        }
    }

    @Composable
    fun YTMusicScreen() {
        val scope = rememberCoroutineScope()
        val context = LocalContext.current

        var tab by remember { mutableStateOf(0) } // 0 Buscar, 1 Offline, 2 Extensiones
        var query by remember { mutableStateOf("") }
        var tracks by remember { mutableStateOf<List<Track>>(emptyList()) }
        var searching by remember { mutableStateOf(false) }
        var statusMsg by remember { mutableStateOf("") }

        var currentTrack by remember { mutableStateOf<Track?>(null) }
        var currentStream by remember { mutableStateOf<StreamData?>(null) }
        var videoMode by remember { mutableStateOf(false) }
        var showFullPlayer by remember { mutableStateOf(false) }

        var isPlaying by remember { mutableStateOf(false) }
        var positionMs by remember { mutableStateOf(0L) }
        var durationMs by remember { mutableStateOf(0L) }

        var lyrics by remember { mutableStateOf<String?>(null) }
        var downloadProgress by remember { mutableStateOf<String?>(null) }

        var offlineFiles by remember { mutableStateOf(downloadHelper.listDownloads()) }
        var extensions by remember { mutableStateOf(extManager.getAll()) }
        var showExtDialog by remember { mutableStateOf(false) }
        var editingExt by remember { mutableStateOf<ExtensionManager.Script?>(null) }
        var customServer by remember { mutableStateOf(extManager.getCustomServer()) }

        LaunchedEffect(controller) {
            val c = controller ?: return@LaunchedEffect
            while (isActive) {
                isPlaying = c.isPlaying
                positionMs = c.currentPosition.coerceAtLeast(0L)
                durationMs = c.duration.coerceAtLeast(0L)
                delay(500)
            }
        }

        fun playTrack(track: Track, useVideo: Boolean) {
            scope.launch {
                statusMsg = "Cargando stream..."
                val stream = repo.getStreams(track.videoId)
                if (stream == null) {
                    statusMsg = "No se pudo obtener el stream (servidor ocupado)"
                    return@launch
                }
                currentTrack = track
                currentStream = stream
                videoMode = useVideo
                val url = if (useVideo) stream.videoUrl ?: stream.audioUrl else stream.audioUrl ?: stream.videoUrl
                if (url == null) {
                    statusMsg = "Stream no disponible"
                    return@launch
                }
                val c = controller
                if (c != null) {
                    c.setMediaItem(MediaItem.fromUri(url))
                    c.prepare()
                    c.play()
                } else {
                    statusMsg = "Reproductor iniciando, intenta de nuevo"
                }
                statusMsg = ""
                lyrics = lyricsFetcher.fetchLyrics(track.title, track.uploader)
            }
        }

        Box(modifier = Modifier.fillMaxSize().background(Color(0xFF030303))) {
            Column(modifier = Modifier.fillMaxSize().padding(bottom = 82.dp)) {
                // Barra superior + pestañas
                Row(
                    modifier = Modifier.fillMaxWidth().padding(16.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text("▶ YT Music", color = Color(0xFFFF0000), fontWeight = FontWeight.Bold, fontSize = 20.sp)
                    Spacer(Modifier.width(16.dp))
                    listOf("Buscar", "Offline", "Extensiones").forEachIndexed { index, label ->
                        val active = tab == index
                        Text(
                            text = label,
                            color = if (active) Color.White else Color.Gray,
                            fontWeight = if (active) FontWeight.Bold else FontWeight.Normal,
                            modifier = Modifier
                                .padding(end = 14.dp)
                                .clip(RoundedCornerShape(16.dp))
                                .background(if (active) Color(0xFF330000) else Color.Transparent)
                                .clickable {
                                    tab = index
                                    if (index == 1) offlineFiles = downloadHelper.listDownloads()
                                }
                                .padding(horizontal = 12.dp, vertical = 6.dp)
                        )
                    }
                }

                if (statusMsg.isNotBlank()) {
                    Text(statusMsg, color = Color.Yellow, fontSize = 12.sp, modifier = Modifier.padding(horizontal = 16.dp, vertical = 4.dp))
                }

                when (tab) {
                    0 -> {
                        // Buscador
                        Row(
                            modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 8.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            OutlinedTextField(
                                value = query,
                                onValueChange = { query = it },
                                placeholder = { Text("Buscar canciones, artistas...") },
                                singleLine = true,
                                modifier = Modifier.weight(1f),
                                colors = OutlinedTextFieldDefaults.colors(
                                    focusedBorderColor = Color(0xFFFF0000),
                                    unfocusedBorderColor = Color(0xFF333333),
                                    focusedTextColor = Color.White,
                                    unfocusedTextColor = Color.White
                                )
                            )
                            Spacer(Modifier.width(8.dp))
                            Button(
                                onClick = {
                                    if (query.isNotBlank()) {
                                        scope.launch {
                                            searching = true
                                            statusMsg = "Buscando..."
                                            tracks = repo.search(query)
                                            statusMsg = if (tracks.isEmpty()) "Sin resultados" else ""
                                            searching = false
                                        }
                                    }
                                },
                                colors = ButtonDefaults.buttonColors(containerColor = Color(0xFFFF0000))
                            ) {
                                Text(if (searching) "..." else "Buscar")
                            }
                        }

                        LazyColumn(modifier = Modifier.fillMaxSize()) {
                            items(tracks) { track ->
                                Row(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .clickable { playTrack(track, false) }
                                        .padding(horizontal = 16.dp, vertical = 8.dp),
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    AsyncImage(
                                        model = track.thumbnail,
                                        contentDescription = null,
                                        modifier = Modifier.size(52.dp).clip(RoundedCornerShape(6.dp)).background(Color.DarkGray)
                                    )
                                    Spacer(Modifier.width(12.dp))
                                    Column(modifier = Modifier.weight(1f)) {
                                        Text(track.title, color = Color.White, maxLines = 1, overflow = TextOverflow.Ellipsis, fontWeight = FontWeight.Medium)
                                        Text(track.uploader, color = Color.Gray, fontSize = 12.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
                                    }
                                    if (track.duration > 0) {
                                        Text("${track.duration / 60}:${(track.duration % 60).toString().padStart(2, '0')}", color = Color.Gray, fontSize = 12.sp)
                                    }
                                }
                            }
                        }
                    }

                    1 -> {
                        // Offline
                        Row(
                            modifier = Modifier.fillMaxWidth().padding(16.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Text("Archivos descargados (${offlineFiles.size})", color = Color.White, modifier = Modifier.weight(1f))
                            Button(
                                onClick = { offlineFiles = downloadHelper.listDownloads() },
                                colors = ButtonDefaults.buttonColors(containerColor = Color(0xFF333333))
                            ) { Text("Refrescar") }
                        }
                        LazyColumn(modifier = Modifier.fillMaxSize()) {
                            items(offlineFiles) { file ->
                                Row(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .clickable {
                                            val c = controller
                                            c?.setMediaItem(MediaItem.fromUri(Uri.fromFile(file)))
                                            c?.prepare()
                                            c?.play()
                                            currentTrack = Track("", file.nameWithoutExtension, "Offline", "", 0)
                                        }
                                        .padding(horizontal = 16.dp, vertical = 10.dp),
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    Column(modifier = Modifier.weight(1f)) {
                                        Text(file.name, color = Color.White, maxLines = 1, overflow = TextOverflow.Ellipsis)
                                        Text("${file.length() / (1024 * 1024)} MB · ${file.extension.uppercase()}", color = Color.Gray, fontSize = 12.sp)
                                    }
                                    TextButton(onClick = {
                                        file.delete()
                                        offlineFiles = downloadHelper.listDownloads()
                                    }) { Text("Borrar", color = Color(0xFFFF5555)) }
                                }
                            }
                        }
                    }

                    2 -> {
                        // Extensiones y servidor personalizado
                        Column(modifier = Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(16.dp)) {
                            Text("🧩 Extensiones JS / Userscripts", color = Color.White, fontWeight = FontWeight.Bold, fontSize = 18.sp)
                            Spacer(Modifier.height(8.dp))
                            extensions.forEachIndexed { idx, ext ->
                                Row(
                                    modifier = Modifier.fillMaxWidth().padding(vertical = 6.dp),
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    Switch(
                                        checked = ext.enabled,
                                        onCheckedChange = { checked ->
                                            val updated = extensions.toMutableList()
                                            updated[idx] = ext.copy(enabled = checked)
                                            extensions = updated
                                            extManager.save(updated)
                                            extManager.injectEnabled()
                                        }
                                    )
                                    Spacer(Modifier.width(8.dp))
                                    Text(ext.name, color = Color.White, modifier = Modifier.weight(1f), maxLines = 1, overflow = TextOverflow.Ellipsis)
                                    TextButton(onClick = {
                                        editingExt = ext
                                        showExtDialog = true
                                    }) { Text("Editar") }
                                    TextButton(onClick = {
                                        val updated = extensions.filterIndexed { i, _ -> i != idx }
                                        extensions = updated
                                        extManager.save(updated)
                                        extManager.injectEnabled()
                                    }) { Text("X", color = Color(0xFFFF5555)) }
                                }
                            }
                            Spacer(Modifier.height(8.dp))
                            Button(
                                onClick = {
                                    editingExt = null
                                    showExtDialog = true
                                },
                                colors = ButtonDefaults.buttonColors(containerColor = Color(0xFFFF0000))
                            ) { Text("➕ Agregar extensión") }

                            Spacer(Modifier.height(24.dp))
                            Text("🌐 Servidor Piped personalizado", color = Color.White, fontWeight = FontWeight.Bold, fontSize = 16.sp)
                            Spacer(Modifier.height(6.dp))
                            OutlinedTextField(
                                value = customServer,
                                onValueChange = { customServer = it },
                                placeholder = { Text("https://pipedapi.kavin.rocks") },
                                singleLine = true,
                                modifier = Modifier.fillMaxWidth()
                            )
                            Spacer(Modifier.height(8.dp))
                            Button(
                                onClick = {
                                    extManager.setCustomServer(customServer)
                                    Toast.makeText(context, "Servidor guardado", Toast.LENGTH_SHORT).show()
                                },
                                colors = ButtonDefaults.buttonColors(containerColor = Color(0xFF333333))
                            ) { Text("Guardar servidor") }
                        }
                    }
                }
            }

            // Mini reproductor inferior
            if (currentTrack != null) {
                Column(
                    modifier = Modifier
                        .align(Alignment.BottomCenter)
                        .fillMaxWidth()
                        .background(Color(0xFF212121))
                        .clickable { showFullPlayer = true }
                        .padding(8.dp)
                ) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        AsyncImage(
                            model = currentStream?.thumbnail?.ifBlank { currentTrack?.thumbnail } ?: currentTrack?.thumbnail,
                            contentDescription = null,
                            modifier = Modifier.size(48.dp).clip(RoundedCornerShape(4.dp)).background(Color.DarkGray)
                        )
                        Spacer(Modifier.width(10.dp))
                        Column(modifier = Modifier.weight(1f)) {
                            Text(currentTrack?.title ?: "", color = Color.White, maxLines = 1, overflow = TextOverflow.Ellipsis, fontSize = 14.sp)
                            Text(currentTrack?.uploader ?: "", color = Color.Gray, maxLines = 1, overflow = TextOverflow.Ellipsis, fontSize = 12.sp)
                        }
                        TextButton(onClick = {
                            val c = controller ?: return@TextButton
                            if (c.isPlaying) c.pause() else c.play()
                        }) { Text(if (isPlaying) "⏸" else "▶", fontSize = 20.sp, color = Color.White) }
                    }
                    if (durationMs > 0) {
                        LinearProgressIndicator(
                            progress = { (positionMs.toFloat() / durationMs.toFloat()).coerceIn(0f, 1f) },
                            modifier = Modifier.fillMaxWidth().height(2.dp),
                            color = Color(0xFFFF0000),
                            trackColor = Color(0xFF444444)
                        )
                    }
                }
            }

            // Diálogo reproductor completo
            if (showFullPlayer && currentTrack != null) {
                AlertDialog(
                    onDismissRequest = { showFullPlayer = false },
                    containerColor = Color(0xFF111111),
                    title = { Text(currentTrack?.title ?: "", color = Color.White, maxLines = 2) },
                    text = {
                        Column(modifier = Modifier.fillMaxWidth().verticalScroll(rememberScrollState())) {
                            if (videoMode && controller != null) {
                                AndroidView(
                                    factory = { ctx ->
                                        PlayerView(ctx).apply {
                                            player = controller
                                            useController = false
                                        }
                                    },
                                    modifier = Modifier.fillMaxWidth().height(210.dp)
                                )
                            } else {
                                AsyncImage(
                                    model = currentStream?.thumbnail?.ifBlank { currentTrack?.thumbnail } ?: currentTrack?.thumbnail,
                                    contentDescription = null,
                                    modifier = Modifier.fillMaxWidth().height(180.dp).clip(RoundedCornerShape(8.dp))
                                )
                            }

                            Spacer(Modifier.height(10.dp))
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                TextButton(onClick = {
                                    val c = controller ?: return@TextButton
                                    c.seekTo((c.currentPosition - 10000).coerceAtLeast(0))
                                }) { Text("⏮ 10s") }
                                TextButton(onClick = {
                                    val c = controller ?: return@TextButton
                                    if (c.isPlaying) c.pause() else c.play()
                                }) { Text(if (isPlaying) "⏸ Pausar" else "▶ Play") }
                                TextButton(onClick = {
                                    val c = controller ?: return@TextButton
                                    c.seekTo((c.currentPosition + 10000).coerceAtMost(c.duration.coerceAtLeast(0)))
                                }) { Text("10s ⏭") }
                            }

                            Spacer(Modifier.height(8.dp))
                            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                Button(onClick = {
                                    val t = currentTrack ?: return@Button
                                    if (!videoMode) playTrack(t, true)
                                    else videoMode = true
                                }, colors = ButtonDefaults.buttonColors(containerColor = if (videoMode) Color(0xFFFF0000) else Color(0xFF333333))) {
                                    Text("🎬 Video")
                                }
                                Button(onClick = {
                                    val t = currentTrack ?: return@Button
                                    playTrack(t, false)
                                }, colors = ButtonDefaults.buttonColors(containerColor = if (!videoMode) Color(0xFFFF0000) else Color(0xFF333333))) {
                                    Text("🎵 Audio")
                                }
                            }

                            Spacer(Modifier.height(8.dp))
                            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                Button(
                                    onClick = {
                                        val s = currentStream ?: return@Button
                                        val url = s.audioUrl ?: return@Button
                                        val base = (s.title.ifBlank { currentTrack?.title ?: "audio" }).replace(Regex("[^a-zA-Z0-9 _-]"), "").take(40)
                                        scope.launch {
                                            downloadProgress = "Descargando audio 0%..."
                                            val file = downloadHelper.download(url, "$base.m4a", "audio/mp4") { p ->
                                                downloadProgress = "Descargando audio $p%..."
                                            }
                                            lyrics?.let { downloadHelper.saveLyrics(base, it) }
                                            downloadProgress = if (file != null) "Guardado en ${file.absolutePath}" else "Error al descargar"
                                            offlineFiles = downloadHelper.listDownloads()
                                        }
                                    },
                                    colors = ButtonDefaults.buttonColors(containerColor = Color(0xFF2E7D32))
                                ) { Text("⬇ Audio") }

                                Button(
                                    onClick = {
                                        val s = currentStream ?: return@Button
                                        val url = s.videoUrl ?: return@Button
                                        val base = (s.title.ifBlank { currentTrack?.title ?: "video" }).replace(Regex("[^a-zA-Z0-9 _-]"), "").take(40)
                                        scope.launch {
                                            downloadProgress = "Descargando video 0%..."
                                            val file = downloadHelper.download(url, "$base.mp4", "video/mp4") { p ->
                                                downloadProgress = "Descargando video $p%..."
                                            }
                                            lyrics?.let { downloadHelper.saveLyrics(base, it) }
                                            downloadProgress = if (file != null) "Guardado en ${file.absolutePath}" else "Error al descargar"
                                            offlineFiles = downloadHelper.listDownloads()
                                        }
                                    },
                                    colors = ButtonDefaults.buttonColors(containerColor = Color(0xFF1565C0))
                                ) { Text("⬇ Video") }
                            }

                            downloadProgress?.let {
                                Spacer(Modifier.height(6.dp))
                                Text(it, color = Color.Yellow, fontSize = 11.sp)
                            }

                            Spacer(Modifier.height(10.dp))
                            Text("📝 Letra", color = Color.White, fontWeight = FontWeight.Bold)
                            Spacer(Modifier.height(4.dp))
                            Text(lyrics ?: "Buscando letra...", color = Color(0xFFCCCCCC), fontSize = 13.sp)
                        }
                    },
                    confirmButton = {
                        TextButton(onClick = { showFullPlayer = false }) { Text("Cerrar") }
                    }
                )
            }

            // Diálogo editar/agregar extensión
            if (showExtDialog) {
                var name by remember { mutableStateOf(editingExt?.name ?: "") }
                var code by remember { mutableStateOf(editingExt?.code ?: "") }
                var importUrl by remember { mutableStateOf("") }

                AlertDialog(
                    onDismissRequest = { showExtDialog = false },
                    containerColor = Color(0xFF111111),
                    title = { Text(if (editingExt == null) "Nueva extensión" else "Editar extensión", color = Color.White) },
                    text = {
                        Column(modifier = Modifier.verticalScroll(rememberScrollState())) {
                            OutlinedTextField(
                                value = name,
                                onValueChange = { name = it },
                                label = { Text("Nombre") },
                                singleLine = true,
                                modifier = Modifier.fillMaxWidth()
                            )
                            Spacer(Modifier.height(8.dp))
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                OutlinedTextField(
                                    value = importUrl,
                                    onValueChange = { importUrl = it },
                                    label = { Text("URL .user.js (opcional)") },
                                    singleLine = true,
                                    modifier = Modifier.weight(1f)
                                )
                                Spacer(Modifier.width(6.dp))
                                Button(onClick = {
                                    if (importUrl.startsWith("http")) {
                                        scope.launch {
                                            try {
                                                val txt = withContext(Dispatchers.IO) {
                                                    val cl = okhttp3.OkHttpClient()
                                                    cl.newCall(okhttp3.Request.Builder().url(importUrl).build()).execute().body?.string() ?: ""
                                                }
                                                if (txt.isNotBlank()) {
                                                    code = txt
                                                    if (name.isBlank()) name = importUrl.substringAfterLast("/")
                                                }
                                            } catch (_: Exception) {}
                                        }
                                    }
                                }) { Text("Importar") }
                            }
                            Spacer(Modifier.height(8.dp))
                            OutlinedTextField(
                                value = code,
                                onValueChange = { code = it },
                                label = { Text("Código JavaScript") },
                                modifier = Modifier.fillMaxWidth().height(160.dp)
                            )
                            Spacer(Modifier.height(6.dp))
                            Button(onClick = {
                                try {
                                    val cm = context.getSystemService(Context.CLIPBOARD_SERVICE) as android.content.ClipboardManager
                                    val clip = cm.primaryClip?.getItemAt(0)?.coerceToText(context)?.toString()
                                    if (!clip.isNullOrBlank()) code = clip
                                } catch (_: Exception) {}
                            }) { Text("📋 Pegar portapapeles") }
                        }
                    },
                    confirmButton = {
                        TextButton(onClick = {
                            if (code.isBlank()) return@TextButton
                            val finalName = name.ifBlank { "Extensión ${extensions.size + 1}" }
                            val updated = extensions.toMutableList()
                            val newExt = ExtensionManager.Script(finalName, code, true)
                            if (editingExt != null) {
                                val idx = updated.indexOfFirst { it.name == editingExt?.name && it.code == editingExt?.code }
                                if (idx >= 0) updated[idx] = newExt else updated.add(newExt)
                            } else {
                                updated.add(newExt)
                            }
                            extensions = updated
                            extManager.save(updated)
                            extManager.injectEnabled()
                            showExtDialog = false
                        }) { Text("Guardar") }
                    },
                    dismissButton = {
                        TextButton(onClick = { showExtDialog = false }) { Text("Cancelar") }
                    }
                )
            }
        }
    }

    override fun onDestroy() {
        controller?.release()
        super.onDestroy()
    }
}

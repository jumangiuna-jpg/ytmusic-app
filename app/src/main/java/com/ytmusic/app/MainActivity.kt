package com.ytmusic.app

import android.Manifest
import android.content.ComponentName
import android.content.pm.PackageManager
import android.os.Build
import android.os.Bundle
import android.webkit.WebView
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.core.app.ActivityCompat
import androidx.media3.common.MediaItem
import androidx.media3.session.MediaController
import androidx.media3.session.SessionToken
import com.google.common.util.concurrent.MoreExecutors
import kotlinx.coroutines.launch

class MainActivity : ComponentActivity() {
    private lateinit var repo: NewPipeRepository
    private lateinit var extManager: ExtensionManager
    private lateinit var lyricsFetcher: LyricsFetcher
    private lateinit var downloadHelper: DownloadHelper
    private var mediaController: MediaController? = null

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        repo = NewPipeRepository(this)
        extManager = ExtensionManager(this)
        lyricsFetcher = LyricsFetcher()
        downloadHelper = DownloadHelper(this)

        val hiddenWebView = WebView(this).apply {
            settings.javaScriptEnabled = true
            visibility = WebView.GONE
        }
        extManager.attachWebView(hiddenWebView)
        extManager.injectEnabled()

        // Permiso de notificaciones para Android 13+
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            if (checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED) {
                ActivityCompat.requestPermissions(this, arrayOf(Manifest.permission.POST_NOTIFICATIONS), 100)
            }
        }

        // Conectar MediaController al PlaybackService (reproducción en segundo plano)
        val sessionToken = SessionToken(this, ComponentName(this, PlaybackService::class.java))
        val controllerFuture = MediaController.Builder(this, sessionToken).buildAsync()
        controllerFuture.addListener({
            mediaController = controllerFuture.get()
        }, MoreExecutors.directExecutor())

        setContent {
            MaterialTheme {
                var query by remember { mutableStateOf("") }
                var results by remember { mutableStateOf(listOf<NewPipeRepository.SearchResult>()) }
                var lyrics by remember { mutableStateOf<String?>(null) }
                val scope = rememberCoroutineScope()
                val context = LocalContext.current

                Scaffold(
                    topBar = {
                        TextField(
                            value = query,
                            onValueChange = { query = it },
                            label = { Text("Buscar en YouTube Music") },
                            modifier = Modifier.fillMaxWidth().padding(16.dp)
                        )
                    }
                ) { padding ->
                    LazyColumn(modifier = Modifier.padding(padding)) {
                        item {
                            Button(
                                onClick = {
                                    scope.launch {
                                        results = repo.search(query)
                                    }
                                },
                                modifier = Modifier.padding(16.dp)
                            ) {
                                Text("Buscar")
                            }
                        }

                        items(results) { r ->
                            ListItem(
                                headlineContent = { Text(r.title) },
                                modifier = Modifier.clickable {
                                    scope.launch {
                                        val info = repo.getStreamInfo(r.videoId)
                                        val audio = info.audioStreams.firstOrNull()?.content
                                        if (audio != null) {
                                            mediaController?.let { controller ->
                                                controller.setMediaItem(MediaItem.fromUri(audio))
                                                controller.prepare()
                                                controller.play()
                                            }
                                        }
                                        // Obtener letras
                                        lyrics = lyricsFetcher.fetchLyrics(info.name, info.uploaderName ?: "")
                                    }
                                }
                            )
                        }

                        lyrics?.let { text ->
                            item {
                                Card(modifier = Modifier.padding(16.dp)) {
                                    Text(
                                        text = "Letra:\n\n$text",
                                        modifier = Modifier.padding(16.dp)
                                    )
                                }
                            }
                        }
                    }
                }
            }
        }
    }

    override fun onDestroy() {
        mediaController?.release()
        super.onDestroy()
    }
}

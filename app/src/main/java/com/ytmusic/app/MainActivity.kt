package com.ytmusic.app

import android.os.Bundle
import android.webkit.WebView
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import androidx.media3.common.MediaItem
import androidx.media3.common.Player
import androidx.media3.exoplayer.ExoPlayer
import kotlinx.coroutines.launch

class MainActivity : ComponentActivity() {
    private lateinit var repo: NewPipeRepository
    private lateinit var extManager: ExtensionManager
    private var player: ExoPlayer? = null

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        repo = NewPipeRepository(this)
        extManager = ExtensionManager(this)
        val hiddenWebView = WebView(this).apply { settings.javaScriptEnabled = true; visibility = WebView.GONE }
        extManager.attachWebView(hiddenWebView)
        extManager.injectEnabled()

        setContent {
            MaterialTheme {
                var query by remember { mutableStateOf("") }
                var results by remember { mutableStateOf(listOf<NewPipeRepository.SearchResult>()) }
                var current by remember { mutableStateOf<NewPipeRepository.SearchResult?>(null) }
                val scope = rememberCoroutineScope()

                Scaffold(topBar = { TextField(value = query, onValueChange = { query = it }, label = { Text("Buscar en YouTube Music") }, modifier = Modifier.fillMaxWidth().padding(16.dp)) }) { padding ->
                    LazyColumn(modifier = Modifier.padding(padding)) {
                        items(results) { r ->
                            ListItem(headlineContent = { Text(r.title) }, modifier = Modifier.clickable {
                                scope.launch {
                                    val info = repo.getStreamInfo(r.videoId)
                                    val audio = info.audioStreams.firstOrNull()?.content
                                    if (audio != null) {
                                        player?.release()
                                        player = ExoPlayer.Builder(this@MainActivity).build().also { p ->
                                            p.setMediaItem(MediaItem.fromUri(audio)); p.prepare(); p.play()
                                        }
                                        current = r
                                    }
                                }
                            })
                        }
                    }
                }
            }
        }
    }

    override fun onDestroy() { player?.release(); super.onDestroy() }
}

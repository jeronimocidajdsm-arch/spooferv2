package com.spoofer.music

import android.content.ComponentName
import android.net.Uri
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.compose.setContent
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.media3.common.MediaItem
import androidx.media3.session.MediaController
import androidx.media3.session.SessionToken
import com.google.common.util.concurrent.MoreExecutors

private val Bg = Color(0xFF090A0D)
private val Panel = Color(0xFF17191F)
private val Accent = Color(0xFFB7F36B)

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContent {
            MaterialTheme(colorScheme = darkColorScheme(
                background = Bg, surface = Panel, primary = Accent,
                onBackground = Color.White, onSurface = Color.White
            )) {
                SpooferScreen()
            }
        }
    }
}

@Composable
private fun SpooferScreen() {
    val context = androidx.compose.ui.platform.LocalContext.current
    var tracks by remember { mutableStateOf(listOf<Track>()) }
    var current by remember { mutableIntStateOf(-1) }
    var playing by remember { mutableStateOf(false) }
    var controller by remember { mutableStateOf<MediaController?>(null) }
    var showQueue by remember { mutableStateOf(false) }

    DisposableEffect(Unit) {
        val token = SessionToken(context, ComponentName(context, PlaybackService::class.java))
        val future = MediaController.Builder(context, token).buildAsync()
        future.addListener({ controller = runCatching { future.get() }.getOrNull() },
            MoreExecutors.directExecutor())
        onDispose { MediaController.releaseFuture(future) }
    }

    val picker = rememberLauncherForActivityResult(
        ActivityResultContracts.OpenMultipleDocuments()
    ) { uris: List<Uri> ->
        val added = uris.map { uri ->
            runCatching {
                context.contentResolver.takePersistableUriPermission(
                    uri, android.content.Intent.FLAG_GRANT_READ_URI_PERMISSION
                )
            }
            val name = context.contentResolver.query(uri, arrayOf(android.provider.OpenableColumns.DISPLAY_NAME), null, null, null)
                ?.use { c -> if (c.moveToFirst()) c.getString(0) else null } ?: "Faixa de áudio"
            Track(name, uri)
        }
        tracks = (tracks + added).distinctBy { it.uri }
    }

    Column(
        Modifier.fillMaxSize().background(Bg).statusBarsPadding().navigationBarsPadding().padding(20.dp)
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.weight(1f)) {
                Text("SPOOFER", color = Accent, style = MaterialTheme.typography.labelLarge, fontWeight = FontWeight.Bold)
                Text("Sua música. Do seu jeito.", color = Color.White, style = MaterialTheme.typography.headlineSmall, fontWeight = FontWeight.Bold)
            }
            IconButton(onClick = { picker.launch(arrayOf("audio/*")) }) {
                Icon(Icons.Default.Add, contentDescription = "Adicionar músicas", tint = Accent)
            }
        }
        Spacer(Modifier.height(24.dp))
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
            Text(if (showQueue) "Fila de reprodução" else "Sua biblioteca", style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.SemiBold)
            TextButton(onClick = { showQueue = !showQueue }) { Text(if (showQueue) "Biblioteca" else "Ver fila") }
        }
        if (tracks.isEmpty()) {
            Spacer(Modifier.weight(1f))
            Icon(Icons.Default.LibraryMusic, null, tint = Color.Gray, modifier = Modifier.size(64.dp).align(Alignment.CenterHorizontally))
            Spacer(Modifier.height(12.dp))
            Text("Sua biblioteca está vazia", color = Color.White, modifier = Modifier.align(Alignment.CenterHorizontally))
            Text("Toque em + para importar músicas do celular.", color = Color.Gray, modifier = Modifier.align(Alignment.CenterHorizontally))
            Spacer(Modifier.weight(1f))
        } else {
            LazyColumn(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                itemsIndexed(tracks) { index, track ->
                    Row(
                        Modifier.fillMaxWidth().background(Panel, RoundedCornerShape(14.dp))
                            .clickable {
                                current = index
                                controller?.let { player ->
                                    player.setMediaItems(tracks.map { MediaItem.fromUri(it.uri) }, index, 0L)
                                    player.prepare()
                                    player.play()
                                    playing = true
                                }
                            }.padding(14.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Icon(Icons.Default.MusicNote, null, tint = Accent)
                        Spacer(Modifier.width(12.dp))
                        Text(track.name, Modifier.weight(1f), maxLines = 1, color = Color.White)
                        if (index == current) Icon(Icons.Default.GraphicEq, null, tint = Accent)
                    }
                }
            }
        }
        if (current >= 0 && tracks.getOrNull(current) != null) {
            Column(Modifier.fillMaxWidth().background(Panel, RoundedCornerShape(20.dp)).padding(16.dp)) {
                Text("TOCANDO AGORA", color = Accent, style = MaterialTheme.typography.labelSmall)
                Text(tracks[current].name, color = Color.White, maxLines = 1, fontWeight = FontWeight.SemiBold)
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.Center, verticalAlignment = Alignment.CenterVertically) {
                    IconButton(onClick = { controller?.seekToPreviousMediaItem() }) {
                        Icon(Icons.Default.SkipPrevious, null, tint = Color.White, modifier = Modifier.size(34.dp))
                    }
                    IconButton(onClick = {
                        controller?.let { if (it.isPlaying) it.pause() else it.play() }
                        playing = !(controller?.isPlaying ?: false)
                    }) {
                        Icon(if (playing) Icons.Default.PauseCircleFilled else Icons.Default.PlayCircleFilled,
                            null, tint = Accent, modifier = Modifier.size(54.dp))
                    }
                    IconButton(onClick = { controller?.seekToNextMediaItem() }) {
                        Icon(Icons.Default.SkipNext, null, tint = Color.White, modifier = Modifier.size(34.dp))
                    }
                }
            }
        }
        Spacer(Modifier.height(8.dp))
        Text("OFFLINE • ARQUIVOS DO SEU DISPOSITIVO", color = Color.Gray, style = MaterialTheme.typography.labelSmall, modifier = Modifier.align(Alignment.CenterHorizontally))
    }
}

private data class Track(val name: String, val uri: Uri)

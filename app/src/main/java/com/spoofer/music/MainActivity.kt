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
import androidx.compose.foundation.lazy.items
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
import androidx.documentfile.provider.DocumentFile
import androidx.media3.common.MediaItem
import androidx.media3.common.MediaMetadata
import androidx.media3.common.Player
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
            MaterialTheme(colorScheme = darkColorScheme(background = Bg, surface = Panel, primary = Accent)) {
                SpooferScreen()
            }
        }
    }
}

@Composable
private fun SpooferScreen() {
    val context = androidx.compose.ui.platform.LocalContext.current
    var tracks by remember { mutableStateOf(listOf<Track>()) }
    var currentUri by remember { mutableStateOf<Uri?>(null) }
    var currentName by remember { mutableStateOf("") }
    var playing by remember { mutableStateOf(false) }
    var controller by remember { mutableStateOf<MediaController?>(null) }
    var showQueue by remember { mutableStateOf(false) }
    var shuffle by remember { mutableStateOf(false) }
    var queued by remember { mutableStateOf(listOf<Track>()) }
    var selectedAlbum by remember { mutableStateOf<String?>(null) }

    DisposableEffect(Unit) {
        val token = SessionToken(context, ComponentName(context, PlaybackService::class.java))
        val future = MediaController.Builder(context, token).buildAsync()
        future.addListener({
            controller = runCatching { future.get() }.getOrNull()
            controller?.addListener(object : Player.Listener {
                override fun onIsPlayingChanged(isPlaying: Boolean) { playing = isPlaying }
                override fun onMediaItemTransition(mediaItem: MediaItem?, reason: Int) {
                    currentUri = mediaItem?.localConfiguration?.uri
                    currentName = mediaItem?.mediaMetadata?.title?.toString().orEmpty()
                    queued = queued.drop(1).filter { it.uri != currentUri }
                }
            })
        }, MoreExecutors.directExecutor())
        onDispose { MediaController.releaseFuture(future) }
    }

    val audioPicker = rememberLauncherForActivityResult(ActivityResultContracts.OpenMultipleDocuments()) { uris ->
        val added = uris.map { uri ->
            runCatching { context.contentResolver.takePersistableUriPermission(uri, android.content.Intent.FLAG_GRANT_READ_URI_PERMISSION) }
            val name = context.contentResolver.query(uri, arrayOf(android.provider.OpenableColumns.DISPLAY_NAME), null, null, null)
                ?.use { c -> if (c.moveToFirst()) c.getString(0) else null } ?: "Faixa de áudio"
            Track(name, uri, "Músicas importadas")
        }
        tracks = (tracks + added).distinctBy { it.uri }
    }

    val folderPicker = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocumentTree()) { uri ->
        if (uri != null) {
            runCatching { context.contentResolver.takePersistableUriPermission(uri, android.content.Intent.FLAG_GRANT_READ_URI_PERMISSION) }
            val folder = DocumentFile.fromTreeUri(context, uri)
            val albumName = folder?.name ?: "Álbum"
            val found = mutableListOf<Track>()
            fun scan(dir: DocumentFile) {
                dir.listFiles().forEach { file ->
                    if (file.isDirectory) scan(file)
                    else if (file.type?.startsWith("audio/") == true || file.name?.substringAfterLast('.', "")?.lowercase() in listOf("mp3","m4a","aac","flac","ogg","wav","opus")) {
                        found.add(Track(file.name ?: "Faixa", file.uri, albumName))
                    }
                }
            }
            folder?.let { scan(it) }
            tracks = (tracks + found).distinctBy { it.uri }
            selectedAlbum = albumName
        }
    }

    val albums = tracks.map { it.album }.distinct()
    val visibleTracks = tracks.filter { selectedAlbum == null || it.album == selectedAlbum }

    fun playFrom(track: Track) {
        val base = if (shuffle) visibleTracks.shuffled() else visibleTracks
        val ordered = listOf(track) + base.filter { it.uri != track.uri }
        controller?.let { player ->
            player.setMediaItems(ordered.map { MediaItem.Builder().setUri(it.uri).setMediaMetadata(MediaMetadata.Builder().setTitle(it.name).build()).build() })
            player.prepare()
            player.play()
            currentUri = track.uri
            currentName = track.name
            queued = emptyList()
        }
    }

    Column(Modifier.fillMaxSize().background(Bg).statusBarsPadding().navigationBarsPadding().padding(18.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.weight(1f)) {
                Text("SPOOFER", color = Accent, style = MaterialTheme.typography.labelLarge, fontWeight = FontWeight.Bold)
                Text("Sua música. Do seu jeito.", color = Color.White, style = MaterialTheme.typography.headlineSmall, fontWeight = FontWeight.Bold)
            }
            IconButton(onClick = { folderPicker.launch(null) }) { Icon(Icons.Default.FolderOpen, "Importar pasta", tint = Accent) }
            IconButton(onClick = { audioPicker.launch(arrayOf("audio/*")) }) { Icon(Icons.Default.Add, "Adicionar músicas", tint = Accent) }
        }
        Spacer(Modifier.height(14.dp))
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
            FilterChip(selected = !showQueue, onClick = { showQueue = false }, label = { Text("Biblioteca") })
            FilterChip(selected = showQueue, onClick = { showQueue = true }, label = { Text("Fila ${queued.size}") }, leadingIcon = { Icon(Icons.Default.QueueMusic, null) })
            Spacer(Modifier.weight(1f))
            FilledTonalButton(onClick = { shuffle = !shuffle }) {
                Icon(if (shuffle) Icons.Default.Shuffle else Icons.Default.FormatListNumbered, null)
                Spacer(Modifier.width(5.dp))
                Text(if (shuffle) "Aleatório" else "Em ordem")
            }
        }
        if (!showQueue) {
            Spacer(Modifier.height(12.dp))
            Text("Álbuns / pastas", color = Color.White, fontWeight = FontWeight.SemiBold)
            androidx.compose.foundation.lazy.LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp), contentPadding = PaddingValues(vertical = 8.dp)) {
                item { FilterChip(selected = selectedAlbum == null, onClick = { selectedAlbum = null }, label = { Text("Tudo") }) }
                items(albums) { album ->
                    FilterChip(selected = selectedAlbum == album, onClick = { selectedAlbum = album }, label = { Text(album) })
                }
            }
        }
        Text(if (showQueue) "Próximas músicas" else if (selectedAlbum == null) "Sua biblioteca" else selectedAlbum ?: "Sua biblioteca",
            color = Color.White, style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.SemiBold)
        val list = if (showQueue) queued else visibleTracks
        if (list.isEmpty()) {
            Box(Modifier.weight(1f).fillMaxWidth(), contentAlignment = Alignment.Center) {
                Column(horizontalAlignment = Alignment.CenterHorizontally) {
                    Icon(if (showQueue) Icons.Default.QueueMusic else Icons.Default.LibraryMusic, null, tint = Color.Gray, modifier = Modifier.size(56.dp))
                    Text(if (showQueue) "Sua fila está vazia" else "Adicione músicas ou importe uma pasta", color = Color.Gray)
                }
            }
        } else {
            LazyColumn(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(7.dp), contentPadding = PaddingValues(vertical = 12.dp)) {
                items(list, key = { it.uri.toString() }) { track ->
                    Row(Modifier.fillMaxWidth().background(Panel, RoundedCornerShape(14.dp)).clickable { if (!showQueue) playFrom(track) }.padding(horizontal = 12.dp, vertical = 13.dp), verticalAlignment = Alignment.CenterVertically) {
                        Icon(Icons.Default.MusicNote, null, tint = Accent)
                        Spacer(Modifier.width(10.dp))
                        Column(Modifier.weight(1f)) {
                            Text(track.name, color = Color.White, maxLines = 1)
                            Text(track.album, color = Color.Gray, style = MaterialTheme.typography.labelSmall, maxLines = 1)
                        }
                        if (!showQueue) IconButton(onClick = {
                            val player = controller
                            if (player != null && player.mediaItemCount > 0) {
                                val insertAt = (player.currentMediaItemIndex + 1).coerceAtLeast(0)
                                player.addMediaItem(insertAt, MediaItem.Builder().setUri(track.uri).setMediaMetadata(MediaMetadata.Builder().setTitle(track.name).build()).build())
                                queued = listOf(track) + queued.filter { it.uri != track.uri }
                            } else playFrom(track)
                        }) { Icon(Icons.Default.PlaylistAdd, "Tocar a seguir", tint = Accent) }
                    }
                }
            }
        }
        if (currentUri != null) {
            Column(Modifier.fillMaxWidth().background(Panel, RoundedCornerShape(18.dp)).padding(14.dp)) {
                Text("TOCANDO AGORA", color = Accent, style = MaterialTheme.typography.labelSmall)
                Text(currentName, color = Color.White, maxLines = 1, fontWeight = FontWeight.SemiBold)
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.Center, verticalAlignment = Alignment.CenterVertically) {
                    IconButton(onClick = { controller?.seekToPreviousMediaItem() }) { Icon(Icons.Default.SkipPrevious, null, tint = Color.White, modifier = Modifier.size(32.dp)) }
                    IconButton(onClick = { controller?.let { if (it.isPlaying) it.pause() else it.play() } }) {
                        Icon(if (playing) Icons.Default.PauseCircleFilled else Icons.Default.PlayCircleFilled, null, tint = Accent, modifier = Modifier.size(48.dp))
                    }
                    IconButton(onClick = { controller?.seekToNextMediaItem() }) { Icon(Icons.Default.SkipNext, null, tint = Color.White, modifier = Modifier.size(32.dp)) }
                }
            }
        }
        Spacer(Modifier.height(6.dp))
        Text("OFFLINE • ARQUIVOS DO SEU DISPOSITIVO", color = Color.Gray, style = MaterialTheme.typography.labelSmall, modifier = Modifier.align(Alignment.CenterHorizontally))
    }
}

private data class Track(val name: String, val uri: Uri, val album: String)

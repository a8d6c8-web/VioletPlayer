package com.violet.player

import android.Manifest
import android.os.Build
import android.os.Bundle
import android.content.ComponentName
import android.content.ContentUris
import android.provider.MediaStore
import android.net.Uri
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp
import androidx.media3.common.MediaItem
import androidx.media3.common.MediaMetadata
import androidx.media3.session.MediaController
import androidx.media3.session.SessionToken
import kotlinx.coroutines.delay

data class Track(val uri: Uri, val title: String, val artist: String, val folder: String)
class MainActivity : ComponentActivity() {
 private var tracks by mutableStateOf(listOf<Track>())
 private var controller by mutableStateOf<MediaController?>(null)
 private val permission = registerForActivityResult(ActivityResultContracts.RequestPermission()) { if(it) scan() }
 private val picker = registerForActivityResult(ActivityResultContracts.OpenMultipleDocuments()) { uris ->
  tracks = (tracks + uris.map { uri ->
   try { contentResolver.takePersistableUriPermission(uri, android.content.Intent.FLAG_GRANT_READ_URI_PERMISSION) } catch (_: SecurityException) {}
   val name = contentResolver.query(uri, arrayOf(android.provider.OpenableColumns.DISPLAY_NAME), null,null,null)?.use { if(it.moveToFirst()) it.getString(0) else null } ?: "Audio"
   Track(uri,name,"","Imported")
  }).distinctBy { it.uri }
 }
 private fun scan() {
  val base = MediaStore.Audio.Media.EXTERNAL_CONTENT_URI
  val folder = if(Build.VERSION.SDK_INT >= 29) "relative_path" else "_data"
  val result = mutableListOf<Track>()
  try {
   contentResolver.query(base,arrayOf("_id","title","artist",folder),null,null,"title ASC")?.use { c ->
    while(c.moveToNext()) result.add(Track(ContentUris.withAppendedId(base,c.getLong(0)),c.getString(1) ?: "Audio",c.getString(2) ?: "",(c.getString(3) ?: "").let { if(Build.VERSION.SDK_INT < 29) it.substringBeforeLast('/') else it }))
   }
   tracks = (result + tracks).distinctBy { it.uri }
  } catch (_: SecurityException) {}
 }
 private val future by lazy { MediaController.Builder(this, SessionToken(this,ComponentName(this,PlaybackService::class.java))).buildAsync() }
 override fun onCreate(savedInstanceState: Bundle?) {
  super.onCreate(savedInstanceState)
  future.addListener({ if(!isDestroyed) controller = runCatching { future.get() }.getOrNull() }, mainExecutorCompat())
  val perm = if(Build.VERSION.SDK_INT >= 33) Manifest.permission.READ_MEDIA_AUDIO else Manifest.permission.READ_EXTERNAL_STORAGE
  if(checkSelfPermission(perm)==android.content.pm.PackageManager.PERMISSION_GRANTED) scan() else permission.launch(perm)
  setContent { MaterialTheme(colorScheme=darkColorScheme(primary=Color(0xFFC9A7FF),background=Color(0xFF14111C),surface=Color(0xFF211B2D))) { Screen() } }
 }
 private fun mainExecutorCompat() = java.util.concurrent.Executor { runOnUiThread(it) }
 override fun onDestroy() { MediaController.releaseFuture(future); super.onDestroy() }
 @Composable private fun Screen() {
  var query by remember { mutableStateOf("") }
  var folder by remember { mutableStateOf<String?>(null) }
  var foldersOpen by remember { mutableStateOf(false) }
  var now by remember { mutableStateOf("") }
  var playing by remember { mutableStateOf(false) }
  var pos by remember { mutableLongStateOf(0L) }
  var duration by remember { mutableLongStateOf(0L) }
  val player = controller
  LaunchedEffect(player) { while(true) { now=player?.mediaMetadata?.title?.toString() ?: ""; playing=player?.isPlaying ?: false; pos=player?.currentPosition ?: 0; duration=(player?.duration ?: 0).coerceAtLeast(0); delay(400) } }
  val visible = tracks.filter { (folder==null || it.folder==folder) && (it.title.contains(query,true)||it.artist.contains(query,true)) }
  Surface(modifier=Modifier.fillMaxSize()) {
   Column(Modifier.fillMaxSize().systemBarsPadding().padding(16.dp)) {
    Text("Violet Player",style=MaterialTheme.typography.headlineLarge,color=MaterialTheme.colorScheme.primary)
    Text("Твоя музыка • без рекламы")
    Spacer(Modifier.height(12.dp))
    OutlinedTextField(query,{query=it},label={Text("Поиск музыки")},singleLine=true,modifier=Modifier.fillMaxWidth())
    Row(horizontalArrangement=Arrangement.spacedBy(8.dp)) {
     TextButton(onClick={picker.launch(arrayOf("audio/*"))}) { Text("Добавить") }
     Box { TextButton(onClick={foldersOpen=true}) { Text("Папки") }
      DropdownMenu(expanded=foldersOpen,onDismissRequest={foldersOpen=false}) {
       DropdownMenuItem(text={Text("Все треки")},onClick={folder=null;foldersOpen=false})
       tracks.map{it.folder}.distinct().sorted().forEach { f -> DropdownMenuItem(text={Text(f.ifBlank{"Без папки"})},onClick={folder=f;foldersOpen=false}) }
      }
     }
     TextButton(onClick={scan()}) { Text("Обновить") }
    }
    Text("Треков: "+visible.size)
    LazyColumn(Modifier.weight(1f)) {
     items(visible) { t ->
      TextButton(enabled=player!=null,onClick={
       player?.let { p -> p.setMediaItems(visible.map { MediaItem.Builder().setUri(it.uri).setMediaMetadata(MediaMetadata.Builder().setTitle(it.title).setArtist(it.artist).build()).build() },visible.indexOf(t),0);p.prepare();p.play() }
      },modifier=Modifier.fillMaxWidth()) { Column(Modifier.fillMaxWidth()) { Text(t.title,style=MaterialTheme.typography.titleMedium);Text(t.artist,style=MaterialTheme.typography.bodySmall) } }
      HorizontalDivider()
     }
    }
    if(visible.isEmpty()) Text("Добавь музыку с телефона или разреши доступ к аудио.")
    Card(Modifier.fillMaxWidth()) { Column(Modifier.padding(12.dp)) {
     Text(now.ifBlank{"Выбери трек"},style=MaterialTheme.typography.titleMedium)
     Slider(value=if(duration>0) (pos.toFloat()/duration).coerceIn(0f,1f) else 0f,onValueChange={if(duration>0) player?.seekTo((it*duration).toLong())},enabled=duration>0)
     Row(Modifier.fillMaxWidth(),horizontalArrangement=Arrangement.SpaceEvenly) {
      TextButton(onClick={player?.seekToPreviousMediaItem()}){Text("◀◀")}
      Button(onClick={if(playing) player?.pause() else player?.play()},enabled=player!=null){Text(if(playing)"Пауза" else "Играть")}
      TextButton(onClick={player?.seekToNextMediaItem()}){Text("▶▶")}
     }
    } }
   }
  }
 }
}

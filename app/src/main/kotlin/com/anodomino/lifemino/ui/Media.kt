package com.anodomino.lifemino.ui

import android.Manifest
import android.content.Context
import android.content.pm.PackageManager
import android.location.Location
import android.location.LocationManager
import android.media.MediaPlayer
import android.media.MediaRecorder
import android.os.Build
import android.os.CancellationSignal
import android.widget.MediaController
import android.widget.VideoView
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.*
import androidx.compose.foundation.gestures.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.pager.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.*
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.*
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import androidx.core.content.ContextCompat
import androidx.core.location.LocationManagerCompat
import coil3.compose.AsyncImage
import com.anodomino.lifemino.core.InputProblem
import com.anodomino.lifemino.data.Media
import java.io.File
import kotlin.coroutines.resume
import kotlinx.coroutines.*

fun Long.clock(): String = (this / 1000).let { "%d:%02d".format(it / 60, it % 60) }

/** A photo or the first picture of a video. */
@Composable
fun Picture(media: Media, modifier: Modifier = Modifier, scale: ContentScale = ContentScale.Crop) {
    val file = LocalCore.current.media.file(media)
    Box(modifier.clip(MaterialTheme.shapes.medium).background(MaterialTheme.colorScheme.surfaceVariant), Alignment.Center) {
        if (file.exists()) {
            AsyncImage(file, media.description.ifEmpty { if (media.type == Media.VIDEO) "Video" else "Photo" }, Modifier.fillMaxSize(), contentScale = scale)
            if (media.type == Media.VIDEO) Surface(shape = CircleShape, color = Navy, contentColor = Color.White) { Icon(Icons.Rounded.PlayArrow, null, Modifier.padding(6.dp).size(28.dp)) }
        } else Column(Modifier.padding(8.dp), horizontalAlignment = Alignment.CenterHorizontally) {
            Icon(Icons.Rounded.CloudOff, null, tint = MaterialTheme.colorScheme.onSurfaceVariant)
            Text("Not restored yet", style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
    }
}

@Composable
fun FullScreen(all: List<Media>, first: Media, close: () -> Unit) = Dialog(close, DialogProperties(usePlatformDefaultWidth = false, decorFitsSystemWindows = false)) {
    val pager = rememberPagerState(all.indexOf(first).coerceAtLeast(0)) { all.size }
    Box(Modifier.fillMaxSize().background(Color.Black)) {
        var zoom by remember(pager.currentPage) { mutableFloatStateOf(1f) }
        var shift by remember(pager.currentPage) { mutableStateOf(androidx.compose.ui.geometry.Offset.Zero) }
        HorizontalPager(pager, Modifier.fillMaxSize(), userScrollEnabled = zoom == 1f) { index ->
            val media = all[index]
            if (media.type == Media.VIDEO) VideoPlayer(LocalCore.current.media.file(media), index == pager.currentPage)
            else AsyncImage(LocalCore.current.media.file(media), media.description.ifEmpty { "Photo" }, Modifier.fillMaxSize()
                .transformable(rememberTransformableState { change, pan, _ -> zoom = (zoom * change).coerceIn(1f, 5f); shift = if (zoom == 1f) androidx.compose.ui.geometry.Offset.Zero else shift + pan }, canPan = { zoom > 1f })
                .graphicsLayer { if (index == pager.currentPage) { scaleX = zoom; scaleY = zoom; translationX = shift.x; translationY = shift.y } }, contentScale = ContentScale.Fit)
        }
        FilledTonalIconButton(close, Modifier.safeDrawingPadding().padding(12.dp)) { Icon(Icons.Rounded.Close, "Close") }
    }
}

@Composable
private fun VideoPlayer(file: File, active: Boolean) {
    var view by remember { mutableStateOf<VideoView?>(null) }
    AndroidView({ context -> VideoView(context).apply { setVideoPath(file.path); setMediaController(MediaController(context).also { it.setAnchorView(this) }); setOnErrorListener { _, _, _ -> true }; view = this } }, Modifier.fillMaxWidth().wrapContentHeight().then(Modifier.fillMaxSize()))
    LaunchedEffect(active, view) { if (active) view?.start() else view?.pause() }
    DisposableEffect(Unit) { onDispose { view?.stopPlayback() } }
}

@Composable
fun VoicePlayer(media: Media, onRemove: (() -> Unit)? = null) {
    val file = LocalCore.current.media.file(media)
    val actions = LocalActions.current
    var player by remember { mutableStateOf<MediaPlayer?>(null) }
    var at by remember { mutableLongStateOf(0) }
    fun stop() { player?.release(); player = null; at = 0 }
    DisposableEffect(media.id) { onDispose { stop() } }
    LaunchedEffect(player) { while (player != null) { at = player?.currentPosition?.toLong() ?: 0; delay(200) } }
    Surface(shape = CircleShape, color = MaterialTheme.colorScheme.secondaryContainer) {
        Row(Modifier.fillMaxWidth().padding(6.dp, 4.dp, if (onRemove == null) 18.dp else 4.dp, 4.dp), Arrangement.spacedBy(10.dp), Alignment.CenterVertically) {
            FilledIconButton({
                if (player != null) stop() else runCatching {
                    player = MediaPlayer().apply { setDataSource(file.path); prepare(); setOnCompletionListener { stop() }; start() }
                }.onFailure { actions.say(if (file.exists()) "This recording cannot be played." else "This recording has not been restored yet.") }
            }) { Icon(if (player == null) Icons.Rounded.PlayArrow else Icons.Rounded.Stop, if (player == null) "Play voice note" else "Stop") }
            Bar(if (media.durationMs != null && media.durationMs > 0) at.toFloat() / media.durationMs else 0f, Modifier.weight(1f))
            Text((if (player != null) at else media.durationMs ?: 0).clock(), style = MaterialTheme.typography.labelLarge)
            if (onRemove != null) IconButton(onRemove) { Icon(Icons.Rounded.Close, "Remove voice note") }
        }
    }
}

/** Records in small, widely readable files: about half a megabyte a minute. */
class VoiceRecorder(private val context: Context, private val file: File) {
    private var recorder: MediaRecorder? = null
    fun start() {
        @Suppress("DEPRECATION")
        recorder = (if (Build.VERSION.SDK_INT >= 31) MediaRecorder(context) else MediaRecorder()).apply {
            setAudioSource(MediaRecorder.AudioSource.MIC); setOutputFormat(MediaRecorder.OutputFormat.MPEG_4); setAudioEncoder(MediaRecorder.AudioEncoder.AAC)
            setAudioEncodingBitRate(64_000); setAudioSamplingRate(44_100); setOutputFile(file.path); prepare(); start()
        }
    }
    /** Null when it was too short to hold any sound. */
    fun stop(): File? { val ok = runCatching { recorder?.stop() }.isSuccess; recorder?.release(); recorder = null; return file.takeIf { ok && it.length() > 0 } }
}

/** Asks for the permission only when it is needed, and explains it when it was refused. */
@Composable
fun rememberPermission(permission: String, refused: String, then: () -> Unit): () -> Unit {
    val context = LocalContext.current
    val actions = LocalActions.current
    val core = LocalCore.current
    val launcher = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { if (it) then() else actions.say(refused) }
    return { if (ContextCompat.checkSelfPermission(context, permission) == PackageManager.PERMISSION_GRANTED) then() else { core.lock.expectingReturn = false; launcher.launch(permission) } }
}

@Composable
fun rememberNotificationRequest(): () -> Unit {
    val core = LocalCore.current
    val context = LocalContext.current
    var asking by androidx.compose.runtime.saveable.rememberSaveable { mutableStateOf(false) }
    val exact = { if (!com.anodomino.lifemino.work.Alarms.canBeExact(context) && !core.local.askedExact) { core.local.askedExact = true; asking = true } }
    if (asking) AlertDialog({ asking = false }, { Button({ asking = false; openExactSettings(context) }) { Text("Open settings") } }, dismissButton = { TextButton({ asking = false }) { Text("Not now") } }, title = { Text("On time, please?") },
        text = { Text("Android may show reminders up to an hour late. To get them on the minute, allow “Alarms & reminders” for Lifemino.") })
    if (Build.VERSION.SDK_INT < 33) return exact
    return rememberPermission(Manifest.permission.POST_NOTIFICATIONS, "Reminders stay silent until you allow notifications in Android's settings.", exact)
}

fun openExactSettings(context: Context) {
    if (Build.VERSION.SDK_INT >= 31) runCatching { context.startActivity(android.content.Intent(android.provider.Settings.ACTION_REQUEST_SCHEDULE_EXACT_ALARM, android.net.Uri.parse("package:${context.packageName}"))) }
}

object Place {
    /** One reading of where the phone is. Nothing is looked up online. */
    @android.annotation.SuppressLint("MissingPermission")
    suspend fun current(context: Context): Location {
        val manager = context.getSystemService(LocationManager::class.java)
        if (!LocationManagerCompat.isLocationEnabled(manager)) throw InputProblem("Location is switched off on this phone. You can still type the name of the place.")
        val providers = listOf("fused", LocationManager.NETWORK_PROVIDER, LocationManager.GPS_PROVIDER).filter { runCatching { manager.isProviderEnabled(it) }.getOrDefault(false) }
        for (provider in providers) withTimeoutOrNull(12_000) {
            suspendCancellableCoroutine { waiting ->
                val stop = CancellationSignal()
                waiting.invokeOnCancellation { stop.cancel() }
                LocationManagerCompat.getCurrentLocation(manager, provider, stop, ContextCompat.getMainExecutor(context)) { if (waiting.isActive) waiting.resume(it) }
            }
        }?.let { return it }
        providers.firstNotNullOfOrNull { manager.getLastKnownLocation(it) }?.let { return it }
        throw InputProblem("Your location could not be found just now. You can type the name of the place.")
    }

    fun metres(aLat: Double, aLon: Double, bLat: Double, bLon: Double) = FloatArray(1).also { Location.distanceBetween(aLat, aLon, bLat, bLon, it) }[0]
}

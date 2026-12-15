package com.example.callrecorder

import android.Manifest
import android.content.ContentUris
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.media.MediaPlayer
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.os.Environment
import android.provider.MediaStore
import androidx.activity.ComponentActivity
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.compose.setContent
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.content.ContextCompat
import kotlinx.coroutines.delay

data class CallRecording(val uri: Uri, val name: String)

private val Ink = Color(0xFF101C2C)
private val DeepBlue = Color(0xFF142943)
private val Teal = Color(0xFF48D7C1)
private val SoftWhite = Color(0xFFF3F7FA)
private val Muted = Color(0xFFB5C5D3)
private val CardBlue = Color(0xFF1C344D)

class MainActivity : ComponentActivity() {
    private var player: MediaPlayer? = null
    private var playingUri: Uri? = null

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        val prefs = getPreferences(Context.MODE_PRIVATE)
        val permissionsReady =
            ContextCompat.checkSelfPermission(this, Manifest.permission.RECORD_AUDIO) == PackageManager.PERMISSION_GRANTED &&
                ContextCompat.checkSelfPermission(this, Manifest.permission.READ_PHONE_STATE) == PackageManager.PERMISSION_GRANTED
        if (prefs.getBoolean("auto_record", false) && permissionsReady) {
            ContextCompat.startForegroundService(this, Intent(this, CallMonitorService::class.java))
        }

        setContent {
            val colors = darkColorScheme(
                primary = Teal,
                onPrimary = Ink,
                secondary = Color(0xFF8CB8FF),
                background = Ink,
                surface = CardBlue,
                onSurface = SoftWhite,
                onBackground = SoftWhite
            )
            MaterialTheme(colorScheme = colors) {
                var autoRecord by remember { mutableStateOf(getPreferences(Context.MODE_PRIVATE).getBoolean("auto_record", false)) }
                var message by remember { mutableStateOf("") }
                var recordings by remember { mutableStateOf(emptyList<CallRecording>()) }

                fun refresh() { recordings = loadRecordings() }

                val permissionLauncher = rememberLauncherForActivityResult(
                    ActivityResultContracts.RequestMultiplePermissions()
                ) { result ->
                    val granted = result[Manifest.permission.RECORD_AUDIO] == true &&
                        result[Manifest.permission.READ_PHONE_STATE] == true &&
                        (Build.VERSION.SDK_INT < 33 ||
                            result[Manifest.permission.POST_NOTIFICATIONS] == true ||
                            ContextCompat.checkSelfPermission(this, Manifest.permission.POST_NOTIFICATIONS) == PackageManager.PERMISSION_GRANTED)
                    if (granted) {
                        getPreferences(Context.MODE_PRIVATE).edit().putBoolean("auto_record", true).apply()
                        autoRecord = true
                        ContextCompat.startForegroundService(this, Intent(this, CallMonitorService::class.java))
                        message = "Call monitoring is enabled."
                    } else {
                        autoRecord = false
                        getPreferences(Context.MODE_PRIVATE).edit().putBoolean("auto_record", false).apply()
                        message = "Permissions are needed to monitor calls."
                    }
                }

                LaunchedEffect(Unit) {
                    while (true) { refresh(); delay(2_000) }
                }

                Box(
                    Modifier.fillMaxSize().background(
                        Brush.verticalGradient(listOf(Ink, DeepBlue, Color(0xFF0C2634)))
                    )
                ) {
                    Column(
                        Modifier.fillMaxSize().statusBarsPadding().navigationBarsPadding()
                            .padding(horizontal = 20.dp, vertical = 16.dp),
                        verticalArrangement = Arrangement.spacedBy(18.dp)
                    ) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Surface(shape = RoundedCornerShape(17.dp), color = Teal.copy(alpha = 0.15f)) {
                                Box(Modifier.size(52.dp), contentAlignment = Alignment.Center) {
                                    Text("◖))", color = Teal, fontSize = 21.sp, fontWeight = FontWeight.Bold)
                                }
                            }
                            Spacer(Modifier.width(13.dp))
                            Column(Modifier.weight(1f)) {
                                Text("CALL RECORDER", color = Teal, fontSize = 11.sp, fontWeight = FontWeight.Bold, letterSpacing = 2.sp)
                                Text("Your conversations", color = SoftWhite, fontSize = 25.sp, fontWeight = FontWeight.Bold)
                            }
                            Surface(shape = CircleShape, color = Color.White.copy(alpha = 0.08f)) {
                                Text("●", color = if (autoRecord) Teal else Muted, modifier = Modifier.padding(12.dp), fontSize = 12.sp)
                            }
                        }

                        Card(
                            colors = CardDefaults.cardColors(containerColor = CardBlue),
                            shape = RoundedCornerShape(24.dp),
                            elevation = CardDefaults.cardElevation(defaultElevation = 5.dp)
                        ) {
                            Column(Modifier.fillMaxWidth().padding(20.dp), verticalArrangement = Arrangement.spacedBy(14.dp)) {
                                Row(verticalAlignment = Alignment.CenterVertically) {
                                    Column(Modifier.weight(1f)) {
                                        Text("AUTOMATIC RECORDING", color = Muted, fontSize = 10.sp, fontWeight = FontWeight.Bold, letterSpacing = 1.5.sp)
                                        Spacer(Modifier.height(5.dp))
                                        Text(if (autoRecord) "You're all set" else "Recording is paused", color = SoftWhite, fontSize = 21.sp, fontWeight = FontWeight.SemiBold)
                                        Text(
                                            if (autoRecord) "Incoming and outgoing calls are monitored" else "Turn this on to monitor incoming and outgoing calls",
                                            color = Muted, fontSize = 12.sp
                                        )
                                    }
                                    Switch(
                                        checked = autoRecord,
                                        onCheckedChange = { enabled ->
                                            if (enabled) {
                                                val permissions = mutableListOf(Manifest.permission.RECORD_AUDIO, Manifest.permission.READ_PHONE_STATE)
                                                if (Build.VERSION.SDK_INT >= 33) permissions += Manifest.permission.POST_NOTIFICATIONS
                                                permissionLauncher.launch(permissions.toTypedArray())
                                            } else {
                                                stopService(Intent(this@MainActivity, CallMonitorService::class.java))
                                                getPreferences(Context.MODE_PRIVATE).edit().putBoolean("auto_record", false).apply()
                                                autoRecord = false
                                                message = "Automatic recording is off."
                                            }
                                        }
                                    )
                                }
                                HorizontalDivider(color = Color.White.copy(alpha = 0.10f))
                                Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
                                    StatusPill("INCOMING", true)
                                    StatusPill("OUTGOING", true)
                                    Spacer(Modifier.weight(1f))
                                    Text("Auto-save", color = Teal, fontSize = 11.sp, fontWeight = FontWeight.SemiBold)
                                }
                            }
                        }

                        Card(
                            colors = CardDefaults.cardColors(containerColor = Color(0xFF243B50).copy(alpha = 0.92f)),
                            shape = RoundedCornerShape(18.dp)
                        ) {
                            Row(Modifier.padding(15.dp), verticalAlignment = Alignment.Top) {
                                Text("ⓘ", color = Color(0xFFFFD27D), fontSize = 19.sp)
                                Spacer(Modifier.width(10.dp))
                                Column {
                                    Text("A note about call audio", color = SoftWhite, fontWeight = FontWeight.SemiBold, fontSize = 13.sp)
                                    Spacer(Modifier.height(4.dp))
                                    Text(
                                        "Get everyone’s consent before recording. Android may restrict call audio; this app uses the microphone and cannot guarantee both voices will be captured. Speakerphone may be needed.",
                                        color = Muted, fontSize = 11.sp, lineHeight = 16.sp
                                    )
                                }
                            }
                        }

                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Column(Modifier.weight(1f)) {
                                Text("Your recordings", color = SoftWhite, fontSize = 20.sp, fontWeight = FontWeight.Bold)
                                Text("${recordings.size} saved file${if (recordings.size == 1) "" else "s"}", color = Muted, fontSize = 12.sp)
                            }
                            TextButton(onClick = { refresh() }) { Text("↻  Refresh", color = Teal) }
                        }

                        if (recordings.isEmpty()) {
                            Card(
                                modifier = Modifier.fillMaxWidth().weight(1f),
                                colors = CardDefaults.cardColors(containerColor = Color.White.copy(alpha = 0.055f)),
                                shape = RoundedCornerShape(22.dp)
                            ) {
                                Column(
                                    Modifier.fillMaxSize().padding(24.dp),
                                    horizontalAlignment = Alignment.CenterHorizontally,
                                    verticalArrangement = Arrangement.Center
                                ) {
                                    Surface(shape = CircleShape, color = Teal.copy(alpha = 0.12f)) {
                                        Text("♫", color = Teal, fontSize = 30.sp, modifier = Modifier.padding(20.dp))
                                    }
                                    Spacer(Modifier.height(15.dp))
                                    Text("Nothing recorded yet", color = SoftWhite, fontWeight = FontWeight.SemiBold, fontSize = 17.sp)
                                    Spacer(Modifier.height(6.dp))
                                    Text("Your saved calls will appear here after you hang up.", color = Muted, fontSize = 12.sp)
                                }
                            }
                        } else {
                            LazyColumn(
                                Modifier.weight(1f),
                                verticalArrangement = Arrangement.spacedBy(10.dp),
                                contentPadding = PaddingValues(bottom = 8.dp)
                            ) {
                                items(recordings, key = { it.uri.toString() }) { recording ->
                                    Card(
                                        colors = CardDefaults.cardColors(containerColor = CardBlue),
                                        shape = RoundedCornerShape(17.dp)
                                    ) {
                                        Row(
                                            Modifier.fillMaxWidth().padding(13.dp),
                                            verticalAlignment = Alignment.CenterVertically
                                        ) {
                                            Surface(shape = RoundedCornerShape(12.dp), color = Teal.copy(alpha = 0.13f)) {
                                                Text("♫", color = Teal, fontSize = 20.sp, modifier = Modifier.padding(12.dp))
                                            }
                                            Spacer(Modifier.width(11.dp))
                                            Column(Modifier.weight(1f)) {
                                                Text(recording.name.removeSuffix(".m4a"), color = SoftWhite, fontSize = 13.sp, fontWeight = FontWeight.SemiBold, maxLines = 1, overflow = TextOverflow.Ellipsis)
                                                Text("MPEG-4 audio", color = Muted, fontSize = 10.sp)
                                            }
                                            TextButton(onClick = {
                                                if (playingUri == recording.uri) stopPlayback() else playRecording(recording.uri)
                                            }) {
                                                Text(if (playingUri == recording.uri) "STOP" else "PLAY", color = Teal, fontWeight = FontWeight.Bold, fontSize = 11.sp)
                                            }
                                            TextButton(onClick = {
                                                if (playingUri == recording.uri) stopPlayback()
                                                contentResolver.delete(recording.uri, null, null)
                                                refresh()
                                            }) { Text("✕", color = Color(0xFFFF9A9A), fontSize = 17.sp) }
                                        }
                                    }
                                }
                            }
                        }
                        Text("Saved in ${recordingsFolder()}", color = Muted.copy(alpha = 0.75f), fontSize = 10.sp)
                        if (message.isNotBlank()) Text(message, color = Teal, fontSize = 11.sp)
                    }
                }
            }
        }
    }

    @Composable
    private fun StatusPill(label: String, active: Boolean) {
        Surface(shape = RoundedCornerShape(50), color = if (active) Teal.copy(alpha = 0.12f) else Color.White.copy(alpha = 0.08f)) {
            Text(label, modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp), color = if (active) Teal else Muted, fontSize = 9.sp, fontWeight = FontWeight.Bold, letterSpacing = 0.7.sp)
        }
    }

    private fun recordingsFolder() =
        if (Build.VERSION.SDK_INT >= 31) "Recordings/CallRecordings" else "Music/CallRecordings"

    private fun loadRecordings(): List<CallRecording> {
        val folder = if (Build.VERSION.SDK_INT >= 31)
            "${Environment.DIRECTORY_RECORDINGS}/CallRecordings/"
        else "${Environment.DIRECTORY_MUSIC}/CallRecordings/"
        val result = mutableListOf<CallRecording>()
        val projection = arrayOf(MediaStore.Audio.Media._ID, MediaStore.Audio.Media.DISPLAY_NAME)
        val selection = "${MediaStore.Audio.Media.RELATIVE_PATH} = ? AND ${MediaStore.Audio.Media.IS_PENDING} = 0"
        contentResolver.query(
            MediaStore.Audio.Media.EXTERNAL_CONTENT_URI, projection, selection, arrayOf(folder),
            "${MediaStore.Audio.Media.DATE_ADDED} DESC"
        )?.use { cursor ->
            val idCol = cursor.getColumnIndexOrThrow(MediaStore.Audio.Media._ID)
            val nameCol = cursor.getColumnIndexOrThrow(MediaStore.Audio.Media.DISPLAY_NAME)
            while (cursor.moveToNext()) {
                val id = cursor.getLong(idCol)
                result += CallRecording(
                    ContentUris.withAppendedId(MediaStore.Audio.Media.EXTERNAL_CONTENT_URI, id),
                    cursor.getString(nameCol)
                )
            }
        }
        return result
    }

    private fun playRecording(uri: Uri) {
        stopPlayback()
        try {
            player = MediaPlayer().apply {
                setDataSource(this@MainActivity, uri)
                setOnCompletionListener { stopPlayback() }
                setOnErrorListener { _, _, _ -> stopPlayback(); true }
                prepare()
                start()
            }
            playingUri = uri
        } catch (_: Exception) { stopPlayback() }
    }

    private fun stopPlayback() {
        val active = player
        player = null
        playingUri = null
        if (active != null) {
            runCatching { active.stop() }
            active.release()
        }
    }

    override fun onDestroy() {
        stopPlayback()
        super.onDestroy()
    }
}

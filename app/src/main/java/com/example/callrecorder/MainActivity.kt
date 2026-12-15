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
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import androidx.core.content.ContextCompat
import kotlinx.coroutines.delay

data class CallRecording(val uri: Uri, val name: String)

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
                    message = "Required permissions were not granted. Auto-record is off."
                }
            }

            LaunchedEffect(Unit) {
                while (true) { refresh(); delay(2_000) }
            }

            MaterialTheme {
                Surface(Modifier.fillMaxSize()) {
                    Column(
                        Modifier.fillMaxSize().padding(20.dp),
                        verticalArrangement = Arrangement.spacedBy(12.dp)
                    ) {
                        Text("Call Recorder", style = MaterialTheme.typography.headlineMedium)
                        Row(
                            Modifier.fillMaxWidth(),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.SpaceBetween
                        ) {
                            Column(Modifier.weight(1f)) {
                                Text("Auto-record", style = MaterialTheme.typography.titleMedium)
                                Text(if (autoRecord) "Monitoring phone call state" else "Off")
                            }
                            Switch(checked = autoRecord, onCheckedChange = { enabled ->
                                if (enabled) {
                                    val permissions = mutableListOf(Manifest.permission.RECORD_AUDIO, Manifest.permission.READ_PHONE_STATE)
                                    if (Build.VERSION.SDK_INT >= 33) permissions += Manifest.permission.POST_NOTIFICATIONS
                                    permissionLauncher.launch(permissions.toTypedArray())
                                } else {
                                    stopService(Intent(this@MainActivity, CallMonitorService::class.java))
                                    getPreferences(Context.MODE_PRIVATE).edit().putBoolean("auto_record", false).apply()
                                    autoRecord = false
                                    message = "Auto-record is off."
                                }
                            })
                        }
                        Text(
                            "Consent notice: Record calls only with the consent of everyone on the call. " +
                                "This app uses the microphone, not privileged call-audio access. " +
                                "On Android 10+, the other person is captured only on speakerphone.",
                            style = MaterialTheme.typography.bodyMedium
                        )
                        if (message.isNotBlank()) Text(message, style = MaterialTheme.typography.bodySmall)
                        Text("Saved recordings", style = MaterialTheme.typography.titleLarge)
                        if (recordings.isEmpty()) {
                            Text("No recordings found.")
                            Spacer(Modifier.weight(1f))
                        } else {
                            LazyColumn(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                                items(recordings, key = { it.uri.toString() }) { recording ->
                                    Column(Modifier.fillMaxWidth().padding(vertical = 4.dp)) {
                                        Text(recording.name)
                                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                            Button(onClick = {
                                                if (playingUri == recording.uri) stopPlayback() else playRecording(recording.uri)
                                            }) { Text(if (playingUri == recording.uri) "Stop" else "Play") }
                                            Button(onClick = {
                                                if (playingUri == recording.uri) stopPlayback()
                                                contentResolver.delete(recording.uri, null, null)
                                                refresh()
                                            }) { Text("Delete") }
                                        }
                                    }
                                }
                            }
                        }
                        Text("Folder: " + recordingsFolder(), style = MaterialTheme.typography.bodySmall)
                    }
                }
            }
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

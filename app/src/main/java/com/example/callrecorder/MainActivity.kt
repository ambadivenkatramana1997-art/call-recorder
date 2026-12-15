package com.example.callrecorder

import android.Manifest
import android.content.pm.PackageManager
import android.media.MediaRecorder
import android.os.Bundle
import android.os.Environment
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Button
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import androidx.core.content.ContextCompat
import java.io.File
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

class MainActivity : ComponentActivity() {
    private var recorder: MediaRecorder? = null
    private var currentFile: File? = null

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)

        setContent {
            var isRecording by remember { mutableStateOf(false) }
            var status by remember { mutableStateOf("Ready to record") }
            var savedPath by remember { mutableStateOf("") }

            val permissionLauncher = rememberLauncherForActivityResult(
                ActivityResultContracts.RequestPermission()
            ) { granted ->
                if (granted) {
                    startRecording(
                        onStarted = {
                            isRecording = true
                            status = "Recording microphone audio"
                        },
                        onError = { message -> status = message }
                    )
                } else {
                    status = "Microphone permission was denied."
                }
            }

            MaterialTheme {
                Surface(modifier = Modifier.fillMaxSize()) {
                    Column(
                        modifier = Modifier
                            .fillMaxSize()
                            .padding(24.dp),
                        verticalArrangement = Arrangement.Center
                    ) {
                        Text("Voice Recorder", style = MaterialTheme.typography.headlineMedium)
                        Spacer(Modifier.height(12.dp))
                        Text("Records audio from this phone's microphone only.")
                        Spacer(Modifier.height(8.dp))
                        Text(
                            "This app does not capture cellular or WhatsApp call audio, " +
                                "and it does not hide recording activity."
                        )
                        Spacer(Modifier.height(24.dp))
                        Text(status, style = MaterialTheme.typography.bodyLarge)
                        Spacer(Modifier.height(16.dp))

                        Button(
                            modifier = Modifier.fillMaxWidth(),
                            enabled = !isRecording,
                            onClick = {
                                val granted = ContextCompat.checkSelfPermission(
                                    this@MainActivity,
                                    Manifest.permission.RECORD_AUDIO
                                ) == PackageManager.PERMISSION_GRANTED

                                if (granted) {
                                    startRecording(
                                        onStarted = {
                                            isRecording = true
                                            status = "Recording microphone audio"
                                        },
                                        onError = { message -> status = message }
                                    )
                                } else {
                                    permissionLauncher.launch(Manifest.permission.RECORD_AUDIO)
                                }
                            }
                        ) {
                            Text("Start recording")
                        }

                        Spacer(Modifier.height(8.dp))
                        Button(
                            modifier = Modifier.fillMaxWidth(),
                            enabled = isRecording,
                            onClick = {
                                val file = stopRecording()
                                isRecording = false
                                if (file != null) {
                                    savedPath = file.absolutePath
                                    status = "Recording saved."
                                } else {
                                    status = "Could not save recording."
                                }
                            }
                        ) {
                            Text("Stop and save")
                        }

                        if (savedPath.isNotBlank()) {
                            Spacer(Modifier.height(16.dp))
                            Text("Saved file:")
                            Text(savedPath, style = MaterialTheme.typography.bodySmall)
                        }
                    }
                }
            }
        }
    }

    private fun startRecording(onStarted: () -> Unit, onError: (String) -> Unit) {
        try {
            val folder = getExternalFilesDir(Environment.DIRECTORY_MUSIC)
                ?: filesDir
            if (!folder.exists()) folder.mkdirs()

            val timestamp = SimpleDateFormat("yyyyMMdd_HHmmss", Locale.US).format(Date())
            val output = File(folder, "Recording_$timestamp.m4a")

            val newRecorder = if (android.os.Build.VERSION.SDK_INT >= 31) {
                MediaRecorder(this)
            } else {
                @Suppress("DEPRECATION")
                MediaRecorder()
            }

            newRecorder.setAudioSource(MediaRecorder.AudioSource.MIC)
            newRecorder.setOutputFormat(MediaRecorder.OutputFormat.MPEG_4)
            newRecorder.setAudioEncoder(MediaRecorder.AudioEncoder.AAC)
            newRecorder.setOutputFile(output.absolutePath)
            newRecorder.prepare()
            newRecorder.start()

            recorder = newRecorder
            currentFile = output
            onStarted()
        } catch (error: Exception) {
            recorder?.release()
            recorder = null
            currentFile?.delete()
            currentFile = null
            onError("Could not start recording: ${error.localizedMessage ?: "unknown error"}")
        }
    }

    private fun stopRecording(): File? {
        val activeRecorder = recorder ?: return null
        return try {
            activeRecorder.stop()
            currentFile
        } catch (_: RuntimeException) {
            currentFile?.delete()
            null
        } finally {
            activeRecorder.release()
            recorder = null
            currentFile = null
        }
    }

    override fun onDestroy() {
        recorder?.run {
            try { stop() } catch (_: RuntimeException) { }
            release()
        }
        recorder = null
        super.onDestroy()
    }
}

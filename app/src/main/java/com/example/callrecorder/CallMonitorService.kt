package com.example.callrecorder

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.ContentValues
import android.content.Intent
import android.content.pm.ServiceInfo
import android.media.MediaRecorder
import android.net.Uri
import android.os.Build
import android.os.Environment
import android.os.IBinder
import android.provider.MediaStore
import android.telephony.PhoneStateListener
import android.telephony.TelephonyCallback
import android.telephony.TelephonyManager
import androidx.core.app.NotificationCompat
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

class CallMonitorService : Service() {
    companion object {
        const val RECORD_OUTGOING = false
        private const val CHANNEL_ID = "call_recording_monitor"
        private const val NOTIFICATION_ID = 4107
    }

    private lateinit var telephonyManager: TelephonyManager
    private var callback: TelephonyCallback? = null
    private var legacyListener: PhoneStateListener? = null
    private var incomingRinging = false
    private var recorder: MediaRecorder? = null
    private var recordingUri: Uri? = null
    private var descriptor: android.os.ParcelFileDescriptor? = null

    override fun onCreate() {
        super.onCreate()
        createNotificationChannel()
        telephonyManager = getSystemService(TELEPHONY_SERVICE) as TelephonyManager
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        startAsForeground()
        try {
            registerCallStateListener()
        } catch (_: SecurityException) {
            updateNotification("Phone permission is required")
            stopSelf()
        }
        return START_NOT_STICKY
    }

    private fun registerCallStateListener() {
        if (Build.VERSION.SDK_INT >= 31) {
            val listener = object : TelephonyCallback(), TelephonyCallback.CallStateListener {
                override fun onCallStateChanged(state: Int) = handleCallState(state)
            }
            callback = listener
            telephonyManager.registerTelephonyCallback(mainExecutor, listener)
        } else {
            val listener = object : PhoneStateListener() {
                @Suppress("DEPRECATION")
                override fun onCallStateChanged(state: Int, phoneNumber: String?) = handleCallState(state)
            }
            legacyListener = listener
            @Suppress("DEPRECATION")
            telephonyManager.listen(listener, PhoneStateListener.LISTEN_CALL_STATE)
        }
    }

    private fun handleCallState(state: Int) {
        when (state) {
            TelephonyManager.CALL_STATE_RINGING -> incomingRinging = true
            TelephonyManager.CALL_STATE_OFFHOOK -> {
                if (incomingRinging || RECORD_OUTGOING) {
                    if (recorder == null) startCallRecording()
                }
            }
            TelephonyManager.CALL_STATE_IDLE -> {
                incomingRinging = false
                stopCallRecording()
            }
        }
    }

    private fun startCallRecording() {
        var newUri: Uri? = null
        var newDescriptor: android.os.ParcelFileDescriptor? = null
        var newRecorder: MediaRecorder? = null
        try {
            val relativePath = if (Build.VERSION.SDK_INT >= 31)
                "${Environment.DIRECTORY_RECORDINGS}/CallRecordings/"
            else "${Environment.DIRECTORY_MUSIC}/CallRecordings/"
            val timestamp = SimpleDateFormat("yyyy-MM-dd_HH-mm-ss", Locale.US).format(Date())
            val values = ContentValues().apply {
                put(MediaStore.Audio.Media.DISPLAY_NAME, "call_$timestamp.m4a")
                put(MediaStore.Audio.Media.MIME_TYPE, "audio/mp4")
                put(MediaStore.Audio.Media.RELATIVE_PATH, relativePath)
                put(MediaStore.Audio.Media.IS_PENDING, 1)
            }
            val inserted = contentResolver.insert(MediaStore.Audio.Media.EXTERNAL_CONTENT_URI, values)
                ?: error("MediaStore could not create the recording")
            newUri = inserted
            val fileDescriptor = contentResolver.openFileDescriptor(inserted, "w")
                ?: error("Could not open recording file")
            newDescriptor = fileDescriptor
            val mediaRecorder = if (Build.VERSION.SDK_INT >= 31) MediaRecorder(this) else {
                @Suppress("DEPRECATION")
                MediaRecorder()
            }
            newRecorder = mediaRecorder
            mediaRecorder.setAudioSource(MediaRecorder.AudioSource.MIC)
            mediaRecorder.setOutputFormat(MediaRecorder.OutputFormat.MPEG_4)
            mediaRecorder.setAudioEncoder(MediaRecorder.AudioEncoder.AAC)
            mediaRecorder.setAudioEncodingBitRate(96_000)
            mediaRecorder.setAudioSamplingRate(44_100)
            mediaRecorder.setOutputFile(fileDescriptor.fileDescriptor)
            mediaRecorder.prepare()
            mediaRecorder.start()

            recordingUri = inserted
            descriptor = fileDescriptor
            recorder = mediaRecorder
            updateNotification("Recording call microphone audio")
        } catch (error: Exception) {
            runCatching { newRecorder?.release() }
            runCatching { newDescriptor?.close() }
            newUri?.let { runCatching { contentResolver.delete(it, null, null) } }
            updateNotification("Recording unavailable: ${error.localizedMessage ?: "microphone busy"}")
        }
    }

    private fun stopCallRecording() {
        val active = recorder ?: return
        var stopped = false
        try {
            active.stop()
            stopped = true
        } catch (_: RuntimeException) {
            recordingUri?.let { runCatching { contentResolver.delete(it, null, null) } }
        } finally {
            active.release()
            recorder = null
            runCatching { descriptor?.close() }
            descriptor = null
            val uri = recordingUri
            recordingUri = null
            if (stopped && uri != null) {
                val values = ContentValues().apply { put(MediaStore.Audio.Media.IS_PENDING, 0) }
                contentResolver.update(uri, values, null, null)
                updateNotification("Call recording saved")
            } else {
                updateNotification("No call recording is active")
            }
        }
    }

    private fun startAsForeground() {
        val notification = buildNotification("Monitoring call state; waiting for incoming call")
        if (Build.VERSION.SDK_INT >= 29) {
            startForeground(NOTIFICATION_ID, notification, ServiceInfo.FOREGROUND_SERVICE_TYPE_MICROPHONE)
        } else startForeground(NOTIFICATION_ID, notification)
    }

    private fun createNotificationChannel() {
        if (Build.VERSION.SDK_INT >= 26) {
            val channel = NotificationChannel(CHANNEL_ID, "Call recording status", NotificationManager.IMPORTANCE_LOW)
            getSystemService(NotificationManager::class.java).createNotificationChannel(channel)
        }
    }

    private fun buildNotification(message: String): Notification {
        val pending = PendingIntent.getActivity(
            this, 0, Intent(this, MainActivity::class.java),
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )
        return NotificationCompat.Builder(this, CHANNEL_ID)
            .setSmallIcon(android.R.drawable.ic_btn_speak_now)
            .setContentTitle("Call Recorder")
            .setContentText(message)
            .setContentIntent(pending)
            .setOngoing(true)
            .setCategory(NotificationCompat.CATEGORY_SERVICE)
            .build()
    }

    private fun updateNotification(message: String) {
        getSystemService(NotificationManager::class.java).notify(NOTIFICATION_ID, buildNotification(message))
    }

    override fun onDestroy() {
        stopCallRecording()
        if (Build.VERSION.SDK_INT >= 31) {
            callback?.let { runCatching { telephonyManager.unregisterTelephonyCallback(it) } }
        } else {
            legacyListener?.let {
                @Suppress("DEPRECATION")
                telephonyManager.listen(it, PhoneStateListener.LISTEN_NONE)
            }
        }
        super.onDestroy()
    }

    override fun onBind(intent: Intent?): IBinder? = null
}

package com.example.sptimer

import android.R
import android.annotation.SuppressLint
import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.Context
import android.content.Intent
import android.os.Build
import android.os.IBinder
import android.os.PowerManager
import androidx.core.app.NotificationCompat
import androidx.core.app.ServiceCompat
import androidx.core.content.ContextCompat
import androidx.core.graphics.drawable.IconCompat
import io.flutter.FlutterInjector
import io.flutter.embedding.engine.FlutterEngine
import io.flutter.embedding.engine.dart.DartExecutor.DartEntrypoint
import io.flutter.embedding.engine.loader.FlutterLoader
import io.flutter.plugin.common.MethodCall
import io.flutter.plugin.common.MethodChannel
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import org.json.JSONObject

class MyForegroundService : Service(), MethodChannel.MethodCallHandler {

    companion object {
        const val ACTION_START = "com.example.sptimer.action.START"
        const val ACTION_STOP = "com.example.sptimer.action.STOP"
        const val ACTION_SEND = "com.example.sptimer.action.SEND"
        const val ACTION_UPDATE_NOTIFICATION = "com.example.sptimer.action.UPDATE_NOTIFICATION"

        const val EXTRA_MESSAGE = "extra_message"
        const val EXTRA_TITLE = "extra_title"
        const val EXTRA_DESC = "extra_desc"
        const val NOTIF_ACTION = "notif_action"

        fun start(context: Context, message: String) {
            val intent = Intent(context, MyForegroundService::class.java).apply {
                action = ACTION_START
                putExtra(EXTRA_MESSAGE, message)
            }
            ContextCompat.startForegroundService(context, intent)
        }

        fun stop(context: Context) {
            val intent = Intent(context, MyForegroundService::class.java).apply {
                action = ACTION_STOP
            }
            context.startService(intent)
        }

        fun send(context: Context, message: String) {
            val intent = Intent(context, MyForegroundService::class.java).apply {
                action = ACTION_SEND
                putExtra(EXTRA_MESSAGE, message)
            }
            context.startService(intent)
        }
    }

    private val serviceScope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)

    private var flutterLoader: FlutterLoader? = null
    private var flutterEngine: FlutterEngine? = null
    private var methodChannel: MethodChannel? = null
    private var wakeLock: PowerManager.WakeLock? = null

    private var running = false
    override fun onBind(intent: Intent?): IBinder? = null

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        when (intent?.action) {
            ACTION_START -> {
                val initialMessage = intent.getStringExtra(EXTRA_MESSAGE).orEmpty()
                ensureStarted(initialMessage)
            }

            ACTION_SEND -> {
                val message = intent.getStringExtra(EXTRA_MESSAGE).orEmpty()
                sendToDart(message)
            }

            ACTION_UPDATE_NOTIFICATION -> {
                val title = intent.getStringExtra(EXTRA_TITLE).orEmpty()
                val desc = intent.getStringExtra(EXTRA_DESC).orEmpty()
                updateNotification(title, desc,null)
            }

            ACTION_STOP -> {
                requestStop()
            }

            NOTIF_ACTION -> {
                val message=intent.getStringExtra("type")!!
                sendToDart(message)
            }


            else -> {
                // no-op
            }
        }
        return START_STICKY
    }

    @SuppressLint("WakelockTimeout")
    private fun ensureStarted(initialMessage: String) {
        if (running) {
            return
        }
        val json = JSONObject(initialMessage)
        val title = json.getString("title")
        val desc = json.getString("desc")
        val message = json.getString("message")

        createNotificationChannel()

        ServiceCompat.startForeground(
            this,
            Constants.NOTIFICATION_ID,
            buildNotification(title, desc, null),
            // manifest type
            -1
        )

        flutterEngine = FlutterEngine(this)
        methodChannel = MethodChannel(
            flutterEngine!!.dartExecutor.binaryMessenger,
            Constants.FG_METHOD_CHANNEL
        ).also {
            it.setMethodCallHandler(this)
        }

        flutterLoader = FlutterInjector.instance().flutterLoader()
        if (!flutterLoader!!.initialized()) {
            flutterLoader!!.startInitialization(applicationContext)
        }
        flutterLoader!!.ensureInitializationComplete(applicationContext, null)

        val entrypoint = DartEntrypoint(
            flutterLoader!!.findAppBundlePath(),
            "package:sptimer/data/services/android/android_foreground_service.dart",
            "foregroundService"
        )

        flutterEngine!!.dartExecutor.executeDartEntrypoint(
            entrypoint,
            listOf(message)
        )

        val powerManager = getSystemService(POWER_SERVICE) as PowerManager
        wakeLock =
            powerManager.newWakeLock(PowerManager.PARTIAL_WAKE_LOCK, "SPTimer:FGServiceWakeLockTag")
        wakeLock!!.acquire()

        running = true
        ForegroundBus.isServiceRunning = true
    }

    override fun onMethodCall(call: MethodCall, result: MethodChannel.Result) {
        when (call.method) {
            Constants.STOP_FOREGROUND_KEY -> {
                requestStop()
                result.success(true)
            }

            Constants.UPDATE_FG_NOTIFICATION -> {
                val title = call.argument<String>("title").orEmpty()
                val desc = call.argument<String>("desc").orEmpty()
                val actions = call.argument<List<String>>("actions").orEmpty()
                updateNotification(title, desc,actions)
                result.success(true)
            }

            Constants.SEND_TO_FLUTTER_RECEIVER -> {
                val message = call.arguments<String>().orEmpty()
                ForegroundBus.emitEvent(FgEvent.Message(message))
                result.success(true)
            }


            else -> result.notImplemented()
        }
    }

    private fun sendToDart(message: String) {
        methodChannel?.invokeMethod(Constants.SEND_TO_DART_BACKGROUND_RECEIVER, message)
    }

    private fun requestStop() {
        running = false
        ForegroundBus.isServiceRunning = false

        methodChannel?.setMethodCallHandler(null)
        methodChannel = null

        flutterEngine?.destroy()
        flutterEngine = null
        flutterLoader = null

        if (wakeLock != null && wakeLock!!.isHeld) {
            wakeLock!!.release()
        }

        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.N) {
            stopForeground(STOP_FOREGROUND_REMOVE)
        }
        stopSelf()

        ForegroundBus.isServiceRunning = false
    }


    private fun createNotificationChannel() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            val channel = NotificationChannel(
                Constants.NOTIFICATION_CHANNEL_ID,
                "Foreground Service",
                NotificationManager.IMPORTANCE_LOW
            )
            getSystemService(NotificationManager::class.java)
                .createNotificationChannel(channel)
        }
    }

    private fun buildNotification(
        title: String,
        desc: String,
        actions: List<String>?
    ): Notification {

        val notif = NotificationCompat.Builder(this, Constants.NOTIFICATION_CHANNEL_ID)
            .setContentTitle(title)
            .setContentText(desc)
            .setSmallIcon(R.drawable.ic_media_play)
            .setOngoing(true)

            .setContentIntent(buildOpenAppIntent())

        val actionsList = getActionsList(actions)

        actionsList?.forEach { act -> notif.addAction(act) }

        return notif.build()
    }

    private fun getActionsList(actions: List<String>?) = actions?.mapIndexed {index, value ->
        val actionsJson=JSONObject(value)
        val label=actionsJson.getString("label")
        val key=actionsJson.getString("key")

        val intent = Intent(this, MyForegroundService::class.java)
        intent.setAction(NOTIF_ACTION)
        intent.putExtra("type",key)

        val pendingIntent = PendingIntent.getService(
            this,
            index+1,
            intent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )


        NotificationCompat.Action.Builder(
            IconCompat.createWithResource(this, R.drawable.sym_def_app_icon),
            label,
            pendingIntent
        ).build()

    }

    private fun buildOpenAppIntent(): PendingIntent? {
        val openAppIntent = Intent(this, MainActivity::class.java)
        return PendingIntent.getActivity(
            this,
            0,
            openAppIntent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )


    }

    private fun updateNotification(title: String, desc: String,actions:List<String>?) {
        getSystemService(NotificationManager::class.java)
            .notify(Constants.NOTIFICATION_ID, buildNotification(title, desc,actions))
    }

    override fun onDestroy() {
        serviceScope.cancel()
        super.onDestroy()
    }
}



package com.example.sptimer

import android.os.Bundle
import androidx.lifecycle.lifecycleScope
import io.flutter.embedding.android.FlutterActivity
import io.flutter.embedding.engine.FlutterEngine
import io.flutter.plugin.common.EventChannel
import io.flutter.plugin.common.MethodCall
import io.flutter.plugin.common.MethodChannel
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch
import org.json.JSONObject

class MainActivity : FlutterActivity(), MethodChannel.MethodCallHandler {

    private lateinit var methodChannel: MethodChannel
    private lateinit var eventChannel: EventChannel
    private var eventSink: EventChannel.EventSink? = null

    private var eventJob: Job? = null

    override fun configureFlutterEngine(flutterEngine: FlutterEngine) {
        super.configureFlutterEngine(flutterEngine)

        methodChannel = MethodChannel(
            flutterEngine.dartExecutor.binaryMessenger,
            Constants.METHOD_CHANNEL
        )
        methodChannel.setMethodCallHandler(this)

        eventChannel = EventChannel(
            flutterEngine.dartExecutor.binaryMessenger,
            Constants.FG_EVENT_CHANNEL
        )
        eventChannel.setStreamHandler(object : EventChannel.StreamHandler {
            override fun onListen(arguments: Any?, events: EventChannel.EventSink?) {
                eventSink = events
                startForwarding()
            }

            override fun onCancel(arguments: Any?) {
                stopForwarding()
                eventSink = null
            }
        })
    }

    override fun onMethodCall(call: MethodCall, result: MethodChannel.Result) {
        when (call.method) {
            Constants.START_FOREGROUND -> {
                val message = call.arguments<String>().orEmpty()
                MyForegroundService.start(this, message)
                result.success(true)
            }

            Constants.STOP_FOREGROUND_KEY -> {
                MyForegroundService.stop(this)
                result.success(true)
            }

            Constants.SEND_FOREGROUND_KEY -> {
                val message = call.arguments<String>().orEmpty()
                MyForegroundService.send(this, message)
                result.success(true)
            }

            Constants.IS_RUNNING_FOREGROUND_KEY -> {
                result.success(ForegroundBus.isServiceRunning)
            }

            else -> result.notImplemented()
        }
    }

    private fun startForwarding() {
        eventJob?.cancel()

        eventJob = lifecycleScope.launch {
            ForegroundBus.events.collect { event ->
                val payload = event.toJson()
                eventSink?.success(payload)
            }
        }
    }

    private fun stopForwarding() {
        eventJob?.cancel()
        eventJob = null
    }

    override fun onDestroy() {
        stopForwarding()
        eventSink = null
        super.onDestroy()
    }
}
package com.example.sptimer

import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.flow.asStateFlow
import org.json.JSONObject


sealed class FgEvent {
    data class Message(val value: String) : FgEvent()
    data class Error(val value: String) : FgEvent()

    fun toJson(): String {
        return when (this) {
            is Message -> JSONObject()
                .put("type", "message")
                .put("value", value)
                .toString()

            is Error -> JSONObject()
                .put("type", "error")
                .put("value", value)
                .toString()
        }
    }

}

object ForegroundBus {
    var isServiceRunning=false

    private val _events = MutableSharedFlow<FgEvent>(
        replay = 0,
        extraBufferCapacity = 64
    )
    val events = _events.asSharedFlow()

    fun emitEvent(event: FgEvent) {
        _events.tryEmit(event)
    }

}

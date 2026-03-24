package com.example.sptimer

object Constants {
    const val NOTIFICATION_CHANNEL_ID = "fg_service_channel"
    const val NOTIFICATION_ID = 1001
    const val METHOD_CHANNEL = "com.example.sptimer/main"
    const val FG_METHOD_CHANNEL = "com.example.sptimer/foreground_service"
    const val FG_EVENT_CHANNEL = "fg_event_channel"


    const val START_FOREGROUND = "start_foreground_service"
    const val STOP_FOREGROUND_KEY = "stop_foreground_service"
    const val SEND_FOREGROUND_KEY = "send_foreground_service"
    const val UPDATE_FG_NOTIFICATION = "update_fg_notification"
    const val IS_RUNNING_FOREGROUND_KEY = "is_running_foreground_service"


    const val SEND_TO_DART_BACKGROUND_RECEIVER = "send_to_dart_background_receiver"
    const val SEND_TO_FLUTTER_RECEIVER = "send_to_flutter_receiver"
}
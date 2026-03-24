// ignore_for_file: constant_identifier_names

import 'dart:async';
import 'dart:convert';

import 'package:flutter/material.dart';
import 'package:flutter/services.dart';
import 'package:sptimer/data/services/android/android_fg_event.dart';
import 'package:sptimer/data/services/android/notification_action.dart';
import 'package:sptimer/data/services/pomodoro_timer_service.dart';

class AndroidConstants {
  static const NOTIFICATION_CHANNEL_ID = "fg_service_channel";
  static const NOTIFICATION_ID = 1001;
  static const METHOD_CHANNEL = "com.example.sptimer/main";
  static const FG_METHOD_CHANNEL = "com.example.sptimer/foreground_service";
  static const START_FOREGROUND_KEY = "start_foreground_service";
  static const STOP_FOREGROUND_KEY = "stop_foreground_service";
  static const SEND_FOREGROUND_KEY = "send_foreground_service";
  static const UPDATE_FG_NOTIFICATION = "update_fg_notification";
  static const FG_EVENT_CHANNEL = "fg_event_channel";
  static const IS_RUNNING_FOREGROUND_KEY = "is_running_foreground_service";

  static const SEND_TO_DART_BACKGROUND_RECEIVER = "send_to_dart_background_receiver";
  static const SEND_TO_FLUTTER_RECEIVER = "send_to_flutter_receiver";
}

class AndroidForegroundService {
  final _mainChannel = MethodChannel(AndroidConstants.METHOD_CHANNEL);
  final eventChannel = EventChannel(AndroidConstants.FG_EVENT_CHANNEL);

  Stream<FgEvent> get events => eventChannel.receiveBroadcastStream().map(
    (json) => FgEvent.fromJson(json),
  );

  Future<void> start({
    String initMessage = "",
    String notifTitle = "Foreground Service",
    String notifDesc = "is running",
  }) async {
    final initData = {
      "title": notifTitle,
      "desc": notifDesc,
      "message": initMessage,
    };

    await _mainChannel.invokeMethod(
      AndroidConstants.START_FOREGROUND_KEY,
      jsonEncode(initData),
    );
  }

  Future<bool> isRunning() => _mainChannel
      .invokeMethod(AndroidConstants.IS_RUNNING_FOREGROUND_KEY)
      .then((value) => (value as bool?) ?? false);

  Future<void> send(String arg) async {
    await _mainChannel.invokeMethod(AndroidConstants.SEND_FOREGROUND_KEY, arg);
  }

  Future<void> forceStop() async {
    await _mainChannel.invokeMethod(AndroidConstants.STOP_FOREGROUND_KEY);
  }
}

class AndroidService {
  final fgServiceChannel = MethodChannel(AndroidConstants.FG_METHOD_CHANNEL);

  void setDartBackgroundReceiver(void Function(String?) receiver) {
    fgServiceChannel.setMethodCallHandler(
      (methodCall) async {
        switch (methodCall.method) {
          case AndroidConstants.SEND_TO_DART_BACKGROUND_RECEIVER:
            final message = methodCall.arguments as String;
            receiver(message);
            break;
          default:
            throw UnimplementedError(
              "Dart Background: No impl found for method call:${methodCall.method}",
            );
        }
      },
    );
  }

  Future<void> updateNotification({
    required String title,
    required String desc,
    List<NotificationAction>? actions,
  }) async {
    await fgServiceChannel.invokeMethod(AndroidConstants.UPDATE_FG_NOTIFICATION, {
      "title": title,
      "desc": desc,
      if (actions != null) "actions": actions.map((e)=>e.toJson()).toList(),
    });
  }

  Future<void> sendToFlutter(String message) async {
    await fgServiceChannel.invokeMethod(AndroidConstants.SEND_TO_FLUTTER_RECEIVER, message);
  }

  Future<void> stopService() async {
    await fgServiceChannel.invokeMethod(AndroidConstants.STOP_FOREGROUND_KEY);
  }
}

@pragma('vm:entry-point')
Future<void> foregroundService(List<String> args) async {
  WidgetsFlutterBinding.ensureInitialized();

  final service = AndroidService();
  await startPomodoroService(service, args.first);
}

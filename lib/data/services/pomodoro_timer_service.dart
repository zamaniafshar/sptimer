import 'dart:async';
import 'dart:convert';

import 'package:flutter/material.dart';
import 'package:hive_ce_flutter/hive_flutter.dart';
import 'package:sptimer/common/database/database.dart';
import 'package:sptimer/common/database/database_factory.dart';
import 'package:sptimer/common/error/errors.dart';
import 'package:sptimer/common/extensions/extensions.dart';
import 'package:sptimer/config/localization/app_localizations.dart';
import 'package:sptimer/config/localization/localization_cubit.dart';
import 'package:sptimer/data/enums/pomodoro_status.dart';
import 'package:sptimer/data/repositories/tasks_reportage_repository.dart';
import 'package:sptimer/data/models/task.dart';
import 'package:sptimer/data/models/pomodoro_timer_state.dart';
import 'package:sptimer/data/services/android/android_fg_event.dart';
import 'package:sptimer/data/services/android/android_foreground_service.dart';
import 'package:sptimer/data/services/android/notification_action.dart';
import 'package:sptimer/data/services/pomodoro_sound_player.dart';
import 'package:sptimer/data/services/pomodoro_timer.dart';
import 'package:sptimer/common/constants/constants.dart';

const _pausePause = 'pause';
const _resumeEvent = 'resume';
const _finishEvent = 'finish';
const _restartEvent = 'restart';
const _sendStateEvent = 'sendState';

const _notifActionRestart = '_notifActionRestart';
const _notifActionPauseStart = '_notifActionPauseStart';
const _notifActionFinish = '_notifActionFinish';

const _taskKey = "task";
const _localeJsonKey = "locale";

final class PomodoroTimerService {
  PomodoroTimerService({
    required this.fgService,
    required this.database,
  });

  final SimpleDatabase database;
  final AndroidForegroundService fgService;

  final _controller = StreamController<PomodoroTimerState>.broadcast();
  StreamSubscription? _sub;

  Future<void> init() async {
    _sub = fgService.events.listen((event) {
      try {
        if (event.type == FgEventType.error) {
          throw PomodoroTimerServiceError(event.value);
        }

        final data = jsonDecode(event.value);
        final state = PomodoroTimerState.fromJson(data);
        _controller.add(state);
      } catch (e) {
        _handleError(e);
      }
    });
  }

  Future<PomodoroTimerState?> get state async {
    try {
      if (!await fgService.isRunning()) return null;
      await fgService.send(_sendStateEvent);

      return _controller.stream.first.timeout(
        Duration(seconds: 2),
      );
    } catch (e) {
      _handleError(e);
      return null;
    }
  }

  void _handleError(Object e) {
    _controller.addError(PomodoroTimerServiceError.fromUnknown(e));
  }

  Stream<PomodoroTimerState> get stateStream {
    return _controller.stream;
  }

  Future<void> start(Task task) async {
    try {
      final locale = database.get(LocalizationCubit.localeKey) ?? "en";

      final data = {_taskKey: task.toJson(), _localeJsonKey: locale};
      final initData = jsonEncode(data);

      await fgService.start(
        initMessage: initData,
        notifTitle: "Sptimer",
        notifDesc: "Setting up ...",
      );
    } catch (e) {
      _handleError(e);
    }
  }

  Future<void> pause() async {
    try {
      await fgService.send(_pausePause);
    } catch (e) {
      _handleError(e);
    }
  }

  Future<void> resume() async {
    try {
      await fgService.send(_resumeEvent);
    } catch (e) {
      _handleError(e);
    }
  }

  Future<void> finish() async {
    try {
      await fgService.send(_finishEvent);
    } catch (e) {
      _handleError(e);
    }
  }

  Future<void> restart() async {
    try {
      await fgService.send(_restartEvent);
    } catch (e) {
      _handleError(e);
    }
  }

  void dispose() {
    _sub?.cancel();
  }
}

late PomodoroTimer _timer;
late AppLocalizations _localizations;
late AndroidService _service;

@pragma('vm:entry-point')
Future<void> startPomodoroService(AndroidService service, String initMessage) async {
  _service = service;

  await Hive.initFlutter();

  final initData = jsonDecode(initMessage);
  final task = Task.fromJson(initData[_taskKey]);
  final locale = Locale(initData[_localeJsonKey]);
  _localizations = lookupAppLocalizations(locale);

  _timer = PomodoroTimer(
    task: task,
    soundPlayer: PomodoroSoundPlayer(),
    tasksReportageDatabase: TasksReportageRepository(
      await DatabaseFactory.createAdvanced(Constants.taskReportageDB),
    ),
  );

  _timer.start();

  _timer.streamState.listen((state) async {
    if (!state.timerStatus.isFinished) {
      final remainingTime =
          '${_localizations.remainingDuration}: ${state.remainingDuration.formatRemainingTime}';

      _service.updateNotification(
        title: getNotificationTitle(),
        desc: remainingTime,
        actions: _buildNotifActions(),
      );
    }

    if (state.timerStatus.isFinished) {
      stopServiceWithDelay();
    }

    final json = jsonEncode(state.toJson());
    _service.sendToFlutter(json);
  });

  _service.setDartBackgroundReceiver((event) async {
    switch (event) {
      case _pausePause:
        _timer.pause();
      case _resumeEvent:
        _timer.resume();
      case _restartEvent:
        _timer.restart();
      case _sendStateEvent:
        final json = jsonEncode(_timer.state.toJson());
        _service.sendToFlutter(json);

      case _notifActionRestart:
        _timer.restart();

      case _notifActionPauseStart:
        if (_timer.state.timerStatus.isStarted) {
          _timer.pause();
        } else {
          _timer.resume();
        }

      case _notifActionFinish:
        await _finish();

      case _finishEvent:
        await _finish();

      default:
        throw UnimplementedError("Start Pomodoro Service: event $event does not expected");
    }
  });
}

Future<void> _finish() async {
  await _timer.finish();

  _timer.dispose();
  _service.stopService();
}

void stopServiceWithDelay() {
  _timer.dispose();

  /// this delay is for finalizing tasks such as saving state to database
  Future.delayed(Duration(seconds: 2), () {
    _service.stopService();
  });
}

List<NotificationAction>? _buildNotifActions() {
  return [
    NotificationAction(
      key: _notifActionRestart,
      label: _localizations.restart,
    ),
    NotificationAction(
      key: _notifActionPauseStart,
      label: _timer.state.timerStatus.isPaused ? _localizations.start : _localizations.pause,
    ),
    NotificationAction(
      key: _notifActionFinish,
      label: _localizations.finish,
    ),
  ];
}

String getNotificationTitle() {
  return switch (_timer.state.pomodoroStatus) {
    PomodoroStatus.work => _localizations.workNotificationTitle,
    PomodoroStatus.shortBreak => _localizations.shortBreakNotificationTitle,
    PomodoroStatus.longBreak => _localizations.longBreakNotificationTitle,
  };
}

base class PomodoroTimerServiceError extends AppError {
  PomodoroTimerServiceError(super.message);

  factory PomodoroTimerServiceError.fromUnknown(Object? e) {
    return e is PomodoroTimerServiceError ? e : PomodoroTimerServiceError(e.toString());
  }
}

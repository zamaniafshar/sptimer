import 'dart:convert';

final class NotificationAction {
  final String key;
  final String label;

  NotificationAction({required this.key, required this.label});

  String? toJson() => jsonEncode({"key": key, "label": label});
}

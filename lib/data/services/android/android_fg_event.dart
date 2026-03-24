import 'dart:convert';

class FgEvent {
  FgEvent({
    required this.type,
    required this.value,
  });

  factory FgEvent.fromJson(String json) {
    final map = jsonDecode(json);
    
    final type = switch (map['type']) {
      "message" => FgEventType.message,
      "error" => FgEventType.error,
      _ => throw UnimplementedError(),
    };

    return FgEvent(type: type, value: map["value"]);
  }

  final FgEventType type;
  final String value;
  

}

enum FgEventType { message, error }

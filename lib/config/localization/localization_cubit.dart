import 'dart:async';
import 'dart:ui';
import 'package:flutter_bloc/flutter_bloc.dart';
import 'package:sptimer/common/constants/constants.dart';
import 'package:sptimer/common/database/database.dart';

final class LocalizationCubit extends Cubit<Locale> {
  static LocalizationCubit create(SimpleDatabase localizationDatabase) {
    final savedLanguageCode = localizationDatabase.get(localeKey);

    final locale = switch (savedLanguageCode) {
      String() => Locale(savedLanguageCode),
      _ => _getLanguageBasedOnSystem(),
    };

    if (savedLanguageCode == null) {
      localizationDatabase.save(localeKey, locale.languageCode);
    }

    return LocalizationCubit._(locale, localizationDatabase);
  }

  LocalizationCubit._(
    super.initialState,
    this._localizationDatabase,
  );

  final SimpleDatabase _localizationDatabase;

  static const localeKey = 'locale';

  void toggle() {
    if (state.isEnglish) {
      _changeLocale(Constants.persianLocale);
    } else {
      _changeLocale(Constants.englishLocale);
    }
  }

  void _changeLocale(Locale locale) {
    emit(locale);
    _saveLocale();
  }

  Future<void> _saveLocale() async {
    await _localizationDatabase.save(localeKey, state.languageCode);
  }

  static Locale _getLanguageBasedOnSystem() {
    final systemLocale = PlatformDispatcher.instance.locales.first;
    if (systemLocale.languageCode == Constants.persianLocale.languageCode) {
      return Constants.persianLocale;
    }

    return Constants.englishLocale;
  }
}

extension LocaleX on Locale {
  bool get isEnglish => languageCode == Constants.englishLocale.languageCode;
}

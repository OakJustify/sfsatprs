import 'package:shared_preferences/shared_preferences.dart';

import 'core/models.dart';
import 'core/schedule_logic.dart';

class Prefs {
  final SharedPreferences _sp;

  Prefs._(this._sp);

  static Future<Prefs> load() async =>
      Prefs._(await SharedPreferences.getInstance());

  String _str(String key) => _sp.getString(key) ?? '';

  String get username => _str('username');
  String get token => _str('token');
  String get nim => _str('nim');
  String get nama => _str('nama');
  String get thnakademik => _str('thnakademik');
  String get fakultas => _str('fakultas');
  String get prodi => _str('prodi');
  String get foto => _str('foto');

  bool get autoEnabled => _sp.getBool('auto_enabled') ?? false;
  Future<void> setAutoEnabled(bool value) async {
    await _sp.setBool('auto_enabled', value);
  }

  Set<String> get submittedKeys =>
      (_sp.getStringList('submitted_keys') ?? const []).toSet();

  Set<String> get selectedClassIds =>
      (_sp.getStringList('selected_class_ids') ?? const []).toSet();

  Future<void> setSelectedClassIds(Set<String> value) async {
    await _sp.setStringList('selected_class_ids', value.toList());
  }

  Set<String> get selectedSessions =>
      (_sp.getStringList('selected_sessions') ?? const []).toSet();

  Future<void> setSelectedSessions(Set<String> value) async {
    await _sp.setStringList('selected_sessions', value.toList());
  }

  bool get hasAutoSelection =>
      selectedClassIds.isNotEmpty || selectedSessions.isNotEmpty;

  bool isSelectedForAuto(String date, ScheduleItem item) =>
      ScheduleLogic.isSelectedForAuto(
        date,
        item,
        selectedClassIds,
        selectedSessions,
      );

  Future<void> markSubmitted(String key) async {
    final today = DateTime.now().toUtc().add(const Duration(hours: 7));
    final todayStr =
        '${today.year.toString().padLeft(4, '0')}-${today.month.toString().padLeft(2, '0')}-${today.day.toString().padLeft(2, '0')}';
    final next = {
      ...submittedKeys,
      key,
    }.where((item) => item.split('|').first.compareTo(todayStr) >= 0).toList();
    await _sp.setStringList('submitted_keys', next);
  }

  Future<void> saveSession(LoginSession session, String username) async {
    await _sp.setString('token', session.token);
    await _sp.setString('nim', session.nim);
    await _sp.setString('nama', session.nama);
    await _sp.setString('thnakademik', session.thnakademik);
    await _sp.setString('fakultas', session.fakultas);
    await _sp.setString('prodi', session.prodi);
    await _sp.setString('foto', session.foto);
    await _sp.setString('username', username);
  }

  Future<void> log(String message) async {
    final now = DateTime.now().toUtc().add(const Duration(hours: 7));
    final stamp =
        '${now.day.toString().padLeft(2, '0')}-${now.month.toString().padLeft(2, '0')} '
        '${now.hour.toString().padLeft(2, '0')}:${now.minute.toString().padLeft(2, '0')}:${now.second.toString().padLeft(2, '0')}';
    final lines = <String>[
      '$stamp  $message',
      ...(_sp.getStringList('logs') ?? const <String>[]),
    ].where((line) => line.trim().isNotEmpty).take(120).toList();
    await _sp.setStringList('logs', lines);
  }

  List<String> get logs => _sp.getStringList('logs') ?? const [];

  Future<void> clearSession() async {
    for (final key in [
      'token',
      'nim',
      'nama',
      'username',
      'thnakademik',
      'fakultas',
      'prodi',
      'foto',
      'last_schedule_json',
      'last_schedule_date',
      'submitted_keys',
      'selected_class_ids',
      'selected_sessions',
      'logs',
    ]) {
      await _sp.remove(key);
    }
  }
}

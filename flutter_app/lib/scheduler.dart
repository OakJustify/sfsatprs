import 'dart:async';

import 'core/api_client.dart';
import 'core/schedule_logic.dart';
import 'core/models.dart';
import 'prefs.dart';

class Scheduler {
  final Prefs prefs;
  final ApiClient api;
  Timer? _timer;
  final List<DateTime> _due = [];
  List<ScheduleItem> lastItems = const [];

  Scheduler(this.prefs, this.api);

  Future<String> syncSchedule() async {
    if (prefs.token.isEmpty) return 'Belum login';
    if (prefs.thnakademik.isEmpty) return 'Tahun akademik kosong';
    final date = ScheduleLogic.today();
    try {
      final items = await api.fetchSchedule(
        token: prefs.token,
        thnakademik: prefs.thnakademik,
        date: date,
      );
      lastItems = items;
      await _scheduleToday(date, items);
      await prefs.log('Sinkron jadwal $date: ${items.length} kelas');
      return 'Sinkron berhasil: ${items.length} kelas pada $date';
    } catch (e) {
      if (e is ApiException && e.isAuthError) {
        await prefs.setAutoEnabled(false);
        await prefs.clearSession();
        await prefs.log('Sesi login berakhir, silakan login ulang');
        return 'Sesi login berakhir, silakan login ulang';
      }
      final message = 'Sinkron gagal: $e';
      await prefs.log(message);
      return message;
    }
  }

  Future<void> _scheduleToday(String date, List<ScheduleItem> items) async {
    _due.clear();
    _timer?.cancel();
    if (!prefs.autoEnabled) return;
    if (!prefs.hasAutoSelection) return;
    for (final item in ScheduleLogic.sortedByStartTime(items)) {
      final key = ScheduleLogic.classKey(date, item);
      if (item.attended || prefs.submittedKeys.contains(key)) continue;
      if (!prefs.isSelectedForAuto(date, item)) continue;
      final millis = ScheduleLogic.triggerAtMillis(date, item);
      if (millis == null || millis <= DateTime.now().millisecondsSinceEpoch) {
        continue;
      }
      _due.add(DateTime.fromMillisecondsSinceEpoch(millis));
    }
    _timer = Timer.periodic(const Duration(seconds: 20), (_) => _tick(date));
  }

  Future<void> _tick(String date) async {
    if (_due.isEmpty || !prefs.autoEnabled) return;
    final now = DateTime.now().millisecondsSinceEpoch;
    if (_due.first.millisecondsSinceEpoch > now) return;
    _due.removeAt(0);
    await submitForToday(date);
  }

  Future<void> submitForToday(String date) async {
    if (prefs.token.isEmpty) return;
    try {
      final items = await api.fetchSchedule(
        token: prefs.token,
        thnakademik: prefs.thnakademik,
        date: date,
      );
      final now = DateTime.now().millisecondsSinceEpoch;
      final eligible = items
          .where((item) => prefs.isSelectedForAuto(date, item))
          .toList();
      final target = ScheduleLogic.firstPendingClass(
        eligible,
        date,
        prefs.submittedKeys,
        now - const Duration(hours: 1).inMilliseconds,
      );
      if (target == null) return;
      final message = await api.submitAttendance(
        token: prefs.token,
        idruang: target.attendanceRoomId,
      );
      await prefs.markSubmitted(ScheduleLogic.classKey(date, target));
      await prefs.log('Presensi ${target.namamatakuliah}: $message');
    } catch (e) {
      if (e is ApiException && e.isAuthError) {
        await prefs.setAutoEnabled(false);
        await prefs.clearSession();
        await prefs.log('Sesi login berakhir, silakan login ulang');
        return;
      }
      await prefs.log('Presensi gagal: $e');
    }
  }

  void dispose() {
    _timer?.cancel();
  }
}

import 'dart:convert';

import 'models.dart';

/// Schedule helpers. All class times are interpreted in Asia/Jakarta (UTC+7).
class ScheduleLogic {
  static const Duration jakartaOffset = Duration(hours: 7);
  static final RegExp _startTimePattern = RegExp(r'(\d{1,2})[:.](\d{2})');

  static String today() {
    final jakartaNow = DateTime.now().toUtc().add(jakartaOffset);
    return _formatDate(jakartaNow);
  }

  static String formatDate(DateTime date) => _formatDate(date);

  static String _formatDate(DateTime date) {
    final y = date.year.toString().padLeft(4, '0');
    final m = date.month.toString().padLeft(2, '0');
    final d = date.day.toString().padLeft(2, '0');
    return '$y-$m-$d';
  }

  static ({int hour, int minute})? _parseTimePart(String part) {
    final match = _startTimePattern.firstMatch(part);
    if (match == null) return null;
    final hour = int.tryParse(match.group(1)!);
    final minute = int.tryParse(match.group(2)!);
    if (hour == null || minute == null) return null;
    if (hour < 0 || hour > 23 || minute < 0 || minute > 59) return null;
    return (hour: hour, minute: minute);
  }

  static ({int hour, int minute})? parseStartTime(String jamperkuliahan) {
    final cleaned = jamperkuliahan
        .replaceAll(RegExp('WIB', caseSensitive: false), '')
        .trim();
    final startPart = cleaned.split('-').first.trim();
    return _parseTimePart(startPart);
  }

  static ({({int hour, int minute}) start, ({int hour, int minute}) end})?
  parseTimeRange(String jamperkuliahan) {
    final cleaned = jamperkuliahan
        .replaceAll(RegExp('WIB', caseSensitive: false), '')
        .trim();
    final parts = cleaned.split('-');
    if (parts.length < 2) return null;
    final start = _parseTimePart(parts[0].trim());
    final end = _parseTimePart(parts[1].trim());
    if (start == null || end == null) return null;
    return (start: start, end: end);
  }

  static String formatStartTime(String jamperkuliahan) {
    final start = parseStartTime(jamperkuliahan);
    if (start == null) return jamperkuliahan;
    return '${start.hour.toString().padLeft(2, '0')}:${start.minute.toString().padLeft(2, '0')}';
  }

  static String formatEndTime(String jamperkuliahan) {
    final range = parseTimeRange(jamperkuliahan);
    if (range == null) return '-';
    return '${range.end.hour.toString().padLeft(2, '0')}:${range.end.minute.toString().padLeft(2, '0')}';
  }

  static String? timeRangeKey(String jamperkuliahan) {
    final range = parseTimeRange(jamperkuliahan);
    if (range == null) return null;
    final start =
        '${range.start.hour.toString().padLeft(2, '0')}:${range.start.minute.toString().padLeft(2, '0')}';
    final end =
        '${range.end.hour.toString().padLeft(2, '0')}:${range.end.minute.toString().padLeft(2, '0')}';
    return '$start-$end';
  }

  static int? weekdayOfDate(String date) {
    final parts = date.split('-');
    if (parts.length != 3) return null;
    final year = int.tryParse(parts[0]);
    final month = int.tryParse(parts[1]);
    final day = int.tryParse(parts[2]);
    if (year == null || month == null || day == null) return null;
    final parsed = DateTime.utc(year, month, day);
    if (parsed.year != year || parsed.month != month || parsed.day != day) {
      return null;
    }
    return parsed.weekday;
  }

  static String weekdayLabel(int weekday) {
    const names = {
      DateTime.monday: 'Sen',
      DateTime.tuesday: 'Sel',
      DateTime.wednesday: 'Rab',
      DateTime.thursday: 'Kam',
      DateTime.friday: 'Jum',
      DateTime.saturday: 'Sab',
      DateTime.sunday: 'Min',
    };
    return names[weekday] ?? '-';
  }

  static String? sessionKey(String date, ScheduleItem item) {
    final weekday = weekdayOfDate(date);
    if (weekday == null) return null;
    final range = timeRangeKey(item.jamperkuliahan);
    if (range == null) return null;
    return '$weekday|$range';
  }

  static bool isSelectedForAuto(
    String date,
    ScheduleItem item,
    Set<String> selectedClassIds,
    Set<String> selectedSessions,
  ) {
    if (item.idkelas.isNotEmpty && selectedClassIds.contains(item.idkelas)) {
      return true;
    }
    final session = sessionKey(date, item);
    if (session == null) return false;
    return selectedSessions.contains(session);
  }

  static String classKey(String date, ScheduleItem item) {
    final classId = item.idkelas.isNotEmpty ? item.idkelas : item.ridkelas;
    final start = parseStartTime(item.jamperkuliahan);
    final time = start == null
        ? item.jamperkuliahan.trim()
        : '${start.hour.toString().padLeft(2, '0')}:${start.minute.toString().padLeft(2, '0')}';
    return '$date|$classId|${item.attendanceRoomId}|$time';
  }

  static int? triggerAtMillis(String date, ScheduleItem item) {
    final start = parseStartTime(item.jamperkuliahan);
    if (start == null) return null;
    final parts = date.split('-');
    if (parts.length != 3) return null;
    final year = int.tryParse(parts[0]);
    final month = int.tryParse(parts[1]);
    final day = int.tryParse(parts[2]);
    if (year == null || month == null || day == null) return null;
    final localAsUtc = DateTime.utc(year, month, day, start.hour, start.minute);
    if (localAsUtc.year != year ||
        localAsUtc.month != month ||
        localAsUtc.day != day) {
      return null;
    }
    return localAsUtc.subtract(jakartaOffset).millisecondsSinceEpoch;
  }

  static List<ScheduleItem> sortedByStartTime(List<ScheduleItem> items) {
    final sorted = [...items];
    sorted.sort((a, b) {
      final aTime = parseStartTime(a.jamperkuliahan);
      final bTime = parseStartTime(b.jamperkuliahan);
      final aMinutes = aTime == null ? 24 * 60 : aTime.hour * 60 + aTime.minute;
      final bMinutes = bTime == null ? 24 * 60 : bTime.hour * 60 + bTime.minute;
      return aMinutes.compareTo(bMinutes);
    });
    return sorted;
  }

  static String shortDayName(int weekday) {
    const names = {
      DateTime.monday: 'Sen',
      DateTime.tuesday: 'Sel',
      DateTime.wednesday: 'Rab',
      DateTime.thursday: 'Kam',
      DateTime.friday: 'Jum',
      DateTime.saturday: 'Sab',
      DateTime.sunday: 'Min',
    };
    return names[weekday] ?? '';
  }

  static bool isPending(
    String date,
    ScheduleItem item,
    Set<String> submittedKeys,
  ) {
    return !item.attended && !submittedKeys.contains(classKey(date, item));
  }

  static ScheduleItem? findMatchingClass(
    List<ScheduleItem> items,
    String date,
    String key,
    String idkelas,
    String room,
  ) {
    for (final item in items) {
      if (classKey(date, item) == key) return item;
    }
    if (idkelas.isEmpty || room.isEmpty) return null;
    final sameClassAndRoom = items.where((item) {
      final sameClass = item.idkelas == idkelas || item.ridkelas == idkelas;
      return sameClass && item.attendanceRoomId == room;
    }).toList();
    return sameClassAndRoom.length == 1 ? sameClassAndRoom.first : null;
  }

  static ScheduleItem? firstPendingClass(
    List<ScheduleItem> items,
    String date,
    Set<String> submittedKeys,
    int notBeforeMillis,
  ) {
    for (final item in sortedByStartTime(items)) {
      if (item.attended || submittedKeys.contains(classKey(date, item))) {
        continue;
      }
      final startAt = triggerAtMillis(date, item);
      if (startAt == null) continue;
      if (startAt >= notBeforeMillis) return item;
    }
    return null;
  }

  static String toJson(List<ScheduleItem> items) =>
      jsonEncode(items.map((item) => item.toMap()).toList());

  static List<ScheduleItem> fromJson(String json) {
    if (json.trim().isEmpty) return const [];
    try {
      final list = jsonDecode(json) as List<dynamic>;
      return list
          .whereType<Map<String, dynamic>>()
          .map(ScheduleItem.fromMap)
          .toList();
    } catch (_) {
      return const [];
    }
  }
}

import 'package:material_ui/material_ui.dart';

import 'core/api_client.dart';
import 'core/models.dart';
import 'core/schedule_logic.dart';
import 'prefs.dart';

class AutoSelectionScreen extends StatefulWidget {
  final Prefs prefs;
  const AutoSelectionScreen({super.key, required this.prefs});

  @override
  State<AutoSelectionScreen> createState() => _AutoSelectionScreenState();
}

class _AutoSelectionScreenState extends State<AutoSelectionScreen> {
  final ApiClient _api = ApiClient();
  final TextEditingController _idController = TextEditingController();

  int _selectedWeekday = 1;
  String _selectedDate = ScheduleLogic.today();
  List<ScheduleItem> _items = const [];
  bool _loading = false;
  String _status = '';

  @override
  void initState() {
    super.initState();
    _selectedWeekday = ScheduleLogic.weekdayOfDate(ScheduleLogic.today()) ?? 1;
    _selectedDate = _dateForWeekday(_selectedWeekday);
    _load();
  }

  @override
  void dispose() {
    _idController.dispose();
    super.dispose();
  }

  String _dateForWeekday(int weekday) {
    final now = DateTime.now().toUtc().add(ScheduleLogic.jakartaOffset);
    final today = DateTime.utc(now.year, now.month, now.day);
    final delta = (weekday - today.weekday + 7) % 7;
    return ScheduleLogic.formatDate(today.add(Duration(days: delta)));
  }

  Future<void> _load() async {
    if (widget.prefs.token.isEmpty) return;
    setState(() {
      _loading = true;
      _status = 'Memuat jadwal...';
    });
    try {
      final items = await _api.fetchSchedule(
        token: widget.prefs.token,
        thnakademik: widget.prefs.thnakademik,
        date: _selectedDate,
      );
      if (!mounted) return;
      setState(() {
        _loading = false;
        _items = ScheduleLogic.sortedByStartTime(items);
        _status = _items.isEmpty
            ? 'Tidak ada jadwal pada ${ScheduleLogic.weekdayLabel(_selectedWeekday)}'
            : '';
      });
    } catch (e) {
      if (!mounted) return;
      setState(() {
        _loading = false;
        _items = const [];
        _status = 'Gagal memuat jadwal: $e';
      });
    }
  }

  void _selectWeekday(int weekday) {
    setState(() {
      _selectedWeekday = weekday;
      _selectedDate = _dateForWeekday(weekday);
    });
    _load();
  }

  Future<void> _addClassId() async {
    final value = _idController.text.trim();
    if (value.isEmpty) return;
    await widget.prefs.setSelectedClassIds({
      ...widget.prefs.selectedClassIds,
      value,
    });
    _idController.clear();
    if (mounted) setState(() {});
  }

  Future<void> _removeClassId(String id) async {
    await widget.prefs.setSelectedClassIds(
      {...widget.prefs.selectedClassIds}..remove(id),
    );
    if (mounted) setState(() {});
  }

  Future<void> _toggleSession(ScheduleItem item) async {
    final key = ScheduleLogic.sessionKey(_selectedDate, item);
    if (key == null) return;
    final sessions = {...widget.prefs.selectedSessions};
    if (sessions.contains(key)) {
      sessions.remove(key);
    } else {
      sessions.add(key);
    }
    await widget.prefs.setSelectedSessions(sessions);
    if (mounted) setState(() {});
  }

  Future<void> _removeSession(String key) async {
    await widget.prefs.setSelectedSessions(
      {...widget.prefs.selectedSessions}..remove(key),
    );
    if (mounted) setState(() {});
  }

  Future<void> _selectAllForDay() async {
    await widget.prefs.setSelectedClassIds({
      ...widget.prefs.selectedClassIds,
      ..._items.map((item) => item.idkelas).where((id) => id.isNotEmpty),
    });
    await widget.prefs.setSelectedSessions({
      ...widget.prefs.selectedSessions,
      ..._items
          .map((item) => ScheduleLogic.sessionKey(_selectedDate, item))
          .whereType<String>(),
    });
    if (mounted) setState(() {});
  }

  Future<void> _clearAll() async {
    await widget.prefs.setSelectedClassIds({});
    await widget.prefs.setSelectedSessions({});
    await widget.prefs.setAutoEnabled(false);
    if (mounted) setState(() {});
  }

  String _sessionLabel(String key) {
    final weekday = int.tryParse(key.split('|').first) ?? 0;
    final range = key.contains('|') ? key.split('|').last : key;
    return '${ScheduleLogic.weekdayLabel(weekday)} $range';
  }

  @override
  Widget build(BuildContext context) {
    final selectedIds = widget.prefs.selectedClassIds.toList()..sort();
    final selectedSessions = widget.prefs.selectedSessions.toList()..sort();

    return Scaffold(
      appBar: AppBar(
        title: const Text('Pilih Kelas Auto Presensi'),
        backgroundColor: const Color(0xFF0087FF),
        foregroundColor: Colors.white,
      ),
      body: ListView(
        padding: const EdgeInsets.all(16),
        children: [
          Card(
            child: Padding(
              padding: const EdgeInsets.all(12),
              child: Column(
                crossAxisAlignment: CrossAxisAlignment.start,
                children: [
                  Text(
                    'ID kelas terpilih: ${selectedIds.length}  •  Sesi hari/jam terpilih: ${selectedSessions.length}',
                    style: const TextStyle(fontWeight: FontWeight.bold),
                  ),
                  const SizedBox(height: 4),
                  const Text(
                    'Metode 1 mencocokkan idkelas dan berlaku untuk semua sesi kelas itu. '
                    'Metode 2 mencocokkan hari + jam mulai-selesai, jadi hanya sesi jam tersebut yang dipilih.',
                    style: TextStyle(fontSize: 12, color: Colors.black54),
                  ),
                ],
              ),
            ),
          ),
          const SizedBox(height: 8),
          const Text(
            'Metode 1 — Berdasarkan ID Kelas',
            style: TextStyle(fontSize: 16, fontWeight: FontWeight.bold),
          ),
          const SizedBox(height: 4),
          Row(
            children: [
              Expanded(
                child: TextField(
                  controller: _idController,
                  decoration: const InputDecoration(
                    hintText: 'Tambah ID kelas manual',
                    border: OutlineInputBorder(),
                    isDense: true,
                  ),
                ),
              ),
              const SizedBox(width: 8),
              ElevatedButton(
                onPressed: _addClassId,
                child: const Text('Tambah'),
              ),
            ],
          ),
          const SizedBox(height: 8),
          if (selectedIds.isEmpty)
            const Text(
              'Belum ada ID kelas dipilih',
              style: TextStyle(fontSize: 12, color: Colors.black54),
            )
          else
            Wrap(
              spacing: 6,
              runSpacing: 4,
              children: selectedIds
                  .map(
                    (id) => InputChip(
                      label: Text(id),
                      onDeleted: () => _removeClassId(id),
                    ),
                  )
                  .toList(),
            ),
          const SizedBox(height: 16),
          const Text(
            'Metode 2 — Berdasarkan hari & sesi jam',
            style: TextStyle(fontSize: 16, fontWeight: FontWeight.bold),
          ),
          const SizedBox(height: 4),
          SingleChildScrollView(
            scrollDirection: Axis.horizontal,
            child: Row(
              children: List.generate(7, (index) {
                final weekday = index + 1;
                final selected = weekday == _selectedWeekday;
                return Padding(
                  padding: const EdgeInsets.only(right: 4),
                  child: ChoiceChip(
                    label: Text(ScheduleLogic.weekdayLabel(weekday)),
                    selected: selected,
                    onSelected: (_) => _selectWeekday(weekday),
                  ),
                );
              }),
            ),
          ),
          if (_loading) const LinearProgressIndicator(),
          if (_status.isNotEmpty)
            Padding(
              padding: const EdgeInsets.symmetric(vertical: 8),
              child: Text(_status),
            ),
          ..._items.map((item) {
            final session = ScheduleLogic.sessionKey(_selectedDate, item);
            final selected =
                session != null && selectedSessions.contains(session);
            return CheckboxListTile(
              value: selected,
              onChanged: session == null ? null : (_) => _toggleSession(item),
              title: Text(
                '${ScheduleLogic.formatStartTime(item.jamperkuliahan)}-${ScheduleLogic.formatEndTime(item.jamperkuliahan)}  ${item.namamatakuliah}',
              ),
              subtitle: Text(
                'Kelas ${item.namakelas} • ${item.namaruang} • ID ${item.idkelas}',
              ),
              controlAffinity: ListTileControlAffinity.leading,
            );
          }),
          if (selectedSessions.isNotEmpty) ...[
            const SizedBox(height: 8),
            const Text(
              'Sesi terpilih:',
              style: TextStyle(fontWeight: FontWeight.bold),
            ),
            const SizedBox(height: 4),
            Wrap(
              spacing: 6,
              runSpacing: 4,
              children: selectedSessions
                  .map(
                    (key) => InputChip(
                      label: Text(_sessionLabel(key)),
                      onDeleted: () => _removeSession(key),
                    ),
                  )
                  .toList(),
            ),
          ],
          const SizedBox(height: 12),
          Row(
            children: [
              Expanded(
                child: ElevatedButton(
                  onPressed: _selectAllForDay,
                  child: const Text('Pilih Semua Hari Ini'),
                ),
              ),
              const SizedBox(width: 8),
              Expanded(
                child: OutlinedButton(
                  onPressed: _clearAll,
                  child: const Text('Kosongkan'),
                ),
              ),
            ],
          ),
        ],
      ),
    );
  }
}

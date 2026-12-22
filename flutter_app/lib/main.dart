import 'package:material_ui/material_ui.dart';

import 'core/api_client.dart';
import 'core/models.dart';
import 'core/schedule_logic.dart';
import 'auto_selection_screen.dart';
import 'prefs.dart';
import 'scheduler.dart';

void main() => runApp(const SfsApp());

const _blue = Color(0xFF0087FF);

class SfsApp extends StatelessWidget {
  const SfsApp({super.key});

  @override
  Widget build(BuildContext context) {
    return MaterialApp(
      title: 'SFS AutoPresensi',
      debugShowCheckedModeBanner: false,
      theme: ThemeData(
        colorScheme: ColorScheme.fromSeed(seedColor: _blue),
        scaffoldBackgroundColor: const Color(0xFFE9EDF5),
        useMaterial3: true,
      ),
      home: const BootScreen(),
    );
  }
}

class BootScreen extends StatefulWidget {
  const BootScreen({super.key});

  @override
  State<BootScreen> createState() => _BootScreenState();
}

class _BootScreenState extends State<BootScreen> {
  @override
  void initState() {
    super.initState();
    _route();
  }

  Future<void> _route() async {
    final prefs = await Prefs.load();
    if (!mounted) return;
    await Future<void>.delayed(const Duration(milliseconds: 600));
    if (!mounted) return;
    Navigator.of(context).pushReplacement(
      MaterialPageRoute(
        builder: (_) => prefs.token.isEmpty
            ? LoginScreen(prefs: prefs)
            : HomeScreen(prefs: prefs),
      ),
    );
  }

  @override
  Widget build(BuildContext context) {
    return const Scaffold(
      backgroundColor: _blue,
      body: Center(
        child: Column(
          mainAxisSize: MainAxisSize.min,
          children: [
            Icon(Icons.qr_code_scanner, size: 96, color: Colors.white),
            SizedBox(height: 16),
            Text(
              'SFS AutoPresensi',
              style: TextStyle(color: Colors.white, fontSize: 22),
            ),
            SizedBox(height: 16),
            CircularProgressIndicator(color: Colors.white),
          ],
        ),
      ),
    );
  }
}

class LoginScreen extends StatefulWidget {
  final Prefs prefs;
  const LoginScreen({super.key, required this.prefs});

  @override
  State<LoginScreen> createState() => _LoginScreenState();
}

class _LoginScreenState extends State<LoginScreen> {
  final _username = TextEditingController();
  final _password = TextEditingController();
  final _api = ApiClient();
  String _status = '';

  @override
  void initState() {
    super.initState();
    _username.text = widget.prefs.username;
  }

  Future<void> _login() async {
    final username = _username.text.trim();
    final password = _password.text;
    if (username.isEmpty || password.isEmpty) {
      setState(() => _status = 'Username dan password wajib diisi');
      return;
    }
    setState(() => _status = 'Sedang Login...');
    try {
      final session = await _api.login(username, password);
      await widget.prefs.saveSession(session, username);
      await widget.prefs.log(
        'Login berhasil: ${session.nama} (${session.nim})',
      );
      if (!mounted) return;
      Navigator.of(context).pushReplacement(
        MaterialPageRoute(builder: (_) => HomeScreen(prefs: widget.prefs)),
      );
    } catch (e) {
      await widget.prefs.log('Login gagal: $e');
      setState(() => _status = 'Login gagal: $e');
    }
  }

  @override
  Widget build(BuildContext context) {
    return Scaffold(
      backgroundColor: _blue,
      body: SafeArea(
        child: ListView(
          padding: const EdgeInsets.all(24),
          children: [
            const SizedBox(height: 24),
            const Icon(Icons.qr_code_scanner, size: 120, color: Colors.white),
            const SizedBox(height: 24),
            TextField(
              controller: _username,
              style: const TextStyle(color: _blue),
              decoration: _inputDecoration('Username'),
            ),
            const SizedBox(height: 12),
            TextField(
              controller: _password,
              obscureText: true,
              style: const TextStyle(color: _blue),
              decoration: _inputDecoration('Kata Sandi'),
            ),
            const SizedBox(height: 24),
            ElevatedButton(
              onPressed: _login,
              style: ElevatedButton.styleFrom(
                backgroundColor: const Color(0xFFD81B60),
                foregroundColor: Colors.white,
                minimumSize: const Size(200, 44),
              ),
              child: const Text('Login'),
            ),
            if (_status.isNotEmpty) ...[
              const SizedBox(height: 16),
              Text(
                _status,
                textAlign: TextAlign.center,
                style: const TextStyle(color: Colors.white),
              ),
            ],
          ],
        ),
      ),
    );
  }

  InputDecoration _inputDecoration(String hint) => InputDecoration(
    hintText: hint,
    filled: true,
    fillColor: Colors.white,
    border: OutlineInputBorder(borderRadius: BorderRadius.circular(30)),
  );
}

class HomeScreen extends StatefulWidget {
  final Prefs prefs;
  const HomeScreen({super.key, required this.prefs});

  @override
  State<HomeScreen> createState() => _HomeScreenState();
}

class _HomeScreenState extends State<HomeScreen> {
  final _api = ApiClient();
  late final Scheduler _scheduler;
  List<ScheduleItem> _items = const [];
  String _status = '';
  bool _loading = false;

  @override
  void initState() {
    super.initState();
    _scheduler = Scheduler(widget.prefs, _api);
    _load();
  }

  @override
  void dispose() {
    _scheduler.dispose();
    super.dispose();
  }

  Future<void> _load() async {
    setState(() {
      _loading = true;
      _status = 'Memuat jadwal...';
    });
    final message = await _scheduler.syncSchedule();
    if (!mounted) return;
    setState(() {
      _loading = false;
      _status = message;
      _items = _scheduler.lastItems;
    });
  }

  Future<void> _toggleAuto(bool value) async {
    if (value && !widget.prefs.hasAutoSelection) {
      _status = 'Pilih kelas atau hari/sesi terlebih dahulu';
      setState(() {});
      return;
    }
    await widget.prefs.setAutoEnabled(value);
    if (value) {
      await _load();
    } else {
      _scheduler.dispose();
      await widget.prefs.log('Auto presensi dimatikan');
    }
    if (mounted) setState(() {});
  }

  Future<void> _openSelection() async {
    final navigator = Navigator.of(context);
    await navigator.push(
      MaterialPageRoute(
        builder: (_) => AutoSelectionScreen(prefs: widget.prefs),
      ),
    );
    if (!mounted) return;
    if (widget.prefs.token.isEmpty) {
      navigator.pushReplacement(
        MaterialPageRoute(builder: (_) => LoginScreen(prefs: widget.prefs)),
      );
      return;
    }
    if (widget.prefs.autoEnabled) {
      await _load();
    } else if (mounted) {
      setState(() {});
    }
  }

  Future<void> _logout() async {
    final token = widget.prefs.token;
    if (token.isNotEmpty) {
      try {
        await _api.logout(token);
      } catch (_) {}
    }
    await widget.prefs.clearSession();
    await widget.prefs.setAutoEnabled(false);
    if (!mounted) return;
    Navigator.of(context).pushReplacement(
      MaterialPageRoute(builder: (_) => LoginScreen(prefs: widget.prefs)),
    );
  }

  @override
  Widget build(BuildContext context) {
    final today = ScheduleLogic.today();
    return Scaffold(
      appBar: AppBar(
        backgroundColor: _blue,
        foregroundColor: Colors.white,
        title: const Text('SFS AutoPresensi'),
        actions: [
          IconButton(onPressed: _logout, icon: const Icon(Icons.logout)),
        ],
      ),
      body: RefreshIndicator(
        onRefresh: _load,
        child: ListView(
          padding: const EdgeInsets.all(16),
          children: [
            Card(
              child: ListTile(
                leading: const CircleAvatar(child: Icon(Icons.person)),
                title: Text(
                  widget.prefs.nama.isEmpty ? '-' : widget.prefs.nama,
                ),
                subtitle: Text(
                  widget.prefs.nim.isEmpty ? '-' : widget.prefs.nim,
                ),
              ),
            ),
            const SizedBox(height: 8),
            Card(
              child: SwitchListTile(
                title: const Text('Auto Presensi'),
                subtitle: const Text(
                  'Kirim presensi otomatis saat jam mulai kelas',
                ),
                value: widget.prefs.autoEnabled,
                onChanged: _toggleAuto,
              ),
            ),
            const SizedBox(height: 8),
            OutlinedButton.icon(
              onPressed: _openSelection,
              icon: const Icon(Icons.checklist),
              label: const Text('Pilih Kelas Auto Presensi'),
            ),
            const SizedBox(height: 8),
            Row(
              children: [
                const Expanded(
                  child: Text(
                    'Jadwal Hari Ini',
                    style: TextStyle(fontSize: 18, fontWeight: FontWeight.bold),
                  ),
                ),
                TextButton(
                  onPressed: _loading ? null : _load,
                  child: const Text('Sinkron Jadwal'),
                ),
              ],
            ),
            if (_loading) const LinearProgressIndicator(),
            if (_status.isNotEmpty)
              Padding(
                padding: const EdgeInsets.symmetric(vertical: 4),
                child: Text(
                  _status,
                  style: const TextStyle(color: Colors.black54),
                ),
              ),
            ..._items.map(
              (item) =>
                  _ScheduleCard(item: item, date: today, prefs: widget.prefs),
            ),
            if (_items.isEmpty && !_loading)
              const Padding(
                padding: EdgeInsets.symmetric(vertical: 32),
                child: Center(child: Text('Belum ada jadwal untuk hari ini')),
              ),
            const SizedBox(height: 8),
            Card(
              child: Padding(
                padding: const EdgeInsets.all(12),
                child: Column(
                  crossAxisAlignment: CrossAxisAlignment.start,
                  children: [
                    const Text(
                      'Log',
                      style: TextStyle(fontWeight: FontWeight.bold),
                    ),
                    const SizedBox(height: 4),
                    ...widget.prefs.logs
                        .take(8)
                        .map(
                          (line) =>
                              Text(line, style: const TextStyle(fontSize: 11)),
                        ),
                  ],
                ),
              ),
            ),
          ],
        ),
      ),
    );
  }
}

class _ScheduleCard extends StatelessWidget {
  final ScheduleItem item;
  final String date;
  final Prefs prefs;

  const _ScheduleCard({
    required this.item,
    required this.date,
    required this.prefs,
  });

  @override
  Widget build(BuildContext context) {
    final key = ScheduleLogic.classKey(date, item);
    final selected = prefs.isSelectedForAuto(date, item);
    final status = item.attended
        ? 'SUDAH PRESENSI'
        : prefs.submittedKeys.contains(key)
        ? 'TERKIRIM OTOMATIS'
        : !prefs.autoEnabled
        ? 'MENUNGGU PRESENSI MANUAL'
        : selected
        ? 'AUTO PRESENSI AKTIF SAAT MULAI'
        : 'TIDAK DIPILIH UNTUK AUTO';
    final roomParts = item.namaruang.split('-');
    final room = roomParts.isNotEmpty && roomParts.first.isNotEmpty
        ? roomParts.first
        : item.attendanceRoomId;
    final building = roomParts.length >= 3
        ? '${roomParts[1]} - ${roomParts[2]}'
        : item.namaruang;

    return Card(
      child: Padding(
        padding: const EdgeInsets.all(12),
        child: Row(
          crossAxisAlignment: CrossAxisAlignment.start,
          children: [
            Container(
              width: 48,
              height: 48,
              alignment: Alignment.center,
              decoration: BoxDecoration(
                color: const Color(0xFFFB253F),
                borderRadius: BorderRadius.circular(8),
              ),
              child: Text(
                item.namakelas
                    .trim()
                    .split(' ')
                    .last
                    .padRight(4)
                    .substring(0, 4),
                style: const TextStyle(
                  color: Colors.white,
                  fontWeight: FontWeight.bold,
                ),
              ),
            ),
            const SizedBox(width: 12),
            Expanded(
              child: Column(
                crossAxisAlignment: CrossAxisAlignment.start,
                children: [
                  Text(
                    item.namamatakuliah,
                    style: const TextStyle(fontWeight: FontWeight.bold),
                  ),
                  const SizedBox(height: 4),
                  Text(
                    '${ScheduleLogic.formatStartTime(item.jamperkuliahan)} • ${item.jamperkuliahan}',
                    style: const TextStyle(fontSize: 12),
                  ),
                  Text('Ruang: $room', style: const TextStyle(fontSize: 12)),
                  Text(
                    'Gedung: $building',
                    style: const TextStyle(fontSize: 12),
                  ),
                  Text(
                    'Jurnal: ${item.jurnal.isEmpty ? '-' : item.jurnal}',
                    style: const TextStyle(fontSize: 12),
                  ),
                  const SizedBox(height: 4),
                  Text(
                    status,
                    style: const TextStyle(
                      fontSize: 12,
                      color: _blue,
                      fontWeight: FontWeight.w600,
                    ),
                  ),
                ],
              ),
            ),
          ],
        ),
      ),
    );
  }
}

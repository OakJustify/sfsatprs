import 'dart:async';
import 'dart:convert';
import 'dart:io';

import 'crypto.dart';
import 'models.dart';

class ApiException implements Exception {
  final String message;
  final int? httpCode;

  const ApiException(this.message, [this.httpCode]);

  bool get isAuthError => httpCode == 401;

  @override
  String toString() => message;
}

class ApiClient {
  static const String baseUrl = 'https://api-sister.unej.ac.id/';
  static const String apiVersion = 'MasFana';
  static const String campusLatitude = '-8.1621359';
  static const String campusLongitude = '113.7210177';
  static const String campusLocation = '$campusLongitude,$campusLatitude';

  static const String _acceptFullJson = 'application/vnd.yourapi.v1.full+json';
  static const String _acceptJson = 'application/json';

  static String buildAttendancePayload({
    required String idruang,
    required String localIp,
    required String publicIp,
  }) {
    return jsonEncode({
      'versi': apiVersion,
      'idruang': idruang,
      'ipakses': localIp,
      'lokasi': campusLocation,
      'stsjenisabsensi': '7',
      'ippublik': publicIp,
      'stsfake': 'false',
    });
  }

  Future<LoginSession> login(String username, String password) async {
    final payload = jsonEncode({'username': username, 'password': password});
    final root = await _send(
      path: 'login',
      payload: payload,
      accept: _acceptFullJson,
      userAgent: 'Android Login',
    );
    if (root['success'] != true) {
      throw ApiException(_str(root, 'message').ifEmpty('Login gagal'));
    }
    final streams = _str(root, 'streams');
    if (streams.isEmpty) {
      throw const ApiException('Respons login tidak berisi data');
    }
    final data = _decodeRoot(streams);
    final token = _str(data, 'token');
    if (token.isEmpty) throw const ApiException('Token login tidak ditemukan');
    return LoginSession(
      token: token,
      nim: _str(data, 'nim'),
      nama: _str(data, 'nama'),
      thnakademik: _str(data, 'thnakademikaktif'),
      fakultas: _str(data, 'namafakultas'),
      prodi: _str(data, 'namaprogramstudi'),
      foto: _str(data, 'foto'),
    );
  }

  Future<List<ScheduleItem>> fetchSchedule({
    required String token,
    required String thnakademik,
    required String date,
  }) async {
    final payload = jsonEncode({'thnakademik': thnakademik, 'tanggal': date});
    final root = await _send(
      path: 'perkuliahan/kehadiranbytgl',
      payload: payload,
      accept: _acceptJson,
      userAgent: 'Android KehadiranByTanggal',
      token: token,
    );
    if (root['success'] == false) {
      throw ApiException(
        _str(root, 'message').ifEmpty('Gagal mengambil jadwal'),
      );
    }
    final data = _decryptStreams(root);
    if (data == null) return const [];
    final rawList = data['data'];
    if (rawList is! List) return const [];
    return rawList
        .whereType<Map<String, dynamic>>()
        .map(ScheduleItem.fromMap)
        .toList();
  }

  Future<String> submitAttendance({
    required String token,
    required String idruang,
  }) async {
    final payload = buildAttendancePayload(
      idruang: idruang,
      localIp: await _localIpAddress(),
      publicIp: await _fetchPublicIp(),
    );
    final root = await _send(
      path: 'perkuliahan/insertkehadiran',
      payload: payload,
      accept: _acceptJson,
      userAgent: 'Android insertkehadiran',
      token: token,
    );
    if (root.containsKey('success') && root['success'] != true) {
      throw ApiException(_extractMessage(root));
    }
    final data = _decryptStreams(root);
    final message = data == null ? '' : _firstMessage(data);
    if (message.isNotEmpty) return message;
    return _str(root, 'message').ifEmpty('Presensi berhasil');
  }

  Future<void> logout(String token) async {
    await _formPost(
      path: 'login/logout',
      fields: const {},
      headers: {
        'Accept': _acceptFullJson,
        'User-Agent': 'Android Logout',
        'Authorization': 'Bearer $token',
      },
    );
  }

  Future<Map<String, dynamic>> _send({
    required String path,
    required String payload,
    required String accept,
    required String userAgent,
    String? token,
  }) async {
    final headers = <String, String>{
      'Accept': accept,
      'User-Agent': userAgent,
      if (token != null && token.isNotEmpty) 'Authorization': 'Bearer $token',
    };
    final result = await _formPost(
      path: path,
      fields: {'streams': SfsCrypto.encrypt(payload)},
      headers: headers,
    );
    if (result.status < 200 || result.status >= 300) {
      throw ApiException(
        _extractError(result.body, result.status),
        result.status,
      );
    }
    return jsonDecode(result.body) as Map<String, dynamic>;
  }

  Future<_HttpResult> _formPost({
    required String path,
    required Map<String, String> fields,
    required Map<String, String> headers,
  }) async {
    final client = HttpClient()
      ..connectionTimeout = const Duration(seconds: 15);
    try {
      final request = await client.postUrl(Uri.parse('$baseUrl$path'));
      request.headers.set(
        'Content-Type',
        'application/x-www-form-urlencoded; charset=UTF-8',
      );
      headers.forEach(request.headers.set);
      final body = fields.entries
          .map(
            (e) =>
                '${Uri.encodeQueryComponent(e.key)}=${Uri.encodeQueryComponent(e.value)}',
          )
          .join('&');
      request.write(body);
      final response = await request.close().timeout(
        const Duration(seconds: 30),
      );
      final text = await response.transform(utf8.decoder).join();
      return _HttpResult(response.statusCode, text);
    } finally {
      client.close(force: true);
    }
  }

  Future<String> _httpGet(String url) async {
    final client = HttpClient()
      ..connectionTimeout = const Duration(seconds: 10);
    try {
      final request = await client.getUrl(Uri.parse(url));
      request.headers.set('User-Agent', 'SFS-AutoPresensi');
      final response = await request.close().timeout(
        const Duration(seconds: 10),
      );
      final text = await response.transform(utf8.decoder).join();
      if (response.statusCode < 200 || response.statusCode >= 300) {
        throw ApiException('HTTP ${response.statusCode}', response.statusCode);
      }
      return text;
    } finally {
      client.close(force: true);
    }
  }

  Future<String> _fetchPublicIp() async {
    try {
      final json = await _httpGet('https://api.ipify.org/?format=json');
      final decoded = jsonDecode(json) as Map<String, dynamic>;
      final ip = _str(decoded, 'ip').trim();
      if (ip.isNotEmpty) return ip;
    } catch (_) {
      // Try plain-text endpoint next.
    }
    try {
      final ip = (await _httpGet('https://api.ipify.org')).trim();
      if (ip.isNotEmpty && !ip.contains('<')) return ip;
    } catch (_) {
      // Report below.
    }
    throw const ApiException('Tidak dapat mengambil IP publik');
  }

  Future<String> _localIpAddress() async {
    try {
      final interfaces = await NetworkInterface.list(
        type: InternetAddressType.IPv4,
        includeLoopback: false,
      );
      final candidates = <({String name, String address})>[];
      for (final iface in interfaces) {
        for (final addr in iface.addresses) {
          final address = addr.address;
          if (address.isNotEmpty) {
            candidates.add((name: iface.name, address: address));
          }
        }
      }
      final preferred = candidates.where(
        (c) => c.name.startsWith('wlan') || c.name.startsWith('eth'),
      );
      if (preferred.isNotEmpty) return preferred.first.address;
      return candidates.isNotEmpty ? candidates.first.address : '';
    } catch (_) {
      return '';
    }
  }

  Map<String, dynamic>? _decryptStreams(Map<String, dynamic> root) {
    final streams = _str(root, 'streams');
    if (streams.isEmpty) return null;
    return _decodeRoot(streams);
  }

  Map<String, dynamic> _decodeRoot(String streams) =>
      jsonDecode(SfsCrypto.decrypt(streams)) as Map<String, dynamic>;

  String _firstMessage(Map<String, dynamic> data) {
    final messages = _str(data, 'messages');
    if (messages.isNotEmpty) return messages;
    return _str(data, 'message');
  }

  String _extractError(String body, int code) {
    try {
      final root = jsonDecode(body) as Map<String, dynamic>;
      final data = _decryptStreams(root);
      final message = data == null ? '' : _firstMessage(data);
      if (message.isNotEmpty) return message;
      return _str(
        root,
        'message',
      ).ifEmpty(_str(root, 'msg')).ifEmpty('HTTP $code');
    } catch (_) {
      return 'HTTP $code';
    }
  }

  String _extractMessage(Map<String, dynamic> root) {
    final data = _decryptStreams(root);
    final message = data == null ? '' : _firstMessage(data);
    if (message.isNotEmpty) return message;
    return _str(root, 'message').ifEmpty('Gagal memproses permintaan');
  }

  String _str(Map<String, dynamic> map, String key) {
    final value = map[key];
    return value == null ? '' : value.toString();
  }
}

class _HttpResult {
  final int status;
  final String body;
  const _HttpResult(this.status, this.body);
}

extension _StringX on String {
  String ifEmpty(String fallback) => isEmpty ? fallback : this;
}

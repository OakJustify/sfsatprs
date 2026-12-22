class LoginSession {
  final String token;
  final String nim;
  final String nama;
  final String thnakademik;
  final String fakultas;
  final String prodi;
  final String foto;

  const LoginSession({
    required this.token,
    required this.nim,
    required this.nama,
    required this.thnakademik,
    this.fakultas = '',
    this.prodi = '',
    this.foto = '',
  });
}

class ScheduleItem {
  final String idkelas;
  final String ridkelas;
  final String idruang;
  final String ridruang;
  final String namakelas;
  final String namamatakuliah;
  final String namaruang;
  final String jamperkuliahan;
  final String tglperkuliahan;
  final String tglabsen;
  final String waktukehadiran;
  final String jurnal;
  final String linkmmp;
  final String kelompokkegiatanmatakuliah;

  const ScheduleItem({
    required this.idkelas,
    required this.ridkelas,
    required this.idruang,
    required this.ridruang,
    required this.namakelas,
    required this.namamatakuliah,
    required this.namaruang,
    required this.jamperkuliahan,
    required this.tglperkuliahan,
    required this.tglabsen,
    required this.waktukehadiran,
    required this.jurnal,
    required this.linkmmp,
    required this.kelompokkegiatanmatakuliah,
  });

  String get attendanceRoomId => ridruang.isNotEmpty ? ridruang : idruang;

  bool get attended => waktukehadiran.isNotEmpty && waktukehadiran != 'null';

  Map<String, dynamic> toMap() => {
    'idkelas': idkelas,
    'ridkelas': ridkelas,
    'idruang': idruang,
    'ridruang': ridruang,
    'namakelas': namakelas,
    'namamatakuliah': namamatakuliah,
    'namaruang': namaruang,
    'jamperkuliahan': jamperkuliahan,
    'tglperkuliahan': tglperkuliahan,
    'tglabsen': tglabsen,
    'waktukehadiran': waktukehadiran,
    'jurnal': jurnal,
    'linkmmp': linkmmp,
    'kelompokkegiatanmatakuliah': kelompokkegiatanmatakuliah,
  };

  factory ScheduleItem.fromMap(Map<String, dynamic> map) => ScheduleItem(
    idkelas: _str(map, 'idkelas'),
    ridkelas: _str(map, 'ridkelas'),
    idruang: _str(map, 'idruang'),
    ridruang: _str(map, 'ridruang'),
    namakelas: _str(map, 'namakelas'),
    namamatakuliah: _str(map, 'namamatakuliah'),
    namaruang: _str(map, 'namaruang'),
    jamperkuliahan: _str(map, 'jamperkuliahan'),
    tglperkuliahan: _str(map, 'tglperkuliahan'),
    tglabsen: _str(map, 'tglabsen'),
    waktukehadiran: _str(map, 'waktukehadiran'),
    jurnal: _str(map, 'jurnal'),
    linkmmp: _str(map, 'linkmmp'),
    kelompokkegiatanmatakuliah: _str(map, 'kelompokkegiatanmatakuliah'),
  );

  static String _str(Map<String, dynamic> map, String key) {
    final value = map[key];
    return value == null ? '' : value.toString();
  }
}

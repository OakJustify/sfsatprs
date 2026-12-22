import 'package:flutter_test/flutter_test.dart';
import 'package:sfs_autopresensi/core/api_client.dart';
import 'package:sfs_autopresensi/core/crypto.dart';
import 'package:sfs_autopresensi/core/schedule_logic.dart';

void main() {
  test('decrypts reference ciphertext', () {
    const plaintext =
        '{"versi":"MasFana","idruang":"123","ipakses":"10.0.0.1","lokasi":"113.7210177,-8.1621359","stsjenisabsensi":"7","ippublik":"1.2.3.4","stsfake":"false"}';
    const ciphertext =
        'eyJpdiI6IkFBRUNBd1FGQmdjSUNRb0xEQTBPRHc9PSIsInZhbHVlIjoiU3kvVElwc3cwa1JKK2JSSmMxRlFmTDk1dGJhcFN3UFRYbm4xMmtmQS94c1lsbEVyWDRFUFcrb1JXeTdoYWFUWHB4LzRiV3ZVcHd4UllldGRWdWRmcys2dmhHYlB2S2t5NGNaVTVNQ3QxbHNmZFhIbjdTN0RTQk1PQ1ZCRXprMmd4VHRTalNjeXZpL3FDSUp5d0Rwb0o4NTQxcHNieWtnN0xuY2p1Ryswc2h6cnJ1UW8yc1JwN1R1QkFTY3UvV2RzM2c1V2dXMm1FNFE4eW1XelFnN0dDTFZWOUorc05Zd1Q5djNDMkhhMCs1d1UzN29WRXN0L1lCSVRjaGZ0ZmRMYUlpeU9JVnpFeGlnTDdWL2Voa2hYdU8zV25pdHJYUUFZMjVnT0tLYUt1ekU9IiwibWFjIjoiMjU3MTJmNmYzMTRlZjU5MjA2MTFhYTU4ZjYzZjZkN2FjYTFiNjMxZDI5ODZjOTY3MTZiOGM4OWNlYTdjNzA3MSJ9';
    expect(SfsCrypto.decrypt(ciphertext), plaintext);
  });

  test('encrypt roundtrip', () {
    const value = '{"a":1}';
    expect(SfsCrypto.decrypt(SfsCrypto.encrypt(value)), value);
  });

  test('attendance payload fields', () {
    final payload = ApiClient.buildAttendancePayload(
      idruang: 'R-101',
      localIp: '10.0.0.7',
      publicIp: '203.0.113.9',
    );
    expect(payload, contains('"stsjenisabsensi":"7"'));
    expect(payload, contains('"lokasi":"113.7210177,-8.1621359"'));
  });

  test('parses and formats start time', () {
    expect(ScheduleLogic.parseStartTime('07:30-09:10 WIB')?.hour, 7);
    expect(ScheduleLogic.formatStartTime('07:30 - 09:10 WIB'), '07:30');
    expect(ScheduleLogic.parseStartTime('25:00-26:00 WIB'), isNull);
  });
}

import 'dart:convert';
import 'dart:math';
import 'dart:typed_data';

import 'package:crypto/crypto.dart' as crypto;
import 'package:encrypt/encrypt.dart' as enc;

/// Wire-compatible implementation of the SISTER API encryption
/// (AES-256-CBC/PKCS7 + HMAC-SHA256) reverse-engineered from the reference APK.
class SfsCrypto {
  // Base64 decode of Keys.databyte from the reference APK.
  static final Uint8List _key = base64.decode(
    'RFVtTTlaS0pkT3lmbnk3djNaZEo4WEszYUtKN3hSaEU=',
  );

  static final Random _random = Random.secure();

  static String encrypt(String plaintext) {
    final inner = base64.encode(utf8.encode(plaintext));
    final serialized = 's:${inner.length}:"$inner";';

    final ivBytes = Uint8List.fromList(
      List<int>.generate(16, (_) => _random.nextInt(256)),
    );
    final iv = enc.IV(ivBytes);
    final encrypter = enc.Encrypter(
      enc.AES(enc.Key(_key), mode: enc.AESMode.cbc, padding: 'PKCS7'),
    );
    final encrypted = encrypter.encryptBytes(utf8.encode(serialized), iv: iv);

    final ivB64 = base64.encode(ivBytes);
    final valueB64 = base64.encode(encrypted.bytes);
    final mac = crypto.Hmac(crypto.sha256, _key)
        .convert(utf8.encode('$ivB64$valueB64'))
        .bytes
        .map((b) => b.toRadixString(16).padLeft(2, '0'))
        .join();

    final json = jsonEncode({'iv': ivB64, 'value': valueB64, 'mac': mac});
    return base64.encode(utf8.encode(json));
  }

  static String decrypt(String encoded) {
    final outerJson = utf8.decode(
      base64.decode(_stripWhitespace(encoded.replaceAll(r'\n', '').trim())),
    );
    final secureData = jsonDecode(outerJson) as Map<String, dynamic>;
    final ivBytes = base64.decode(_stripWhitespace(secureData['iv'] as String));
    final valueBytes = base64.decode(
      _stripWhitespace(secureData['value'] as String),
    );

    final encrypter = enc.Encrypter(
      enc.AES(enc.Key(_key), mode: enc.AESMode.cbc, padding: 'PKCS7'),
    );
    final plainBytes = encrypter.decryptBytes(
      enc.Encrypted(valueBytes),
      iv: enc.IV(ivBytes),
    );
    final innerBase64 = _extractQuotedBase64(plainBytes);
    return utf8.decode(base64.decode(_stripWhitespace(innerBase64)));
  }

  static String _stripWhitespace(String value) =>
      value.replaceAll(RegExp(r'\s+'), '');

  static String _extractQuotedBase64(List<int> bytes) {
    const quote = 0x22;
    final openQuote = bytes.indexOf(quote);
    if (openQuote < 0) {
      throw const FormatException('Unexpected decrypted payload format');
    }
    var closeQuote = -1;
    for (var i = openQuote + 1; i < bytes.length; i++) {
      if (bytes[i] == quote) {
        closeQuote = i;
        break;
      }
    }
    final end = closeQuote > openQuote ? closeQuote : bytes.length - 1;
    return ascii.decode(bytes.sublist(openQuote + 1, end));
  }
}

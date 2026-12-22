# Reverse-Engineering Notes — Sister for Teknik (`reference/Sister for Teknik.apk`)

## App identity
- Package: `com.fana.teknikforstudent` (code package `com.unej.sisterforstudent`)
- Version: `MasFana` (versionCode 88, `BuildConfig.VERSION_NAME` = `3.9.8`)
- Base API: `https://api-sister.unej.ac.id/`
- Public IP check: `https://api.ipify.org/?format=json` (APK uses plain text `api.ipify.org` too)
- Stack: Retrofit 2 + OkHttp, Gson, jsoup, Firebase, Google Maps, Joda-Time, SQLite (`db_local_sfs.db`)

## Encryption (`config.secure.Encrypt` / `Decrypt`, `handler.EncrDencrHandler`)
Every `streams` field is an encrypted JSON payload:
1. `plaintext` (UTF-8) → Base64 (NO_WRAP)
2. Wrap as `s:<base64 length>:"<base64>";`
3. Encrypt with AES/CBC/PKCS5Padding. Key = Base64-decoded `Keys.databyte` = `DUmM9ZKJdOyfny7v3ZdJ8XK3aKJ7xRhE` (32 bytes, AES-256). Random IV.
4. HMAC-SHA256 over `Base64(iv)` with the same key → lowercase hex MAC.
5. JSON `{"iv": "<b64 iv>", "value": "<b64 ciphertext>", "mac": "<hex>"}` → Base64 (NO_WRAP) → sent in form field `streams` (newlines stripped).

Responses carry `{code, message, success, streams}` where `streams` is decrypted with the same scheme to obtain JSON (`messages`/`message`/`data`, etc.).

## Authentication
`POST https://api-sister.unej.ac.id/login`
- Headers: `Accept: application/vnd.yourapi.v1.full+json`, `User-Agent: Android Login`
- Form: `streams = Encrypt({"username": "...", "password": "..."})`
- Decrypted response contains: `token`, `idpersonal`, `nim`, `nama`, `namafakultas`, `namaprogramstudi`, `thnakademikaktif`, `kdrole`, `role`, `foto`, `idtelegram`.
- Subsequent calls send `Authorization: Bearer <token>`.

## Attendance submission
`POST https://api-sister.unej.ac.id/perkuliahan/insertkehadiran`
- Headers: `Accept: application/json`, `User-Agent: Android insertkehadiran`, `Authorization: Bearer <token>`
- Decrypted request payload:
```json
{
  "versi": "<versionName>",
  "idruang": "<room id>",
  "ipakses": "<device local IPv4>",
  "lokasi": "<longitude>,<latitude>",
  "stsjenisabsensi": "7",
  "ippublik": "<public IP>",
  "stsfake": "false"
}
```
`stsjenisabsensi` observed values in the APK:
- `"1"` — QR code scan flow (`idRuang = QR.split(";")[0]`)
- `"7"` — biometric flow / schedule-list attendance (uses `ridruang` from the schedule)
- `"kode"` field exists in `PresensiHandler` but is not populated in the current flows.

Success response is decrypted and shows `messages` (fallback `message`) in an alert dialog.

## Today's schedule
`POST https://api-sister.unej.ac.id/perkuliahan/kehadiranbytgl`
- Headers: `Accept: application/json`, `User-Agent: Android KehadiranByTanggal`, `Authorization: Bearer <token>`
- Decrypted request: `{"thnakademik": "<thnakademikaktif>", "tanggal": "yyyy-MM-dd"}` (local Asia/Jakarta date)
- Decrypted response: `{"data": [ { idkelas, ridkelas, idruang, ridruang, namakelas, namamatakuliah, namaruang, jamperkuliahan, tglperkuliahan, tglabsen, waktukehadiran, jurnal, linkmmp, ... } ]}`
- Each schedule item has an attendance icon in `JadwalByTglAdapter` that calls `GetIpPublicHandler(activity, ridruang, ridruang, versi, lokasi, "7")` — i.e. auto-attendance uses `ridruang` as `idruang` and type `"7"`.
- `waktukehadiran` non-empty means the class is already attended.
- `jamperkuliahan` looks like `"07:30-09:10 WIB"`; start time is the part before `-`.

## Location
`config.geo.GeoLocationServices.onLocationChanged` ignores the real GPS fix and broadcasts hardcoded:
- latitude `-8.1621359`, longitude `113.7210177` (UNEJ campus)
- mock `false`
- accuracy from the fix

`HomeMain` composes the attendance location string as `"longitude,latitude"`:
`lokasi_presensi = stringExtra2 + "," + stringExtra` (longitude first).

## Offline flow (not implemented in the new app)
The APK stores failed submissions in SQLite `log_presensi` and syncs via `POST /perkuliahan/synckehadiran` (payload `{"lokasi":[{lokasi,timelog,stsfake,stsjenis}]}`), and logs GPS via `POST /perkuliahan/inloglokasi` every 5 minutes.

## Other endpoints seen
- `POST /perkuliahan/geolocation/daftar-gedung` (building polygons, encrypted `streams`; sent empty in APK)
- `POST /perkuliahan/detailkehadiran`
- `POST /perkuliahan/kehadiran`
- `POST /perkuliahan/insertkehadiranmagang`
- `POST /perkuliahan/zoom/list-meeting-kelas`
- `POST /login/logout`, `/login/cekupdate`, `/login/notifikasi`, `/login/kirimfcm`, etc.

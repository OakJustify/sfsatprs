package com.sfs.autopresensi

import org.json.JSONObject

data class LoginSession(
    val token: String,
    val nim: String,
    val nama: String,
    val thnakademik: String,
    val fakultas: String = "",
    val prodi: String = "",
    val foto: String = ""
)

data class ScheduleItem(
    val idkelas: String,
    val ridkelas: String,
    val idruang: String,
    val ridruang: String,
    val namakelas: String,
    val namamatakuliah: String,
    val namaruang: String,
    val jamperkuliahan: String,
    val tglperkuliahan: String,
    val tglabsen: String,
    val waktukehadiran: String,
    val jurnal: String,
    val linkmmp: String,
    val kelompokkegiatanmatakuliah: String
) {
    val attendanceRoomId: String
        get() = ridruang.ifBlank { idruang }

    val attended: Boolean
        get() = waktukehadiran.isNotBlank() && waktukehadiran != "null"

    fun toJson(): JSONObject = JSONObject()
        .put("idkelas", idkelas)
        .put("ridkelas", ridkelas)
        .put("idruang", idruang)
        .put("ridruang", ridruang)
        .put("namakelas", namakelas)
        .put("namamatakuliah", namamatakuliah)
        .put("namaruang", namaruang)
        .put("jamperkuliahan", jamperkuliahan)
        .put("tglperkuliahan", tglperkuliahan)
        .put("tglabsen", tglabsen)
        .put("waktukehadiran", waktukehadiran)
        .put("jurnal", jurnal)
        .put("linkmmp", linkmmp)
        .put("kelompokkegiatanmatakuliah", kelompokkegiatanmatakuliah)

    companion object {
        fun fromJson(o: JSONObject): ScheduleItem = ScheduleItem(
            idkelas = o.str("idkelas"),
            ridkelas = o.str("ridkelas"),
            idruang = o.str("idruang"),
            ridruang = o.str("ridruang"),
            namakelas = o.str("namakelas"),
            namamatakuliah = o.str("namamatakuliah"),
            namaruang = o.str("namaruang"),
            jamperkuliahan = o.str("jamperkuliahan"),
            tglperkuliahan = o.str("tglperkuliahan"),
            tglabsen = o.str("tglabsen"),
            waktukehadiran = o.str("waktukehadiran"),
            jurnal = o.str("jurnal"),
            linkmmp = o.str("linkmmp"),
            kelompokkegiatanmatakuliah = o.str("kelompokkegiatanmatakuliah")
        )
    }
}

fun JSONObject.str(name: String): String {
    if (!has(name) || isNull(name)) return ""
    return optString(name, "")
}

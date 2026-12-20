package io.github.escosis.hwtfaceswap.ui

import io.github.escosis.hwtfaceswap.protocol.DeviceRefusal

/**
 * 将已知的设备拒绝和协议数据异常转换为可读提示。
 * 不把未解释的码说成容量问题，也不把无法解析的回包当作成功。
 */
object OperationFailureText {
    @JvmStatic
    fun forReason(reason: String): String? {
        if (reason.contains("WIRE_FACE_LIST_OVERLONG_TEXT")) {
            return "ID atau versi tampilan jam yang dikembalikan jam tangan terlalu panjang, tidak dapat memastikan hasil operasi ini. Periksa di jam tangan lalu coba lagi."
        }
        if (reason.contains("LEGACY_BR_APP_ENVELOPE_UNSUPPORTED")) {
            return "Jam tangan mengembalikan paket terenkripsi lapisan aplikasi lama yang belum dapat diurai WristMirror, hasil operasi belum terkonfirmasi. Hubungkan ulang lalu periksa daftar."
        }
        // 界面拿到的可能是操作摘要而非裸码串；两种情况都要能识别已知码。
        val trailing = DeviceRefusal.codeOf(reason)
        val code = if (DeviceRefusal.known(trailing)) trailing else DeviceRefusal.knownCodeIn(reason)
        return when {
            DeviceRefusal.limited(code) -> "Jumlah tampilan jam/file di jam tangan telah mencapai batas. Hapus satu tampilan jam yang tidak digunakan di jam tangan, lalu segarkan daftar dan coba lagi (Anda juga dapat menghapus musik di jam tangan)."
            DeviceRefusal.noSpace(code) -> "Ruang penyimpanan jam tangan tidak mencukupi. Bersihkan tampilan jam atau musik, lalu segarkan daftar dan coba lagi."
            else -> null
        }
    }
}
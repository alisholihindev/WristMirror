package io.github.escosis.hwtfaceswap.protocol;

/**
 * 传输层失败后的有界恢复节奏。数值不是自创的，而是照抄腕连
 * {@code com.watch.assistant.bridge.w0.l0(String,u0)} 的恢复调度：
 *
 * <pre>
 *   attempts+=1;
 *   if(!reconnected && attempts==1) postDelayed(恢复, 800ms);   // "Watch service busy. Retrying..."
 *   else if(!reconnected && attempts==2) postDelayed(恢复, 1200ms); // "Watch service busy. Reconnecting..."
 *   else 终止："Watch service rejected the operation after reconnect (100004)."
 * </pre>
 *
 * 也就是说原厂只给两次机会：第一次 800 ms、第二次 1200 ms，第三次直接放弃并明确报错，
 * 绝不会无限重连。本类保持同样的次数与间隔。
 *
 * 与腕连的唯一映射差异：腕连第一次是"同一会话内重试"，因为他们面对的是 100004（服务忙，
 * 链路仍在）；我们面对的是 RFCOMM 读失败（链路已断，同会话重试无意义），所以两次机会
 * 都落到"重建通道"上，次数和间隔仍与腕连一致。
 *
 * 纯策略：不引用 Android，不发送任何报文。
 */
public final class ConnectionRecovery {
    /** 与腕连 attempts==1 的 postDelayed 相同。 */
    public static final long FIRST_DELAY_MS = 800L;
    /** 与腕连 attempts==2 的 postDelayed 相同。 */
    public static final long SECOND_DELAY_MS = 1200L;
    /** 腕连第三次不再调度，直接报"after reconnect"失败；我们也只给两次。 */
    public static final int MAX_ATTEMPTS = 2;

    private ConnectionRecovery() {}

    /** attempt 从 1 开始；越界钳到最后一档，绝不返回 0 造成忙等。 */
    public static long delayMs(int attempt) {
        if (attempt <= 1) return FIRST_DELAY_MS;
        return SECOND_DELAY_MS;
    }

    public static int maxAttempts() { return MAX_ATTEMPTS; }

    /** 是否值得自动重建：仅传输/超时层失败，且这些失败重试不会改变设备侧的安全状态。 */
    public static boolean retryable(String code) {
        if (code == null) return false;
        String c = code.trim();
        if (c.isEmpty()) return false;
        if (c.startsWith("BLUETOOTH_PERMISSION_REQUIRED")) return false;
        if (c.startsWith("BLUETOOTH_DISABLED")) return false;
        if (c.startsWith("DEVICE_ADDRESS_INVALID")) return false;
        if (c.startsWith("HUAWEI_INTERNAL_ID_")) return false;
        if (c.startsWith("SYSTEM_PAIRING_REJECTED")) return false;
        if (c.startsWith("SYSTEM_PAIRING_NOT_STARTED")) return false;
        if (c.startsWith("ISO_PEER_ERROR")) return false;
        if (c.startsWith("PEER_REJECTED")) return false;
        // 不确定的文件结果必须由用户重新核对，不能靠自动重建把它变成"看起来成功"。
        if (c.startsWith("WATCHFACE_OPERATION_UNCERTAIN_RECONNECT")) return false;
        if (c.startsWith("RECONNECT_AFTER_UNCERTAIN_FILE_RESULT")) return false;
        if (c.startsWith("RFCOMM_")) return true;
        if (c.startsWith("CONNECTION_STAGE_TIMEOUT_LEGACY_GATT_")) return false;
        if (c.startsWith("CONNECTION_STAGE_TIMEOUT_")) return true;
        return false;
    }

    /** 把原始失败串归一成稳定原因，便于日志统计与界面文案。 */
    public static String cause(String code) {
        if (code == null) return "UNKNOWN";
        String c = code.trim();
        if (c.startsWith("RFCOMM_READ_FAILED")) return "LINK_READ_FAILED";
        if (c.startsWith("RFCOMM_EOF")) return "LINK_STREAM_ENDED";
        if (c.startsWith("RFCOMM_WRITE_FAILED")) return "LINK_WRITE_FAILED";
        if (c.startsWith("RFCOMM_CONNECT_FAILED")) return "LINK_OPEN_FAILED";
        if (c.startsWith("CONNECTION_STAGE_TIMEOUT_")) return "STAGE_TIMEOUT";
        if (c.startsWith("BLUETOOTH_DISABLED")) return "BLUETOOTH_DISABLED";
        if (c.startsWith("BLUETOOTH_PERMISSION_REQUIRED")) return "PERMISSION_REQUIRED";
        if (c.startsWith("SYSTEM_PAIRING_REJECTED")) return "PAIRING_REJECTED";
        return "OTHER";
    }

    /** 界面上直接可读的失败说明；不承诺任何未经验证的设备行为。 */
    public static String describe(String code) {
        String c = code == null ? "" : code.trim();
        String cause = cause(c);
        if (c.equals("GATT_TIMEOUT_CONNECT")) return "Koneksi BLE tidak terbentuk dalam 20 detik. Pastikan jam tangan dapat dihubungkan dan tutup aplikasi lain yang menggunakan koneksi.";
        if (c.equals("GATT_TIMEOUT_SERVICES")) return "BLE terhubung, tetapi tidak menerima hasil penemuan layanan. Simpan log lalu coba lagi.";
        if (c.equals("GATT_TIMEOUT_CCCD")) return "Layanan BLE ditemukan, tetapi tidak menerima konfirmasi langganan notifikasi. Autentikasi jam tangan belum dimulai, silakan simpan log.";
        if (c.equals("GATT_CONNECTION_CLOSED")) return "Koneksi BLE ditutup atau sistem mengembalikan kesalahan koneksi. Lihat kode status pada log diagnostik.";
        if ("LINK_READ_FAILED".equals(cause) || "LINK_STREAM_ENDED".equals(cause))
            return "Pembacaan saluran komunikasi terputus atau aliran data berakhir, penyebab pastinya belum diketahui. Pemulihan otomatis maksimal dua kali jika memenuhi syarat; jika masih gagal, simpan log lalu hubungkan lagi.";
        if ("LINK_OPEN_FAILED".equals(cause))
            return "Saluran komunikasi gagal dibuka, belum dapat disimpulkan jam tangan menolak. Pemulihan otomatis maksimal dua kali pada 800/1200 md jika memenuhi syarat; jika masih gagal, simpan log.";
        if ("LINK_WRITE_FAILED".equals(cause))
            return "Gagal menulis ke saluran komunikasi, penyebab pastinya belum diketahui. Dapat dipulihkan secara terbatas jika memenuhi syarat; periksa log dan status koneksi saat ini.";
        if (c.startsWith("CONNECTION_STAGE_TIMEOUT_LEGACY_GATT_"))
            return "Autentikasi atau pemeriksaan ikatan BLE lama tidak menerima balasan dalam batas waktu. Pemasangan atau ikatan tidak diubah, silakan simpan log koneksi.";
        if ("STAGE_TIMEOUT".equals(cause))
            return "Tahap saat ini tidak selesai dalam batas waktu, WristMirror menghentikan sesi ini. Simpan log untuk memeriksa di tahap mana terhenti.";
        if ("BLUETOOTH_DISABLED".equals(cause)) return "Bluetooth ponsel mati, aktifkan Bluetooth lalu hubungkan ulang.";
        if ("PERMISSION_REQUIRED".equals(cause)) return "Izin perangkat di sekitar tidak tersedia, tidak dapat membuka saluran komunikasi.";
        if ("PAIRING_REJECTED".equals(cause)) return "Pemasangan sistem ditolak atau dibatalkan, pasangkan ulang di ponsel dan jam tangan.";
        if (c.startsWith("WATCHFACE_OPERATION_UNCERTAIN_RECONNECT"))
            return "Hasil operasi tampilan jam sebelumnya tidak dapat dipastikan, hubungkan ulang lalu segarkan daftar sebelum melanjutkan.";
        if (c.equals("LIST_QUERY_TIMEOUT"))
            return "Tidak menerima balasan daftar tampilan jam. Hubungkan ulang lalu segarkan; ini bukan berarti jam tangan tidak memiliki tampilan jam.";
        if (c.equals("LEGACY_GATT_LINK_UNSUPPORTED"))
            return "Parameter tautan diterima melalui BLE, tetapi kombinasi parameter autentikasi lama ini belum didukung. Simpan log koneksi, tidak perlu memasangkan ulang Bluetooth Klasik.";
        if (c.startsWith("LEGACY_GATT_VERSION_UNSUPPORTED_"))
            return "Versi autentikasi BLE lama yang dilaporkan jam tangan belum didukung (" + c.substring("LEGACY_GATT_VERSION_UNSUPPORTED_".length()) + ").";
        if (c.equals("LEGACY_GATT_AUTH_REJECTED") || c.startsWith("LEGACY_GATT_PROOF_"))
            return "Gagal memverifikasi respons BLE lama jam tangan. WristMirror menghentikan koneksi tanpa mengubah pemasangan atau ikatan.";
        if (c.equals("LEGACY_GATT_BIND_REQUIRED"))
            return "Respons jam tangan terverifikasi; jam tangan melaporkan perlu ikatan protokol. Kali ini hanya memeriksa status, tanpa mengikat atau membuka operasi tampilan jam.";
        if (c.equals("LEGACY_GATT_BIND_RESUME_UNVERIFIED"))
            return "Respons jam tangan terverifikasi dan ikatan protokol ditemukan, tetapi belum dipastikan aplikasi ini dapat melanjutkannya. Ikatan tidak diubah dan operasi tampilan jam tidak dibuka.";
        if (c.equals("LEGACY_GATT_BIND_OWNER_UNCONFIRMED"))
            return "Respons jam tangan terverifikasi, tetapi jam tangan tidak mengonfirmasi kepemilikan ikatan yang ada. WristMirror tidak mengganti atau menghapus ikatan asli.";
        if (c.equals("LEGACY_GATT_BIND_REJECTED") || c.equals("LEGACY_GATT_BIND_REPLY_INVALID"))
            return "Respons jam tangan terverifikasi, tetapi gagal membaca status ikatan BLE lama yang valid. Ikatan tidak diubah, silakan simpan log koneksi.";
        if (c.equals("LEGACY_GATT_APP_ENVELOPE_UNSUPPORTED"))
            return "Jam tangan menggunakan pembungkus aplikasi BLE lama yang belum terkonfirmasi. WristMirror tidak mengganti autentikasi atau menurunkan verifikasi.";
        if (c.startsWith("LEGACY_BR_SECURE_BOND_REQUIRED"))
            return "Koneksi lama ini memerlukan saluran Bluetooth Klasik aman yang sudah dipasangkan di sistem. Pastikan pemasangan Bluetooth terlebih dahulu.";
        if (c.startsWith("LEGACY_NORMAL_AUTH_UNSUPPORTED") || c.startsWith("LEGACY_BR_LINK_UNSUPPORTED"))
            return "Parameter tautan lama yang dilaporkan jam tangan berada di luar jangkauan dukungan saat ini. WristMirror tidak mencoba metode autentikasi lain.";
        if (c.startsWith("LEGACY_BR_VERSION_UNSUPPORTED_"))
            return "Versi autentikasi lama yang dilaporkan jam tangan belum didukung (" + c.substring("LEGACY_BR_VERSION_UNSUPPORTED_".length()) + ").";
        if (c.startsWith("LEGACY_BR_STATUS_"))
            return "Jam tangan tidak mengembalikan status koneksi lama yang didukung, autentikasi tidak dimulai. Silakan simpan log koneksi.";
        if (c.startsWith("LEGACY_BR_AUTH_REJECTED") || c.startsWith("LEGACY_BR_PROOF_"))
            return "Jam tangan menolak autentikasi lama, atau bukti autentikasi tidak dapat diverifikasi. WristMirror menghentikan koneksi tanpa mengubah pemasangan.";
        if (c.startsWith("LEGACY_BR_APP_ENVELOPE_UNSUPPORTED"))
            return "Jam tangan menggunakan pembungkus enkripsi aplikasi lama yang saat ini tidak didukung. WristMirror tidak mengganti pembungkus atau mengulang operasi.";
        if (c.startsWith("AUTH_TYPE_UNSUPPORTED"))
            return "Tipe autentikasi yang dipilih jam tangan tidak didukung, koneksi dihentikan pada tahap autentikasi.";
        return c.isEmpty() ? "Koneksi belum selesai" : "Koneksi belum selesai: " + c;
    }
}
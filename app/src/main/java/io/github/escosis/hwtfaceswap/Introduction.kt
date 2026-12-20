package io.github.escosis.hwtfaceswap

import java.util.WeakHashMap

/** 本地说明标记；按软件安装版本确认，不含 MAC、账户或厂商协议接受状态。 */
internal class IntroductionReadMarker(
    private val preferenceOwner: Any,
    private val readAcknowledged: () -> Boolean,
    private val commitAcknowledged: () -> Boolean,
) {
    fun isAcknowledged(): Boolean = synchronized(uncommittedOwners) {
        !uncommittedOwners.containsKey(preferenceOwner) && runCatching(readAcknowledged).getOrDefault(false)
    }

    fun acknowledge(): Boolean = synchronized(uncommittedOwners) {
        // SharedPreferences.commit(false/throw) 可能已更新内存，不能把该值当作可靠保存。
        // 同进程新 VM 仍需显示并重试；重试必须真的 commit，不能仅重读内存后跳过写入。
        val committed = runCatching(commitAcknowledged).getOrDefault(false)
        if (committed) uncommittedOwners.remove(preferenceOwner)
        else uncommittedOwners[preferenceOwner] = Unit
        committed
    }

    companion object {
        const val KEY = "introduction_acknowledged"
        const val INSTALLATION_KEY = "introduction_acknowledged_installation"
        fun isCurrentInstallation(acknowledged: String?, current: String): Boolean =
            acknowledged != null && acknowledged == current
        private val uncommittedOwners = WeakHashMap<Any, Unit>()
    }
}

/** 说明未读不消费机会；确认后仍保持原有“首次尝试即消费，包括设置关闭/无设备”的规则。 */
internal class StartupConnectionOpportunity {
    private var taken = false

    fun take(introductionPending: Boolean, eligible: Boolean): Boolean {
        if (introductionPending || taken) return false
        taken = true
        return eligible
    }
}

/** 只在本 Activity 的真实说明退出后登记；暂停可等待 RESUMED，不向其他 Activity/owner 转移。 */
internal class IntroductionStartupCompletion(private val owner: Any) {
    // 只记本地代次/目标，不携带明文 ID；暂停期间换连接/设备/清理后不能借旧说明启动。
    private data class Receipt(val epoch: Long, val revision: Long, val address: String?, val unpairToken: Long) {
        fun isCurrent(state: AppUiState): Boolean = epoch == state.connectionEpoch && revision == state.connectionFormRevision &&
            address == state.selectedDeviceAddress && unpairToken == state.unpairToken
    }
    private var pending: Receipt? = null
    private var consumed = false

    fun recordRetired(callbackOwner: Any, acknowledged: Boolean, current: AppUiState): Boolean {
        if (callbackOwner !== owner || !acknowledged || current.introductionPending || consumed || pending != null) return false
        pending = Receipt(current.connectionEpoch, current.connectionFormRevision, current.selectedDeviceAddress, current.unpairToken)
        return true
    }

    fun take(currentOwner: Any, resumed: Boolean, current: AppUiState): Boolean {
        val receipt = pending ?: return false
        if (currentOwner !== owner || consumed || !resumed) return false
        if (!receipt.isCurrent(current)) { pending = null; consumed = true; return false }
        if (current.introductionPending || !UiPolicy.introductionModalAvailable(current)) return false
        pending = null
        consumed = true
        return true
    }
}

/** 只保护当前说明 owner 的 UI 回调；真实 VM/Activity 另核对最新运行时和连接代次。 */
internal object IntroductionPolicy {
    fun retainWindow(introductionPending: Boolean, acknowledgingHere: Boolean, acknowledgedHere: Boolean, finished: Boolean): Boolean =
        !finished && (introductionPending || acknowledgingHere || acknowledgedHere)

    fun canInteract(ownerAlive: Boolean, ownerVisible: Boolean, current: AppUiState): Boolean =
        ownerAlive && ownerVisible && UiPolicy.showIntroduction(current)

    fun canRetireDismissal(ownerAlive: Boolean, acknowledgedHere: Boolean, finished: Boolean): Boolean =
        ownerAlive && acknowledgedHere && !finished

    fun canFinishDismissal(ownerAlive: Boolean, acknowledgedHere: Boolean, finished: Boolean, current: AppUiState): Boolean =
        canRetireDismissal(ownerAlive, acknowledgedHere, finished) && !current.introductionPending && UiPolicy.introductionModalAvailable(current)

    fun canCompleteAfterDisposal(ownerAlive: Boolean, acknowledgedHere: Boolean, finished: Boolean,
        libraryFinished: Boolean, nativeDisposed: Boolean, current: AppUiState): Boolean =
        libraryFinished && nativeDisposed && canFinishDismissal(ownerAlive, acknowledgedHere, finished, current)
}

internal data class IntroductionTextPart(val text: String, val url: String? = null, val bold: Boolean = false)
internal data class IntroductionListItem(val parts: List<IntroductionTextPart>) {
    val text: String get() = parts.joinToString("") { it.text }
}
internal data class IntroductionSection(val title: String, val items: List<IntroductionListItem>)

/** 内置使用说明；仅使用三级标题和列表，不依赖完整 Markdown 渲染。 */
internal object IntroductionContent {
    // 保留供现有说明弹窗中的复制 helper 编译使用；当前说明不生成链接片段。
    const val VMALL_URL = "https://www.vmall.com"
    val markdown = """
        ### Tentang Proyek
        - WristMirror adalah aplikasi Android untuk mengelola tampilan jam Huawei dan memasang tampilan jam HWT pihak ketiga, menyediakan dua metode yaitu **pasang langsung** dan **ganti tampilan jam yang ada** (metode ganti mendukung versi HarmonyOS terbaru di mana pasang langsung tidak berfungsi), serta mendukung perangkat WATCH, GT, FIT, BAND, dan lainnya yang kompatibel dengan protokol tampilan jam.
        - Versi ini (1.2.3) terutama meningkatkan kompatibilitas pembacaan kapabilitas dan informasi produk setelah autentikasi pada beberapa jam tangan lama, menambahkan diagnostik bertahap untuk koneksi BLE, menyimpan resolusi tampilan jam, serta mengoptimalkan informasi perangkat terakhir pada log diagnostik.
        ### Saran Penggunaan (Wajib Baca!)
        - Sebelum menggunakan, harap **keluar dari Huawei Health dan bersihkan dari latar belakang** agar tidak berebut saluran koneksi yang menyebabkan operasi gagal.
        - Jika gagal terhubung, pastikan menyetujui permintaan pemasangan (pairing) di jam tangan; jika masih gagal, buka Pengaturan jam tangan - Bluetooth - Hubungkan ponsel baru, putuskan ponsel yang terhubung saat ini, lalu coba hubungkan kembali.
        - Setelah beralih mode pada seri WATCH, jika gagal terhubung, putuskan koneksi terlebih dahulu lalu gunakan **Ikat Ulang Protokol**.
        - Disarankan menggunakan fitur bawaan **Ambil Huawei ID**. Salah mengisi dapat menyebabkan jam tangan menanyakan apakah ingin menghapus data; jika muncul peringatan tersebut, jangan setujui—batalkan dan periksa kembali konfigurasi.
        - Bagi pengguna yang memasang melalui Zhuoyitong di HarmonyOS, perhatikan bahwa direktori root pemilih file sebenarnya adalah folder **Data Aplikasi Kompatibel** di Pengelola File.
        - File HWT yang valid memiliki **tiga format**, dan metode pemasangan juga ada dua yaitu **pasang langsung** dan **ganti**, dengan kompatibilitas berbeda untuk tiap perangkat. Penjelasan lengkap akan ditampilkan setelah memilih HWT—harap **baca terlebih dahulu sebelum melanjutkan**!
        - Penggantian akan **menimpa tampilan jam asli**. Unduh tampilan jam gratis terlebih dahulu dari Huawei Health (disarankan dari "Tampilan Jam Gratis Resmi", bukan "Pasar Tampilan Jam"), atau pilih tampilan jam yang tidak lagi digunakan sebagai target. Tampilan jam asli dapat diunduh ulang dari Huawei Health untuk dipulihkan.
    """.trimIndent()

    val sections: List<IntroductionSection> = parse(markdown)

    /** 仅解析内置三级标题、列表与行内加粗，不生成可点击链接。 */
    internal fun parse(source: String): List<IntroductionSection> {
        val sections = mutableListOf<IntroductionSection>()
        var title: String? = null
        val items = mutableListOf<IntroductionListItem>()
        fun finishSection() {
            title?.let { sections += IntroductionSection(it, items.toList()) }
            items.clear()
        }
        source.lineSequence().forEach { raw ->
            val line = raw.trim()
            when {
                line.startsWith("### ") -> {
                    finishSection()
                    title = line.removePrefix("### ")
                }
                line.startsWith("- ") && title != null -> {
                    items += IntroductionListItem(parseInlineBold(line.removePrefix("- ")))
                }
            }
        }
        finishSection()
        return sections.toList()
    }

    /** 解析成对的 `**内容**`；空白或未闭合的标记按原文显示。 */
    internal fun parseInlineBold(text: String): List<IntroductionTextPart> {
        val parts = mutableListOf<IntroductionTextPart>()
        var plainStart = 0
        var cursor = 0
        while (true) {
            val open = text.indexOf("**", cursor)
            if (open < 0) break
            val close = text.indexOf("**", open + 2)
            if (close < 0) break
            cursor = close + 2
            val content = text.substring(open + 2, close)
            if (content.isBlank()) continue
            if (open > plainStart) parts += IntroductionTextPart(text.substring(plainStart, open))
            parts += IntroductionTextPart(content, bold = true)
            plainStart = cursor
        }
        if (plainStart < text.length) parts += IntroductionTextPart(text.substring(plainStart))
        return parts
    }
}

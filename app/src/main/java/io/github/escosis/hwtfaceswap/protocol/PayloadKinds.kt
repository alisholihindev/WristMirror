package io.github.escosis.hwtfaceswap.protocol

/**
 * 载荷类型只描述“本地 HWT 里能取出什么”，不代表手表端会接纳该内容。
 * 经典表盘取内层根 watchface.bin；Watch 全能模式取内层资源容器原字节；
 * 只有内层同时含 bin 与 watchface/ 资源树时，才额外提供移除 bin 的派生容器。
 */
object PayloadKinds {
    const val BIN = "bin"
    const val CONTAINER = "container"
    const val STRIPPED = "container_no_bin"
    const val NONE = "none"

    @JvmStatic
    fun available(source: HwtSource): List<String> {
        val kinds = mutableListOf<String>()
        if (source.payloadBin()) kinds.add(BIN)
        if (source.payloadContainer()) kinds.add(CONTAINER)
        return kinds
    }

    @JvmStatic
    fun kind(mode: HwtSource.Mode): String = when (mode) {
        HwtSource.Mode.BIN -> BIN
        HwtSource.Mode.CONTAINER -> CONTAINER
        HwtSource.Mode.CONTAINER_NO_BIN -> STRIPPED
        HwtSource.Mode.HWT -> NONE
    }

    @JvmStatic
    fun mode(kind: String): HwtSource.Mode? = when (kind) {
        BIN -> HwtSource.Mode.BIN
        CONTAINER -> HwtSource.Mode.CONTAINER
        STRIPPED -> HwtSource.Mode.CONTAINER_NO_BIN
        else -> null
    }

    @JvmStatic
    fun preferred(kinds: List<String>): String? = when {
        CONTAINER in kinds -> CONTAINER
        BIN in kinds -> BIN
        else -> null
    }

    /** 直装只用内层容器原字节（XML 格式）；BIN 只用于覆盖既有表盘。 */
    @JvmStatic
    fun directInstallKinds(kinds: List<String>): List<String> =
        if (CONTAINER in kinds) listOf(CONTAINER) else emptyList()

    /** 两种命名口径的汇总说明，仅用于兼容旧调用；界面按文件格式使用 formatNote(kinds)。 */
    @JvmStatic
    fun formatNote(): String =
        "Format BIN hanya mendukung pasang langsung (sebelum 6.0.0.32) dan penggantian pada seri WATCH mode hemat daya serta seri GT, FIT, dll., tidak mendukung seri WATCH mode standar; Format XML hanya mendukung pasang langsung pada seri WATCH mode standar; Format Kompatibel mendukung kedua jenis pasang langsung serta penggantian pada yang pertama."

    /** 三种格式各自的用途；措辞固定，避免界面各处以不同口径解释。 */
    @JvmStatic
    fun formatNote(kinds: List<String>): String = when {
        BIN in kinds && (CONTAINER in kinds || STRIPPED in kinds) ->
            "Format Kompatibel mendukung pasang langsung pada seri WATCH mode standar (tidak mendukung penggantian), serta mendukung pasang langsung (sebelum 6.0.0.32) dan penggantian pada seri WATCH mode hemat daya serta seri GT, FIT, dll."
        BIN in kinds ->
            "Format BIN hanya mendukung pasang langsung (sebelum 6.0.0.32) dan penggantian pada seri WATCH mode hemat daya serta seri GT, FIT, dll., tidak mendukung seri WATCH mode standar."
        CONTAINER in kinds || STRIPPED in kinds ->
            "Format XML hanya mendukung pasang langsung pada seri WATCH mode standar, tidak mendukung penggantian, dan tidak mendukung seri atau mode lain."
        else -> "Format tampilan jam yang dapat digunakan tidak dikenali."
    }

    /** 详情与提示共用的三分类：只有 BIN、只有 XML、两者兼有（兼容格式）。 */
    @JvmStatic
    fun displayFormat(kinds: List<String>): String = when {
        BIN in kinds && (CONTAINER in kinds || STRIPPED in kinds) -> "Format Kompatibel"
        BIN in kinds -> "Format BIN"
        CONTAINER in kinds || STRIPPED in kinds -> "Format XML"
        else -> "Format tampilan jam tidak dikenali"
    }

    @JvmStatic
    fun supportedTypes(kinds: List<String>): String {
        val types = mutableListOf<String>()
        if (BIN in kinds) types.add("Format BIN")
        if (CONTAINER in kinds || STRIPPED in kinds) types.add("Format XML")
        return types.joinToString(" / ").ifEmpty { "Resource tampilan jam yang valid tidak dikenali" }
    }

    @JvmStatic
    fun label(kind: String): String = when (kind) {
        BIN -> "Format BIN"
        CONTAINER -> "Format XML"
        STRIPPED -> "Format XML (Turunan)"
        else -> "Tidak ada konten yang dapat ditransfer"
    }

    @JvmStatic
    fun shortLabel(kind: String): String = when (kind) {
        BIN -> "BIN"
        CONTAINER -> "XML"
        STRIPPED -> "XML Turunan"
        else -> "Tidak diketahui"
    }

    @JvmStatic
    fun detail(kind: String): String = when (kind) {
        BIN -> "watchface.bin internal (Format BIN, hanya untuk menimpa tampilan jam yang ada)"
        CONTAINER -> "Byte asli com.huawei.watchface internal (Format XML, termasuk watchface.bin)"
        STRIPPED -> "Payload mode standar yang dikemas ulang setelah menghapus watchface.bin root dari kontainer internal, anggota lain disalin per byte"
        else -> "Tidak ada"
    }

    /** 覆盖既有表盘仍只使用经典 BIN；全能模式载荷没有经过验证的覆盖路径。 */
    @JvmStatic
    fun replacementAllowed(kind: String): Boolean = kind == BIN
}
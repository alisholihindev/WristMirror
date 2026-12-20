package io.github.escosis.hwtfaceswap.ui

import io.github.escosis.hwtfaceswap.ActionPrompt
import io.github.escosis.hwtfaceswap.AppActions
import io.github.escosis.hwtfaceswap.AppUiState
import io.github.escosis.hwtfaceswap.FaceItem
import io.github.escosis.hwtfaceswap.ReplacementDialogInfo
import io.github.escosis.hwtfaceswap.SourceInfo
import io.github.escosis.hwtfaceswap.ThemeMode
import io.github.escosis.hwtfaceswap.UiPolicy
import io.github.escosis.hwtfaceswap.protocol.Core
import io.github.escosis.hwtfaceswap.protocol.PayloadKinds

/** Explicit app theme wins over the system setting; never infer dark mode from color luminance. */
internal fun faceCardIconAlpha(theme: ThemeMode, systemDark: Boolean): Float =
    if (theme == ThemeMode.DARK || (theme == ThemeMode.SYSTEM && systemDark)) 0.7f else 0.9f

/** 逐卡操作只使用原始 ID / 版本观察；显示名称不参与目标身份。 */
internal enum class FaceCardAction(val label: String) {
    REPLACE("Ganti"), ENABLE("Aktifkan"), DELETE("Hapus"),
}

internal enum class FacePageAction { REFRESH, CHOOSE_HWT, CLEAR_IMPORT_CACHE, DIRECT_INSTALL }

/** 本地导航动作：只滚动并提示，不发送任何手表指令，也不进入 FacePageAction 的设备动作路径。 */
internal enum class FacePageGuide { REPLACE_SELECT }

internal data class FaceCardDisabledReason(val key: String, val message: String)

/** 只冻结实际影响入口资格的界面上下文，不把名称回显或进度文本当作目标。 */
internal data class FaceCardGuardFrame(
    val epoch: Long,
    val deviceAddress: String,
    val introductionPending: Boolean,
    val connected: Boolean,
    val connecting: Boolean,
    val listReady: Boolean,
    val listComplete: Boolean,
    val listRefreshing: Boolean,
    val quarantine: Boolean,
    val pickingHwt: Boolean,
    val operationActive: Boolean,
    val replacementDialog: ReplacementDialogInfo?,
    val activationDialog: ReplacementDialogInfo?,
    val deletionDialog: ReplacementDialogInfo?,
    val prompt: ActionPrompt?,
    val needsPin: Boolean,
    val unpairWorking: Boolean,
    val unpairing: Boolean,
    val unpairAddress: String?,
    val unpairToken: Long,
) {
    companion object {
        fun capture(state: AppUiState) = FaceCardGuardFrame(
            state.connectionEpoch, state.deviceAddress, state.introductionPending,
            state.connected, state.connecting, state.listReady, state.listComplete, state.listRefreshing,
            state.quarantine, state.pickingHwt, state.operation.active,
            state.replacementDialog, state.activationDialog, state.deletionDialog,
            state.prompt, state.needsPin, state.unpairWorking, state.unpairing,
            state.unpairAddress, state.unpairToken,
        )
    }
}

internal data class FaceCardActionFrame(
    val action: FaceCardAction,
    val face: FaceItem,
    val epoch: Long,
    val guard: FaceCardGuardFrame,
    val source: SourceInfo?,
    val renderedRowWasUnique: Boolean,
    val disabledReason: FaceCardDisabledReason?,
) {
    val enabled: Boolean get() = disabledReason == null && renderedRowWasUnique
}

internal data class FacePageActionFrame(
    val action: FacePageAction,
    val guard: FaceCardGuardFrame,
    val source: SourceInfo?,
    val disabledReason: FaceCardDisabledReason?,
) {
    val enabled: Boolean get() = disabledReason == null
}

/** 实际窗口/布局由 Compose 桥接提供；任何缺失项均拒绝动作和禁用提示。 */
internal data class FaceCardInteractionGuard(
    val ownerAlive: Boolean = false,
    val frameCurrent: Boolean = false,
    val actionsCurrent: Boolean = false,
    val contextCurrent: Boolean = false,
    val lifecycleOwnerCurrent: Boolean = false,
    val windowOwnerCurrent: Boolean = false,
    val resumed: Boolean = false,
    val windowFocused: Boolean = false,
    val attached: Boolean = false,
    val visibleBounds: Boolean = false,
    val intentCurrent: Boolean = false,
) {
    val allowsInteraction: Boolean get() = ownerAlive && frameCurrent && actionsCurrent &&
        contextCurrent && lifecycleOwnerCurrent && windowOwnerCurrent && resumed &&
        windowFocused && attached && visibleBounds && intentCurrent
}

/** 真实 UI 使用的纯入口策略。既不查询手表，也不推定协议、许可或安装结果。 */
internal object FaceCardPolicy {
    private val introduction = FaceCardDisabledReason("introduction", "Baca dan konfirmasi panduan penggunaan terlebih dahulu")
    private val unpair = FaceCardDisabledReason("unpair", "Pelepasan pemasangan sedang diproses, harap tunggu")
    private val busy = FaceCardDisabledReason("busy", "Operasi sedang berlangsung, harap pertahankan koneksi dan tunggu.")
    private val disconnected = FaceCardDisabledReason("disconnected", "Buka halaman Perangkat untuk menghubungkan jam tangan terlebih dahulu")
    private val quarantined = FaceCardDisabledReason("quarantine", "Hubungkan ulang lalu segarkan daftar tampilan jam")
    private val refreshing = FaceCardDisabledReason("refreshing", "Sedang menyegarkan daftar tampilan jam, harap tunggu")
    private val expired = FaceCardDisabledReason("expired", "Segarkan daftar tampilan jam")
    private val sourceRequired = FaceCardDisabledReason("source", "Pilih file HWT terlebih dahulu")
    private val alreadyCurrent = FaceCardDisabledReason("current", "Tampilan jam ini sedang digunakan, tidak perlu diaktifkan lagi")

    /** 启用、删除和替换分别核对资格；显式空版本不是可用于替换的版本基线。 */
    fun reason(state: AppUiState, face: FaceItem, action: FaceCardAction): FaceCardDisabledReason? {
        commonReason(state)?.let { return it }
        if (!rowCurrent(face, state.connectionEpoch, state)) return expired
        when (action) {
            FaceCardAction.ENABLE -> {
                if (!face.activatable) return FaceCardDisabledReason("activation_unsupported", "Tipe atau informasi resource tampilan jam ini tidak mendukung pengaktifan, segarkan lalu coba lagi")
                if (face.current) return alreadyCurrent
            }
            FaceCardAction.REPLACE, FaceCardAction.DELETE -> {
                if (action == FaceCardAction.REPLACE && face.version.isEmpty()) {
                    return FaceCardDisabledReason("version_missing", "Jam tangan tidak menyediakan versi asli, sementara tidak dapat diganti. Jika versi terbaca setelah disegarkan, silakan coba lagi.")
                }
                if (!(if (action == FaceCardAction.DELETE) face.deletable else face.selectable)) return overwriteReason(face, action)
                if (action == FaceCardAction.REPLACE && state.source == null) return sourceRequired
                if (action == FaceCardAction.REPLACE && state.source?.replacementAvailable == false)
                    return FaceCardDisabledReason(
                        "bin_missing",
                        if (state.source.payloadKinds.any { it == PayloadKinds.CONTAINER || it == PayloadKinds.STRIPPED })
                            "Format XML hanya mendukung pasang langsung pada seri WATCH mode standar, tidak mendukung penggantian"
                        else "Tidak ditemukan konten tampilan jam yang dapat ditransfer pada HWT ini",
                    )
            }
        }
        return null
    }

    fun capture(state: AppUiState, face: FaceItem, epoch: Long, action: FaceCardAction): FaceCardActionFrame {
        val unique = rowCurrent(face, epoch, state)
        return FaceCardActionFrame(
            action, face, epoch, FaceCardGuardFrame.capture(state),
            if (action == FaceCardAction.REPLACE) state.source else null,
            unique, if (unique) reason(state, face, action) else expired,
        )
    }

    /** 两个状态都必须含唯一的同一观察；仅换名称不改变 ID / 版本或操作资格。 */
    fun rowCurrent(rendered: FaceItem, epoch: Long, latest: AppUiState): Boolean {
        if (latest.connectionEpoch != epoch) return false
        val actual = latest.faces.singleOrNull { it.id == rendered.id } ?: return false
        return sameObservation(rendered, actual)
    }

    fun sameObservation(rendered: FaceItem, actual: FaceItem): Boolean =
        rendered.id == actual.id && rendered.version == actual.version &&
            rendered.rawType == actual.rawType && rendered.expandType == actual.expandType &&
            rendered.current == actual.current && rendered.selectable == actual.selectable &&
            rendered.activatable == actual.activatable && rendered.deletable == actual.deletable && rendered.kind == actual.kind

    fun current(frame: FaceCardActionFrame, latest: AppUiState): Boolean =
        frame.renderedRowWasUnique && frame.guard == FaceCardGuardFrame.capture(latest) &&
            rowCurrent(frame.face, frame.epoch, latest) &&
            (frame.action != FaceCardAction.REPLACE || frame.source == latest.source) &&
            frame.disabledReason == reason(latest, frame.face, frame.action)

    /** enabled 回调只允许原本可用的帧，不用最新资格把旧 disabled 帧提升为真实动作。 */
    fun invokeEnabled(
        frame: FaceCardActionFrame,
        latest: AppUiState,
        renderedActions: AppActions,
        latestActions: AppActions,
        interaction: FaceCardInteractionGuard,
    ): Boolean {
        if (!frame.enabled || renderedActions !== latestActions || !interaction.allowsInteraction || !current(frame, latest)) return false
        when (frame.action) {
            FaceCardAction.REPLACE -> renderedActions.requestReplacement(frame.face, frame.epoch)
            FaceCardAction.ENABLE -> renderedActions.requestActivation(frame.face, frame.epoch)
            FaceCardAction.DELETE -> renderedActions.requestDeletion(frame.face, frame.epoch)
        }
        return true
    }

    /** 禁用 tap 只能解释当前仍匹配的原渲染原因，绝不调用动作、自动刷新或重定向到别的卡。 */
    fun invokeDisabledHint(
        frame: FaceCardActionFrame,
        latest: AppUiState,
        renderedActions: AppActions,
        latestActions: AppActions,
        interaction: FaceCardInteractionGuard,
        hint: (String) -> Unit,
    ): Boolean {
        val reason = frame.disabledReason ?: return false
        if (frame.enabled || renderedActions !== latestActions || !interaction.allowsInteraction || !current(frame, latest)) return false
        hint(reason.message)
        return true
    }

    fun capturePageAction(state: AppUiState, action: FacePageAction) = FacePageActionFrame(
        action, FaceCardGuardFrame.capture(state), state.source, pageReason(state, action),
    )

    fun pageCurrent(frame: FacePageActionFrame, latest: AppUiState): Boolean =
        frame.guard == FaceCardGuardFrame.capture(latest) && frame.source == latest.source &&
            frame.disabledReason == pageReason(latest, frame.action)

    fun invokePageEnabled(
        frame: FacePageActionFrame,
        latest: AppUiState,
        renderedActions: AppActions,
        latestActions: AppActions,
        interaction: FaceCardInteractionGuard,
        pickHwt: () -> Unit,
    ): Boolean {
        if (!frame.enabled || renderedActions !== latestActions || !interaction.allowsInteraction || !pageCurrent(frame, latest)) return false
        when (frame.action) {
            FacePageAction.REFRESH -> renderedActions.refreshFaces()
            FacePageAction.CHOOSE_HWT -> pickHwt()
            FacePageAction.CLEAR_IMPORT_CACHE -> renderedActions.clearCache()
            FacePageAction.DIRECT_INSTALL -> renderedActions.requestDirectInstall()
        }
        return true
    }

    fun invokePageDisabledHint(
        frame: FacePageActionFrame,
        latest: AppUiState,
        renderedActions: AppActions,
        latestActions: AppActions,
        interaction: FaceCardInteractionGuard,
        hint: (String) -> Unit,
    ): Boolean {
        val reason = frame.disabledReason ?: return false
        if (frame.enabled || renderedActions !== latestActions || !interaction.allowsInteraction || !pageCurrent(frame, latest)) return false
        hint(reason.message)
        return true
    }

    private fun modalReason(state: AppUiState): FaceCardDisabledReason? = when {
        state.introductionPending -> introduction
        state.unpairWorking || UiPolicy.isUnpairTarget(state, state.deviceAddress) -> unpair
        state.operation.active || state.operationDialog != null || state.pickingHwt ||
            state.connecting || state.prompt != null || state.needsPin -> busy
        else -> null
    }

    private fun commonReason(state: AppUiState): FaceCardDisabledReason? = modalReason(state) ?: when {
        !state.connected -> disconnected
        state.quarantine -> quarantined
        state.listRefreshing -> refreshing
        !state.listReady -> expired
        else -> null
    }

    private fun pageReason(state: AppUiState, action: FacePageAction): FaceCardDisabledReason? =
        modalReason(state) ?: if (action == FacePageAction.DIRECT_INSTALL) {
            commonReason(state) ?: when {
                state.source == null -> sourceRequired
                state.source.payloadKind !in state.source.payloadKinds || PayloadKinds.mode(state.source.payloadKind) == null || state.source.payloadBytes <= 0 ->
                    FaceCardDisabledReason("bin_missing", "Tidak ditemukan konten tampilan jam yang dapat ditransfer pada HWT ini")
                state.source.payloadBytes > Core.MAX_MEMBER -> FaceCardDisabledReason("direct_size", "Konten tampilan jam melebihi batas ukuran pasang langsung")
                else -> null
            }
        } else if (action == FacePageAction.REFRESH) when {
            !state.connected -> disconnected
            state.quarantine -> quarantined
            state.listRefreshing -> refreshing
            else -> null
        } else null

    private fun overwriteReason(face: FaceItem, action: FaceCardAction): FaceCardDisabledReason {
        val label = action.label
        val special = face.kind in setOf("Stiker Interaktif", "Tampilan Jam Galeri", "Tampilan Jam Video", "Tampilan Jam Kaleidoskop", "Tampilan Jam Wearable")
        return if (special) FaceCardDisabledReason(
            "special_${action.name}",
            if (face.activatable) "${face.kind} hanya mendukung pengaktifan, tidak mendukung $label"
            else "${face.kind} tidak mendukung $label; pengaktifan juga memerlukan informasi resource terpasang yang valid",
        ) else FaceCardDisabledReason("overwrite_${action.name}", "Tipe tampilan jam ini tidak mendukung $label, hanya berlaku untuk tampilan jam biasa yang memenuhi syarat")
    }
}

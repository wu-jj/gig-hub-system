package com.scxd.gig.app.ui.common

/**
 * 状态到语义色的映射。
 *
 * 调试、维修、采购三套状态里有重名（如 WAIT_ACCEPT、SUCCESS），语义一致时共用一档颜色；
 * 未收录的按中性色展示，不猜语义。
 */
object StatusTone {

    private val MAP: Map<String, Tone> = mapOf(
        // 调试线
        "PENDING_PREP" to Tone.NEUTRAL,
        "WAIT_ACCEPT" to Tone.WARNING,
        "DEBUGGING" to Tone.INFO,
        "WAIT_INSPECT" to Tone.WARNING,
        "REWORKING" to Tone.DANGER,
        "QUALIFIED" to Tone.SUCCESS,
        "VOIDED" to Tone.NEUTRAL,
        // 维修线
        "ACCEPTED" to Tone.INFO,
        "WAIT_COORDINATION" to Tone.WARNING,
        "WAIT_HANDOVER" to Tone.WARNING,
        "REPAIRING" to Tone.INFO,
        "PURCHASING" to Tone.WARNING,
        "WAIT_CONFIRM" to Tone.WARNING,
        "SUCCESS" to Tone.SUCCESS,
        // 采购支线
        "PENDING_APPROVAL" to Tone.WARNING,
        "APPROVED" to Tone.INFO,
        "REJECTED" to Tone.DANGER,
        "PROCURING" to Tone.INFO,
        "ARRIVED" to Tone.INFO,
        "RECEIVED" to Tone.SUCCESS,
        // 待办
        "PENDING" to Tone.WARNING,
        "DONE" to Tone.SUCCESS,
        "INVALID" to Tone.NEUTRAL
    )

    fun of(status: String?): Tone = MAP[status] ?: Tone.NEUTRAL
}

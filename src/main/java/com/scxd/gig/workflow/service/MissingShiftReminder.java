package com.scxd.gig.workflow.service;

/** 本次派工登记的缺班提醒。仅传任务编号和单号，办理时重新核实派工和接收人。 */
record MissingShiftReminder(Long taskId, String repairNo) {
}

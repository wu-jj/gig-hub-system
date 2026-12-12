package com.scxd.gig.workflow.command;

import com.scxd.gig.workflow.dto.ShiftDTO;
import jakarta.validation.Valid;
import jakarta.validation.constraints.NotEmpty;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;

import java.util.List;

/** 一次维护同一车间的多个班次，任一冲突则整批回滚。 */
public record BatchShiftCommand(@NotEmpty @Size(max = 1000) List<@NotNull @Valid ShiftDTO> items) {
}

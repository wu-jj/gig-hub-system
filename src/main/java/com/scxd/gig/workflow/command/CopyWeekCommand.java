package com.scxd.gig.workflow.command;

import jakarta.validation.constraints.NotNull;
import java.time.LocalDate;

/** 复制上一周排班，weekStart 指目标周周一。 */
public record CopyWeekCommand(@NotNull Long workshopId, @NotNull LocalDate weekStart) {
}

package com.scxd.gig.purchase.dto;

import io.swagger.v3.oas.annotations.media.Schema;

import java.util.List;

/**
 * 采购列表人员筛选项。按角色和车间限定候选范围，不受列表分页或临时筛选条件影响。
 *
 * @param requesters 申请维修员
 * @param approvers  实际作出审批决定的人员
 */
@Schema(description = "采购列表人员筛选项")
public record PurchasePeopleDTO(List<PurchasePersonDTO> requesters, List<PurchasePersonDTO> approvers) {
}

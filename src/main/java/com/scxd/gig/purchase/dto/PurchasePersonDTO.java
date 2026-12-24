package com.scxd.gig.purchase.dto;

import io.swagger.v3.oas.annotations.media.Schema;

/**
 * 采购查询的人员选项。按账号标识筛选，同名人员互不影响。
 *
 * @param id       经办账号标识
 * @param snapshot 可查采购记录中的人员快照，保留已调岗或停用的历史经办人
 */
@Schema(description = "采购经办人选项")
public record PurchasePersonDTO(Long id, String snapshot) {
}

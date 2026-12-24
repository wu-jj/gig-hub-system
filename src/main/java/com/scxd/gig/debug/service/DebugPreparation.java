package com.scxd.gig.debug.service;

import com.fasterxml.jackson.core.JsonProcessingException;
import com.scxd.gig.debug.dto.DebugPrepRecordDTO;
import com.scxd.gig.debug.entity.DebugPrepRecord;
import com.scxd.gig.debug.enums.PreparationStatus;
import com.scxd.gig.exception.ServiceException;
import com.scxd.gig.util.JsonUtil;
import org.springframework.util.StringUtils;

import java.util.LinkedHashSet;
import java.util.List;
import java.util.Set;

/**
 * 调试派发的准备确认。新单直接派发、待准备补齐和现场反馈重派使用同一份清单。
 * 暂存的已备项目与现场反馈的缺项含义相反，两者都不能直接替代派发确认。
 */
final class DebugPreparation {

    private static final List<String> REQUIRED = List.of("机台清扫", "机台可作业", "刀具", "夹具");

    private static final String OTHER = "其他物品";

    private DebugPreparation() {
    }

    /** 待准备快照单独记录正向选择，含逗号的自定义项目也能无损回显。 */
    record Progress(List<String> preparedItems) {

        String encode() {
            String value = JsonUtil.writeAsString(this);
            if (value.length() > 500) {
                throw new ServiceException("已准备项目过长，请精简自定义项目后再保存");
            }
            return value;
        }

        String display() {
            return preparedItems.isEmpty() ? "暂无" : String.join("、", preparedItems);
        }
    }

    /** 不根据旧缺项推测当时勾选了什么，尤其不能倒推其他物品和自定义项目。 */
    static DebugPrepRecordDTO toDTO(DebugPrepRecord record) {
        String items = record.getItems();
        if (record.getResult() == PreparationStatus.UNFINISHED && items != null && items.startsWith("{\"preparedItems\":[")) {
            try {
                Progress progress = JsonUtil.readType(items, Progress.class);
                // 旧版 App 的 items 仍按缺项展示，只返回尚未勾选的必备项。
                List<String> missing = REQUIRED.stream().filter(item -> !progress.preparedItems().contains(item)).toList();
                return DebugPrepRecordDTO.of(record, String.join(",", missing), progress.preparedItems());
            } catch (JsonProcessingException ignored) {
                // 早期允许任意自定义文本。即便前缀相同，也要保留无法解析的原记录。
            }
        }
        return DebugPrepRecordDTO.of(record, items, null);
    }

    /** 按准备单的显示顺序记录实际勾选项，其他物品未勾选时不写入。 */
    static String confirmed(boolean otherItemsReady) {
        return String.join(",", REQUIRED) + (otherItemsReady ? "," + OTHER : "");
    }

    /** 兼容原管理端的两项旧名称，逐项判断，重复勾选或选填项不能代替必备条件。 */
    static String confirmed(List<String> items) {
        Set<String> checked = new LinkedHashSet<>();
        if (items != null) {
            for (String item : items) {
                if (!StringUtils.hasText(item)) {
                    continue;
                }
                String name = switch (item.strip()) {
                    case "机台可作业条件" -> "机台可作业";
                    case "其他调试物品" -> OTHER;
                    default -> item.strip();
                };
                if (!REQUIRED.contains(name) && !OTHER.equals(name)) {
                    throw new ServiceException("准备项目无效，请按清单逐项确认");
                }
                checked.add(name);
            }
        }
        List<String> missing = REQUIRED.stream().filter(item -> !checked.contains(item)).toList();
        if (!missing.isEmpty()) {
            throw new ServiceException("请确认以下必备项目：" + String.join("、", missing));
        }
        return confirmed(checked.contains(OTHER));
    }
}

package com.scxd.gig.debug.service;

import com.scxd.gig.exception.ServiceException;
import org.springframework.util.StringUtils;

import java.util.LinkedHashSet;
import java.util.List;
import java.util.Set;

/**
 * 调试派发的准备确认。新单直接派发、待准备补齐和现场反馈重派使用同一份清单。
 * 保存待准备和现场反馈填的是缺项，不适用完成条件。
 */
final class DebugPreparation {

    private static final List<String> REQUIRED = List.of("机台清扫", "机台可作业", "刀具", "夹具");

    private static final String OTHER = "其他物品";

    private DebugPreparation() {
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

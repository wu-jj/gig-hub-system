package com.scxd.gig.repair.enums;

import com.scxd.gig.exception.ServiceException;

/**
 * 维修派工分配方式。
 * 与调试线分配方式语义一致：指定与随机使用同一合法候选集，
 * 随机为一次抽取一人，重复请求返回同一被派人。维修线独立维护，避免跨业务模块依赖。
 */
public enum AssignType {

    /**
     * 指定：由主任明确选择被派维修员
     */
    DESIGNATED,

    /**
     * 随机：从本车间合法候选集中一次抽取一人
     */
    RANDOM;

    public static AssignType of(String value) {
        if (value == null || value.isBlank()) {
            throw new ServiceException("分配方式不能为空");
        }
        String normalized = value.trim();
        for (AssignType type : values()) {
            if (type.name().equalsIgnoreCase(normalized)) {
                return type;
            }
        }
        throw new ServiceException(String.format("未知的分配方式【%s】", value));
    }
}

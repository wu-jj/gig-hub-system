package com.scxd.gig.workflow.entity;

import jakarta.persistence.AttributeConverter;
import jakarta.persistence.Converter;

import java.time.LocalDate;

/**
 * 排班日期是业务日历上的开班日，没有时区。
 * 以 ISO 日期文本绑定 MySQL DATE，避免驱动将本地零点转为 UTC 后退至前一天。
 * 班次的实际起止时刻、提醒时刻仍沿用工单现有的时间映射。
 */
@Converter
public class ShiftDateConverter implements AttributeConverter<LocalDate, String> {

    @Override
    public String convertToDatabaseColumn(LocalDate date) {
        return date == null ? null : date.toString();
    }

    @Override
    public LocalDate convertToEntityAttribute(String value) {
        return value == null ? null : LocalDate.parse(value);
    }
}

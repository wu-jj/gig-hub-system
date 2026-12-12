package com.scxd.gig.application.request;

import com.fasterxml.jackson.databind.util.StdConverter;

import java.math.BigDecimal;

/** 对显式标注的标识和版本执行精确转换，避免截断小数后误选车间或绕过版本检查。 */
public final class ExactLongConverter extends StdConverter<BigDecimal, Long> {
    @Override
    public Long convert(BigDecimal value) {
        return value.longValueExact();
    }
}

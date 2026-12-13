package com.scxd.gig.application.request;

import com.fasterxml.jackson.databind.util.StdConverter;

import java.math.BigDecimal;

/** 精确读取整数参数，拒绝将小数页码静默截断到上一页。 */
public final class ExactIntegerConverter extends StdConverter<BigDecimal, Integer> {
    @Override
    public Integer convert(BigDecimal value) {
        return value.intValueExact();
    }
}

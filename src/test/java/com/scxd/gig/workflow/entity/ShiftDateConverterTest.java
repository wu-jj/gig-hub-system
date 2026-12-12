package com.scxd.gig.workflow.entity;

import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

import java.time.LocalDate;

import static org.junit.jupiter.api.Assertions.assertEquals;

/** 起班日只绑定日历日期。年末、闰日与夜班不做零点时区换算。 */
class ShiftDateConverterTest {

    @ParameterizedTest
    @ValueSource(strings = {"2026-12-13", "2027-01-01", "2028-02-29"})
    void 保留起班日期及查询边界(String expected) {
        ShiftDateConverter converter = new ShiftDateConverter();
        LocalDate day = LocalDate.parse(expected);
        assertEquals(expected, converter.convertToDatabaseColumn(day));
        assertEquals(day, converter.convertToEntityAttribute(expected));
    }
}

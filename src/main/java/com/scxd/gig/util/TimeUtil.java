package com.scxd.gig.util;

import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.ZoneId;
import java.time.format.DateTimeFormatter;

/**
 * 业务时间工具。
 * 业务展示与日历统计统一使用 Asia/Hong_Kong，日起点为本地 00:00。
 */
public class TimeUtil {

    public static final ZoneId ZONE = ZoneId.of("Asia/Hong_Kong");

    public static final DateTimeFormatter DATE = DateTimeFormatter.ofPattern("yyyyMMdd");

    private TimeUtil() {
    }

    public static LocalDateTime now() {
        return LocalDateTime.now(ZONE);
    }

    public static LocalDate today() {
        return LocalDate.now(ZONE);
    }

    public static String todayText() {
        return today().format(DATE);
    }
}

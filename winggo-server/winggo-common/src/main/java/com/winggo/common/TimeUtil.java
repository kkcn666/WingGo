package com.winggo.common;

import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.ZoneId;
import java.time.format.DateTimeFormatter;
import java.time.format.DateTimeParseException;

/**
 * 时间工具：全系统统一使用 Asia/Shanghai 业务时区。
 */
public final class TimeUtil {

    /** 业务时区：Asia/Shanghai。 */
    public static final ZoneId ZONE = ZoneId.of("Asia/Shanghai");

    /** 日期时间格式 yyyy-MM-dd HH:mm:ss。 */
    public static final DateTimeFormatter DATE_TIME = DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm:ss");

    /** 纯日期格式 yyyy-MM-dd。 */
    public static final DateTimeFormatter DATE = DateTimeFormatter.ofPattern("yyyy-MM-dd");

    private TimeUtil() {
    }

    /**
     * 当前业务时间（上海时区，精确到秒）。
     *
     * @return 当前 LocalDateTime
     */
    public static LocalDateTime now() {
        return LocalDateTime.now(ZONE).withNano(0);
    }

    /**
     * 当前业务日期（上海时区）。
     *
     * @return 今日
     */
    public static LocalDate today() {
        return LocalDate.now(ZONE);
    }

    /**
     * 格式化为 yyyy-MM-dd HH:mm:ss。
     *
     * @param time 时间
     * @return 字符串，null 安全
     */
    public static String format(LocalDateTime time) {
        return time == null ? null : time.format(DATE_TIME);
    }

    /**
     * 格式化为 yyyy-MM-dd。
     *
     * @param date 日期
     * @return 字符串，null 安全
     */
    public static String formatDate(LocalDate date) {
        return date == null ? null : date.format(DATE);
    }

    /**
     * 解析 yyyy-MM-dd 日期；非法格式抛出 {@link IllegalArgumentException}。
     *
     * @param text 日期文本
     * @return 日期
     */
    public static LocalDate parseDate(String text) {
        try {
            return LocalDate.parse(text, DATE);
        } catch (DateTimeParseException e) {
            throw new IllegalArgumentException("日期格式应为 yyyy-MM-dd：" + text);
        }
    }
}

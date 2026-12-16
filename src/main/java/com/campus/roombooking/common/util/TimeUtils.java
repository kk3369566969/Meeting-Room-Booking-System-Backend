package com.campus.roombooking.common.util;

import java.time.Instant;
import java.time.LocalDate;
import java.time.LocalTime;
import java.time.ZoneOffset;
import java.time.format.DateTimeParseException;

/**
 * 北京时间工具。
 *
 * <p>库里同时存「可读日期/时间」（date_value、start_time）与「权威时间戳」（start_at、end_at）。
 * 所有换算固定按东八区进行，不跟随服务器默认时区，避免部署到 UTC 机器后整体错位一天。</p>
 */
public final class TimeUtils {

    /** 东八区。 */
    public static final ZoneOffset BEIJING = ZoneOffset.ofHours(8);
    /** 一天的毫秒数。 */
    public static final long DAY_MILLIS = 86_400_000L;
    /** 自动审核批次间隔：15 分钟。 */
    public static final long BATCH_MILLIS = 15 * 60_000L;

    private TimeUtils() {
    }

    /** 当前时间戳（毫秒），统一走这里方便将来替换成可控时钟。 */
    public static long now() {
        return System.currentTimeMillis();
    }

    /** 时间戳 → yyyy-MM-dd（北京时间）。 */
    public static String dateOf(long timestamp) {
        return Instant.ofEpochMilli(timestamp).atOffset(BEIJING).toLocalDate().toString();
    }

    /** 时间戳 → HH:mm（北京时间）。 */
    public static String clockOf(long timestamp) {
        LocalTime time = Instant.ofEpochMilli(timestamp).atOffset(BEIJING).toLocalTime();
        return String.format("%02d:%02d", time.getHour(), time.getMinute());
    }

    /** yyyy-MM-dd 当天 00:00（北京时间）的时间戳。 */
    public static long dayStartMillis(String date) {
        return LocalDate.parse(date).atStartOfDay().toInstant(BEIJING).toEpochMilli();
    }

    /** yyyy-MM-dd + HH:mm → 时间戳（北京时间）。 */
    public static long at(String date, String clock) {
        return LocalDate.parse(date)
                .atTime(Integer.parseInt(clock.substring(0, 2)), Integer.parseInt(clock.substring(3)))
                .toInstant(BEIJING)
                .toEpochMilli();
    }

    /** 所在 15 分钟批次的起点（向下取整到 :00/:15/:30/:45，北京时间）。 */
    public static long floorBatchAt(long timestamp) {
        return timestamp - Math.floorMod(timestamp, BATCH_MILLIS);
    }

    /** 严格晚于给定时刻的下一个批次起点。 */
    public static long nextBatchAt(long timestamp) {
        return floorBatchAt(timestamp) + BATCH_MILLIS;
    }

    /** 批次号：b + 北京时间 yyyyMMddHHmm，如 b202612161430。 */
    public static String batchIdOf(long batchAt) {
        java.time.OffsetDateTime t = Instant.ofEpochMilli(batchAt).atOffset(BEIJING);
        return String.format("b%04d%02d%02d%02d%02d",
                t.getYear(), t.getMonthValue(), t.getDayOfMonth(), t.getHour(), t.getMinute());
    }

    /** 批次号解析回批次时刻（毫秒）。 */
    public static long parseBatchId(String batchId) {
        String v = batchId.startsWith("b") ? batchId.substring(1) : batchId;
        return java.time.LocalDateTime.of(
                Integer.parseInt(v.substring(0, 4)), Integer.parseInt(v.substring(4, 6)),
                Integer.parseInt(v.substring(6, 8)), Integer.parseInt(v.substring(8, 10)),
                Integer.parseInt(v.substring(10, 12))).toInstant(BEIJING).toEpochMilli();
    }

    /** 严格校验 yyyy-MM-dd 且日期真实存在（如 2026-02-30 不通过）。 */
    public static boolean isValidDate(String value) {
        if (value == null || !value.matches("\\d{4}-\\d{2}-\\d{2}")) {
            return false;
        }
        try {
            LocalDate.parse(value);
            return true;
        } catch (DateTimeParseException e) {
            return false;
        }
    }
}

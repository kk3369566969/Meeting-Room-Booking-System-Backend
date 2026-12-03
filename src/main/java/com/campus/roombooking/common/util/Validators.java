package com.campus.roombooking.common.util;

import com.campus.roombooking.common.exception.BizException;

import java.util.Base64;
import java.util.regex.Pattern;

/**
 * 入参校验。
 *
 * <p>校验与业务规则集中在这里，controller 只负责取参数，service 只负责编排，
 * 报错信息统一为面向用户的中文，不出现字段名、SQL、堆栈。</p>
 */
public final class Validators {

    private static final Pattern PHONE = Pattern.compile("^1[3-9]\\d{9}$");
    private static final Pattern CLOCK = Pattern.compile("^([01]\\d|2[0-3]):[0-5]\\d$");
    private static final Pattern AVATAR_DATA_URL =
            Pattern.compile("^data:image/(png|jpeg);base64,([A-Za-z0-9+/]+={0,2})$");
    private static final Pattern PHOTO_DATA_URL =
            Pattern.compile("^data:image/(png|jpeg|webp);base64,([A-Za-z0-9+/]+={0,2})$");

    private static final byte[] PNG_MAGIC = {(byte) 0x89, 'P', 'N', 'G', 0x0D, 0x0A, 0x1A, 0x0A};
    private static final int AVATAR_MAX_BYTES = 64 * 1024;
    private static final int PHOTO_MAX_BYTES = 600 * 1024;

    private Validators() {
    }

    /* ---------------- 文本 ---------------- */

    /** 必填文本，长度在 [min, max]（按 trim 后字数计）。 */
    public static String text(String value, String name, int max, int min) {
        String trimmed = value == null ? null : value.trim();
        if (trimmed == null || trimmed.length() < min || trimmed.length() > max) {
            throw BizException.validation(name + "长度应为 " + min + "—" + max + " 字");
        }
        return trimmed;
    }

    /** 必填文本，长度在 [1, max]。 */
    public static String text(String value, String name, int max) {
        return text(value, name, max, 1);
    }

    /** 可空文本：null / 空白一律归一成空串。 */
    public static String optionalText(String value, String name, int max) {
        if (value == null || value.trim().isEmpty()) {
            return "";
        }
        return text(value, name, max, 1);
    }

    /** 手机号：只做中国大陆 11 位格式校验。 */
    public static String phone(String value) {
        if (value == null || !PHONE.matcher(value).matches()) {
            throw BizException.validation("请输入中国大陆 11 位手机号（仅格式校验）");
        }
        return value;
    }

    /* ---------------- 日期 / 时间 ---------------- */

    public static String date(String value) {
        if (!TimeUtils.isValidDate(value)) {
            throw BizException.validation(value == null || !value.matches("\\d{4}-\\d{2}-\\d{2}")
                    ? "日期格式应为 YYYY-MM-DD" : "日期不存在");
        }
        return value;
    }

    /** HH:mm → 当天分钟数。 */
    public static int minutes(String value) {
        if (value == null || !CLOCK.matcher(value).matches()) {
            throw BizException.validation("时间须精确到分钟，格式 HH:mm");
        }
        return Integer.parseInt(value.substring(0, 2)) * 60 + Integer.parseInt(value.substring(3));
    }

    /* ---------------- 头像 / 图片 ---------------- */

    /**
     * 头像：只接受 PNG / JPG 的 base64 数据地址，解码后 ≤64KB，并校验文件头与格式一致。
     */
    public static String avatar(String value) {
        if (value == null || value.length() > 24 + (AVATAR_MAX_BYTES / 3 + 1) * 4) {
            throw BizException.avatarSize("头像不能超过64KB，请选择较小的图片");
        }
        var matcher = AVATAR_DATA_URL.matcher(value);
        if (!matcher.matches()) {
            throw BizException.validation("请选择PNG或JPG格式的头像");
        }
        byte[] bytes = decode(matcher.group(2), "头像图片格式无效，请重新选择");
        if (bytes.length > AVATAR_MAX_BYTES) {
            throw BizException.avatarSize("头像不能超过64KB，请选择较小的图片");
        }
        boolean valid = "png".equals(matcher.group(1))
                ? startsWith(bytes, PNG_MAGIC)
                : bytes.length >= 3 && (bytes[0] & 0xFF) == 0xFF && (bytes[1] & 0xFF) == 0xD8 && (bytes[2] & 0xFF) == 0xFF;
        if (!valid || !canonical(bytes, matcher.group(2))) {
            throw BizException.validation("头像图片格式无效，请重新选择");
        }
        return value;
    }

    /**
     * 会议室图片：允许内置/外链路径（≤500字），或小程序选图后提交的 data:image 数据地址（解码后 ≤600KB）。
     */
    public static String roomPhoto(String value) {
        if (value == null) {
            return "";
        }
        String raw = value.trim();
        if (raw.isEmpty()) {
            return "";
        }
        if (!raw.startsWith("data:")) {
            if (raw.length() > 500) {
                throw BizException.validation("图片地址长度应为 1—500 字");
            }
            return raw;
        }
        var matcher = PHOTO_DATA_URL.matcher(raw);
        if (!matcher.matches()) {
            throw BizException.validation("图片须为 JPG、PNG 或 WebP 格式，请重新选择本地图片");
        }
        byte[] bytes = decode(matcher.group(2), "图片内容为空，请重新选择本地图片");
        if (bytes.length == 0) {
            throw BizException.validation("图片内容为空，请重新选择本地图片");
        }
        if (bytes.length > PHOTO_MAX_BYTES) {
            throw BizException.photoSize("图片不能超过600KB，请选择更小的图片");
        }
        boolean valid = switch (matcher.group(1)) {
            case "png" -> startsWith(bytes, PNG_MAGIC);
            case "jpeg" -> bytes.length >= 3 && (bytes[0] & 0xFF) == 0xFF && (bytes[1] & 0xFF) == 0xD8 && (bytes[2] & 0xFF) == 0xFF;
            default -> bytes.length >= 12
                    && "RIFF".equals(new String(bytes, 0, 4, java.nio.charset.StandardCharsets.US_ASCII))
                    && "WEBP".equals(new String(bytes, 8, 4, java.nio.charset.StandardCharsets.US_ASCII));
        };
        if (!valid || !canonical(bytes, matcher.group(2))) {
            throw BizException.validation("图片内容与格式不符，请重新选择本地图片");
        }
        return raw;
    }

    /* ---------------- 数值 ---------------- */

    /** 会议室容量：1—10000 的整数。 */
    public static int roomCapacity(Integer value) {
        if (value == null || value <= 0 || value > 10_000) {
            throw BizException.validation("会议室容量须为1—10000之间的整数");
        }
        return value;
    }

    /* ---------------- 内部 ---------------- */

    private static byte[] decode(String base64, String message) {
        try {
            return Base64.getDecoder().decode(base64);
        } catch (IllegalArgumentException e) {
            throw BizException.validation(message);
        }
    }

    private static boolean startsWith(byte[] bytes, byte[] prefix) {
        if (bytes.length < prefix.length) {
            return false;
        }
        for (int i = 0; i < prefix.length; i++) {
            if (bytes[i] != prefix[i]) {
                return false;
            }
        }
        return true;
    }

    /** 重新编码后与原文一致，才能确认没有夹带非法字符。 */
    private static boolean canonical(byte[] bytes, String base64) {
        return Base64.getEncoder().encodeToString(bytes).equals(base64);
    }
}

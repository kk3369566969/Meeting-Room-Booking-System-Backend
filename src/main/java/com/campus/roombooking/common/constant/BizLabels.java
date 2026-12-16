package com.campus.roombooking.common.constant;

import java.util.LinkedHashMap;
import java.util.Map;

/**
 * 状态与分类的中文展示文案。
 * 文案只在这里定义，service 与前端拿到的 statusText 永远同源。
 */
public final class BizLabels {

    private BizLabels() {
    }

    /** 预约状态。 */
    public static final Map<String, String> RESERVATION_STATUS = ordered(
            "auto_pending", "待自动审核",
            "manual_pending", "待人工审核",
            "unassigned", "未分配",
            "timely_missed", "未能及时审核",
            "pending", "待确认",
            "approved", "预约成功",
            "rejected", "已拒绝",
            "cancelled", "已取消",
            "expired", "已失效",
            "completed", "已完成",
            "no_show", "未签到释放");

    /** 借用理由自动识别类别。 */
    public static final Map<String, String> PURPOSE_CATEGORY = ordered(
            "class_meeting", "班会",
            "league_meeting", "团学会议",
            "academic_meeting", "学术会议",
            "homework_film", "作业拍摄",
            "unknown", "无法自动识别");

    public static String purposeCategory(String category) {
        if (category == null) {
            return "";
        }
        return PURPOSE_CATEGORY.getOrDefault(category, category);
    }

    /** 反馈类型。 */
    public static final Map<String, String> FEEDBACK_CATEGORY = ordered(
            "usage", "使用问题",
            "reservation", "预约问题",
            "suggestion", "功能建议",
            "other", "其他反馈");

    /** 身份类型。 */
    public static final Map<String, String> IDENTITY_TYPE = ordered(
            "student", "学生",
            "teacher", "教师");

    public static String reservationStatus(String status) {
        return RESERVATION_STATUS.getOrDefault(status, status);
    }

    public static String feedbackCategory(String category) {
        return FEEDBACK_CATEGORY.getOrDefault(category, category);
    }

    public static String identityType(String type) {
        if (type == null) {
            return "未核验";
        }
        return IDENTITY_TYPE.getOrDefault(type, "未核验");
    }

    private static Map<String, String> ordered(String... pairs) {
        Map<String, String> map = new LinkedHashMap<>();
        for (int i = 0; i < pairs.length; i += 2) {
            map.put(pairs[i], pairs[i + 1]);
        }
        return java.util.Collections.unmodifiableMap(map);
    }
}

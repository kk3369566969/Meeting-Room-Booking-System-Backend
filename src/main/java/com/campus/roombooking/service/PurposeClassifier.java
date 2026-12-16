package com.campus.roombooking.service;

/**
 * 借用理由识别（§4.1 最小方案）。
 *
 * <p>纯规则、可配置（review-rules.json），不训练模型；识别结果只用于分配优先级与分流，
 * 不能证明内容真实。命中规则与规则版本一并返回，便于事后核查。</p>
 */
public interface PurposeClassifier {

    /** 班会（高优先级）。 */
    String CATEGORY_CLASS_MEETING = "class_meeting";
    /** 作业拍摄（低优先级）。 */
    String CATEGORY_HOMEWORK_FILM = "homework_film";
    /** 无法自动识别，转人工。 */
    String CATEGORY_UNKNOWN = "unknown";

    /**
     * 分类结果。
     *
     * @param category    类别码
     * @param label       中文名
     * @param priority    优先级分值（unknown 为 null）
     * @param ruleVersion 命中规则版本
     * @param reason      归类原因（转人工时给出提示）
     */
    record Result(String category, String label, Integer priority, String ruleVersion, String reason,
                  boolean spotCheck) {
        public boolean known() {
            return priority != null;
        }
    }

    /**
     * @param purpose      借用理由文本
     * @param declaredType 用户声明的用途类别（class_meeting / homework_film / other / 空）；
     *                     为空时走关键词规则兜底（旧客户端、学生补充理由）
     */
    Result classify(String purpose, String declaredType);

    /** 等价于 {@code classify(purpose, null)}：关键词规则兜底。 */
    default Result classify(String purpose) {
        return classify(purpose, null);
    }
}

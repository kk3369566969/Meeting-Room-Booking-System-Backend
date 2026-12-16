package com.campus.roombooking.vo;

import lombok.Data;

/**
 * 预约视图。
 *
 * <p>accessCode 只在「已通过」且查看者是预约人或管理员时返回；
 * 公共日程接口不会用到这个视图，避免密码外泄。</p>
 */
@Data
public class ReservationVO {

    private String id;
    private String userId;
    private String roomId;
    private String date;
    private String start;
    private String end;
    private Long startAt;
    private Long endAt;

    private String responsibleTeacher;
    private String borrowerName;
    private String purpose;
    private Integer attendees;
    private String phone;
    private String notes;

    private String applicantName;
    private String studentNo;
    private String identityType;

    /** 按时间推算后的真实状态。 */
    private String status;
    private String statusText;

    private Long createdAt;
    private Long stateChangedAt;
    private String reviewedBy;
    private Long reviewedAt;
    private String reason;
    private String cancelledBy;
    private Long cancelledAt;
    private String cancellationType;
    private String blockId;

    /** 本人是否还能自助取消（距开始 ≥5 小时）。 */
    private boolean canCancel;
    /** 管理员是否还能取消。 */
    private boolean canAdminCancel;
    /** 自助取消截止时间戳。 */
    private Long cancelDeadline;
    /** 会议室密码，仅预约人/管理员可见。 */
    private String accessCode;
    /** 房间资料的冗余，方便详情页直接渲染。 */
    private RoomVO room;
    /** 幂等重放标记。 */
    private Boolean replayed;

    /** 签到时间戳；null 表示未签到。 */
    private Long checkinAt;
    /** 是否已上传签到照片（照片内容走单独接口，不进列表响应）。 */
    private boolean hasCheckinPhoto;
    /** 签到点与会议室的直线距离（米）。 */
    private Integer checkinDistance;
    /** 当前是否可签到：本人 + 已通过 + 未签到 + 处于开始后 15 分钟窗口内。 */
    private boolean canCheckin;
    /** 签到截止时间戳（开始时间 + 15 分钟）。 */
    private Long checkinDeadline;

    /** 原选房间（换房时与 roomId 不同）。 */
    private String originalRoomId;
    /** 是否发生换房（实际分配房间 ≠ 原选房间）。 */
    private boolean swapped;
    /** 是否同意换房。 */
    private boolean acceptSwap;
    /** 理由自动识别类别与中文名。 */
    private String category;
    private String categoryText;
    /** 分配优先级。 */
    private Integer priority;
    /** 命中规则版本。 */
    private String ruleVersion;
    /** 处理的自动审核批次号。 */
    private String batchId;
    /** 预计自动审核时间戳。 */
    private Long estimatedBatchAt;
    /** 未分配 / 未能及时审核的原因。 */
    private String failReason;
    /** 管理员要求补充理由时的说明。 */
    private String supplementNote;
    /** 用户声明的用途类别。 */
    private String declaredType;
    /** 声明类别与文本不一致，需抽查（管理端展示）。 */
    private boolean spotCheck;
}

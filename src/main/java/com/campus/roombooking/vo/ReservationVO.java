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
}

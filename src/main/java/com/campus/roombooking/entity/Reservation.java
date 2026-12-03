package com.campus.roombooking.entity;

import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;
import lombok.Data;

import java.time.LocalDate;

/**
 * 预约表 reservations。
 *
 * <p>date_value / start_time 给人看，start_at / end_at 是权威时间戳：
 * 冲突判定、过期判断、取消截止一律用时间戳，避免日期列被时区读错后影响业务。</p>
 */
@Data
@TableName("reservations")
public class Reservation {

    @TableId(type = IdType.INPUT)
    private String id;

    private String userId;

    private String roomId;

    private LocalDate dateValue;

    private String startTime;

    private String endTime;

    private Long startAt;

    private Long endAt;

    private String responsibleTeacher;

    private String borrowerName;

    private String purpose;

    private Integer attendees;

    private String phone;

    private String notes;

    /** 申请人姓名/学工号/身份为提交时的快照，后续资料变更不影响历史记录。 */
    private String applicantName;

    private String studentNo;

    private String identityType;

    /** pending / approved / rejected / cancelled / expired / completed。 */
    private String status;

    private Long createdAt;

    private Long stateChangedAt;

    private String reviewedBy;

    private Long reviewedAt;

    /** 审核意见 / 拒绝原因 / 取消原因。 */
    private String reason;

    private String cancelledBy;

    private Long cancelledAt;

    /** self / admin / room-block。 */
    private String cancellationType;

    /** 因会议室停用被取消时关联的停用记录。 */
    private String blockId;
}

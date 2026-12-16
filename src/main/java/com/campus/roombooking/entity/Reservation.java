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

    /**
     * 签到时间戳（毫秒）。null 表示尚未签到。
     *
     * <p>签到成功后预约才算「到场」；开始后 15 分钟内未签到，状态会被置为
     * {@code no_show} 并释放时段（冲突判定只认 pending/approved，因此天然让出资源）。</p>
     */
    private Long checkinAt;

    /** 签到照片 data URL（现场拍照），体积较大，列表查询不取该列。 */
    private String checkinPhoto;

    /** 签到上报的纬度（GCJ-02，与微信 wx.getLocation 同坐标系）。 */
    private Double checkinLat;

    /** 签到上报的经度（GCJ-02，与微信 wx.getLocation 同坐标系）。 */
    private Double checkinLng;

    /** 签到点与会议室基准点的直线距离（米），供管理员核对是否异常。 */
    private Integer checkinDistance;

    /** 原选房间（room_id 为实际分配房间）。 */
    private String originalRoomId;
    /** 是否同意被分配到其他合适会议室。 */
    private Boolean acceptSwap;
    /** 借用理由自动识别类别：class_meeting / homework_film / unknown。 */
    private String category;
    /** 分配优先级（班会 10、作业拍摄 5）。 */
    private Integer priority;
    /** 命中规则版本。 */
    private String ruleVersion;
    /** 处理本申请的自动审核批次号。 */
    private String batchId;
    /** 预计自动审核时间戳。 */
    private Long estimatedBatchAt;
    /** 未分配 / 未能及时审核的原因。 */
    private String failReason;
    /** 管理员要求补充理由时的说明。 */
    private String supplementNote;
    /** 用户声明的用途类别（class_meeting / homework_film / other；旧客户端为 null）。 */
    private String declaredType;
    /** 声明类别与用途文本明显不符时的抽查标记（1=需抽查，不阻塞自动审核）。 */
    private Boolean spotCheck;
}

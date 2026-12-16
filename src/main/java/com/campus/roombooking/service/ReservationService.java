package com.campus.roombooking.service;

import com.campus.roombooking.dto.ReservationCreateDTO;
import com.campus.roombooking.vo.ReservationVO;
import com.campus.roombooking.entity.Reservation;

import java.util.List;

/**
 * 预约全生命周期：创建、查询、本人取消、管理员审核与取消。
 *
 * <p>创建走「请求幂等 + 数据库原子插入」双保险：
 * 同一 requestId 重放返回原记录，并发抢同一时段只有一条能插入成功。</p>
 */
public interface ReservationService {

    /** 新建预约；学生提交后待确认，教师直接通过。 */
    ReservationVO create(String userId, ReservationCreateDTO request);

    /** 本人预约列表，可按状态、日期筛选。 */
    List<ReservationVO> mine(String userId, String status, String date);

    /** 本人预约详情（他人记录返回 403）。 */
    ReservationVO detail(String userId, String id);

    /** 本人取消：距开始至少 5 小时。 */
    ReservationVO cancel(String userId, String id);

    /** 管理员台账：按房间、日期、状态、申请人筛选。 */
    List<ReservationVO> adminList(String adminId, String roomId, String date, String status, String applicant);

    /** 管理员查看任意预约详情。 */
    ReservationVO adminDetail(String adminId, String id);

    /** 管理员审核：approve 前重新校验时段与容量，reject 需原因。 */
    ReservationVO review(String adminId, String id, com.campus.roombooking.dto.ReviewDTO request);

    /** 申请人补充借用理由（待人工审核的申请）：重新分类，能自动识别则回到下一轮自动审核。 */
    ReservationVO supplement(String userId, String id, String purpose);

    /** 管理员取消有效预约（不受 5 小时限制），同时通知预约人。 */
    ReservationVO adminCancel(String adminId, String id, String reason);

    /** 实体 → 视图，按当前时间推算真实状态与操作权限。 */
    ReservationVO toVO(Reservation row, String actorId, long now);
}

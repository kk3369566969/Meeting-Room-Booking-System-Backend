package com.campus.roombooking.service;

import com.campus.roombooking.dto.FeedbackSubmitDTO;
import com.campus.roombooking.vo.FeedbackVO;

import java.util.List;

/**
 * 使用反馈：登录用户提交，负责人回复。
 */
public interface FeedbackService {

    /** 提交反馈（同 requestId 同内容幂等，异内容报 IDEMPOTENCY_MISMATCH）。 */
    FeedbackVO submit(String userId, FeedbackSubmitDTO request);

    /** 本人反馈列表。 */
    List<FeedbackVO> mine(String userId);

    /** 管理员列表，可按 pending / replied 筛选。 */
    List<FeedbackVO> adminList(String adminId, String status);

    /** 回复反馈，记录处理人与时间；重复处理拒绝。 */
    FeedbackVO reply(String adminId, String id, String reply);
}

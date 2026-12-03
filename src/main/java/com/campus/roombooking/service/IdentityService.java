package com.campus.roombooking.service;

import com.campus.roombooking.dto.IdentitySubmitDTO;
import com.campus.roombooking.vo.IdentityVO;

import java.util.List;

/**
 * 身份核验：师生提交资料，负责人审核。
 * 提交不提升任何权限，通过后才写入 users 并把 verification 置为 approved。
 */
public interface IdentityService {

    /** 提交/重新提交身份资料（已通过或待审核时拒绝）。 */
    IdentityVO submit(String userId, IdentitySubmitDTO request);

    /** 本人身份申请历史，按提交时间倒序。 */
    List<IdentityVO> historyOf(String userId);

    /** 管理员查看申请列表，可按状态筛选。 */
    List<IdentityVO> list(String adminId, String status);

    /** 审核：approve 通过并回写资料，reject 需填写原因。 */
    IdentityVO review(String adminId, String id, String decision, String reason);
}

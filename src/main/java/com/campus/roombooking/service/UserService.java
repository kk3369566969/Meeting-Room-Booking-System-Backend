package com.campus.roombooking.service;

import com.campus.roombooking.vo.AdminUserVO;
import com.campus.roombooking.vo.UserVO;
import com.campus.roombooking.entity.IdentityReview;
import com.campus.roombooking.entity.User;

import java.util.List;

/**
 * 用户资料与用户管理。
 * 资料归属只取登录会话，接口不接受客户端指定 userId。
 */
public interface UserService {

    /** 实体 → 公开视图（去掉密码、补 isAdmin）。 */
    UserVO toVO(User user);

    /** 更新本人头像（data:image base64，≤64KB）。 */
    UserVO updateAvatar(String userId, String avatarUrl);

    /** 管理员用户列表：按姓名/学工号搜索，带当前限制与最近历史。 */
    List<AdminUserVO> adminUserList(String adminId, String keyword);

    /** 身份审核通过后，把申请资料回写到用户表。 */
    void applyVerifiedProfile(String userId, IdentityReview review);
}

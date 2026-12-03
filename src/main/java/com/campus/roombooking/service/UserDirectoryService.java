package com.campus.roombooking.service;

import com.campus.roombooking.entity.User;

import java.util.List;

/**
 * 用户目录（只读）。
 *
 * <p>各业务域只通过它取用户信息，不直接注入 UserMapper，
 * 从而避免「预约要用户、用户要身份、身份要用户」这类循环依赖。</p>
 */
public interface UserDirectoryService {

    /** 取用户，不存在按会话失效处理（401）。 */
    User require(String userId);

    /** 取用户，不存在返回 null。 */
    User find(String userId);

    /** 是否负责人（来自 admin_grants）。 */
    boolean isAdmin(String userId);

    /** 展示用姓名，缺失时回退「负责人」。 */
    String nameOf(String userId);

    /** 全量用户（管理员列表、批量取名用）。 */
    List<User> all();

    /** 断言已完成身份核验，否则 403。 */
    void requireVerified(User user);

    /** 断言是负责人，否则 403。 */
    void requireAdmin(String userId);
}

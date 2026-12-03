package com.campus.roombooking.service.impl;

import com.campus.roombooking.common.exception.BizException;
import com.campus.roombooking.entity.AdminGrant;
import com.campus.roombooking.entity.User;
import com.campus.roombooking.mapper.AdminGrantMapper;
import com.campus.roombooking.mapper.UserMapper;
import com.campus.roombooking.service.UserDirectoryService;
import org.springframework.stereotype.Service;

import java.util.List;

/**
 * 用户目录实现。
 */
@Service
public class UserDirectoryServiceImpl implements UserDirectoryService {

    private final UserMapper userMapper;
    private final AdminGrantMapper adminGrantMapper;

    public UserDirectoryServiceImpl(UserMapper userMapper, AdminGrantMapper adminGrantMapper) {
        this.userMapper = userMapper;
        this.adminGrantMapper = adminGrantMapper;
    }

    @Override
    public User require(String userId) {
        User user = find(userId);
        if (user == null) {
            throw BizException.unauthenticated("登录会话不存在");
        }
        return user;
    }

    @Override
    public User find(String userId) {
        return userId == null ? null : userMapper.selectById(userId);
    }

    @Override
    public boolean isAdmin(String userId) {
        if (userId == null) {
            return false;
        }
        AdminGrant grant = adminGrantMapper.selectById(userId);
        return grant != null;
    }

    @Override
    public String nameOf(String userId) {
        User user = find(userId);
        return user == null || user.getName() == null || user.getName().isBlank() ? "负责人" : user.getName();
    }

    @Override
    public List<User> all() {
        return userMapper.selectList(null);
    }

    @Override
    public void requireVerified(User user) {
        boolean ok = "approved".equals(user.getVerification())
                && ("student".equals(user.getIdentityType()) || "teacher".equals(user.getIdentityType()));
        if (!ok) {
            throw BizException.identityRequired("请先完成身份核验");
        }
    }

    @Override
    public void requireAdmin(String userId) {
        if (!isAdmin(userId)) {
            throw BizException.forbidden("仅独立授权的办公室负责人可操作");
        }
    }
}

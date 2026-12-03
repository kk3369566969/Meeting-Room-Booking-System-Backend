package com.campus.roombooking.service.impl;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.baomidou.mybatisplus.core.toolkit.Wrappers;
import com.campus.roombooking.common.constant.BizLabels;
import com.campus.roombooking.common.util.TimeUtils;
import com.campus.roombooking.common.util.Validators;
import com.campus.roombooking.vo.AdminUserVO;
import com.campus.roombooking.vo.PunishmentVO;
import com.campus.roombooking.vo.UserVO;
import com.campus.roombooking.entity.IdentityReview;
import com.campus.roombooking.entity.Punishment;
import com.campus.roombooking.entity.User;
import com.campus.roombooking.mapper.PunishmentMapper;
import com.campus.roombooking.mapper.UserMapper;
import com.campus.roombooking.service.AuditService;
import com.campus.roombooking.service.PunishmentService;
import com.campus.roombooking.service.UserDirectoryService;
import com.campus.roombooking.service.UserService;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;

/**
 * 用户资料实现。
 */
@Slf4j
@Service
public class UserServiceImpl implements UserService {

    private final UserMapper userMapper;
    private final PunishmentMapper punishmentMapper;
    private final UserDirectoryService userDirectoryService;
    private final PunishmentService punishmentService;
    private final AuditService auditService;

    public UserServiceImpl(UserMapper userMapper,
                           PunishmentMapper punishmentMapper,
                           UserDirectoryService userDirectoryService,
                           PunishmentService punishmentService,
                           AuditService auditService) {
        this.userMapper = userMapper;
        this.punishmentMapper = punishmentMapper;
        this.userDirectoryService = userDirectoryService;
        this.punishmentService = punishmentService;
        this.auditService = auditService;
    }

    @Override
    public UserVO toVO(User user) {
        UserVO view = new UserVO();
        view.setId(user.getId());
        view.setName(user.getName());
        view.setStudentNo(user.getStudentNo());
        view.setIdentityType(user.getIdentityType());
        view.setVerification(user.getVerification());
        view.setPhone(user.getPhone());
        view.setAvatarUrl(user.getAvatarUrl());
        view.setAvatarUpdatedAt(user.getAvatarUpdatedAt());
        view.setAdmin(userDirectoryService.isAdmin(user.getId()));
        return view;
    }

    @Override
    @Transactional(rollbackFor = Exception.class)
    public UserVO updateAvatar(String userId, String avatarUrl) {
        User user = userDirectoryService.require(userId);
        // 只改头像字段：姓名、身份、权限一律不接受客户端修改。
        user.setAvatarUrl(Validators.avatar(avatarUrl));
        user.setAvatarUpdatedAt(TimeUtils.now());
        userMapper.updateById(user);
        auditService.record(userId, userId, "profile.updateAvatar", null);
        log.info("更新头像 userId={} 数据长度={}", userId, user.getAvatarUrl() == null ? 0 : user.getAvatarUrl().length());
        return toVO(user);
    }

    @Override
    public List<AdminUserVO> adminUserList(String adminId, String keyword) {
        userDirectoryService.requireAdmin(adminId);
        long now = TimeUtils.now();
        String trimmed = keyword == null ? "" : keyword.trim();

        List<AdminUserVO> result = new ArrayList<>();
        for (User user : userDirectoryService.all()) {
            boolean matched = trimmed.isEmpty()
                    || contains(user.getName(), trimmed)
                    || contains(user.getStudentNo(), trimmed);
            if (!matched) {
                continue;
            }
            LambdaQueryWrapper<Punishment> query = Wrappers.<Punishment>lambdaQuery()
                    .eq(Punishment::getUserId, user.getId())
                    .orderByDesc(Punishment::getCreatedAt);
            List<Punishment> mine = punishmentMapper.selectList(query);
            PunishmentVO current = mine.stream()
                    .filter(p -> "active".equals(p.getStatus()) && p.getEndAt() != null && p.getEndAt() > now)
                    .findFirst()
                    .map(p -> punishmentService.view(p, now))
                    .orElse(null);

            AdminUserVO view = new AdminUserVO();
            view.setId(user.getId());
            view.setName(user.getName());
            view.setStudentNo(user.getStudentNo());
            view.setIdentityType(user.getIdentityType());
            view.setIdentityText(BizLabels.identityType(user.getIdentityType()));
            view.setVerification(user.getVerification());
            view.setAdmin(userDirectoryService.isAdmin(user.getId()));
            view.setPunishment(current);
            view.setHistory(mine.stream().limit(5).map(p -> punishmentService.view(p, now)).toList());
            result.add(view);
        }

        // 有生效限制的排在前面，其余按姓名排序
        result.sort(Comparator.comparing((AdminUserVO v) -> v.getPunishment() == null ? 1 : 0)
                .thenComparing(v -> v.getName() == null ? "" : v.getName()));
        return result;
    }

    @Override
    @Transactional(rollbackFor = Exception.class)
    public void applyVerifiedProfile(String userId, IdentityReview review) {
        User user = userDirectoryService.require(userId);
        user.setName(review.getProfileName());
        user.setStudentNo(review.getProfileStudentNo());
        user.setIdentityType(review.getProfileIdentityType());
        user.setPhone(review.getProfilePhone());
        user.setVerification("approved");
        userMapper.updateById(user);
        log.info("身份资料回写成功 userId={} 姓名={} 类型={} 学工号={}",
                userId, user.getName(), user.getIdentityType(), user.getStudentNo());
    }

    private boolean contains(String value, String keyword) {
        return value != null && value.contains(keyword);
    }
}

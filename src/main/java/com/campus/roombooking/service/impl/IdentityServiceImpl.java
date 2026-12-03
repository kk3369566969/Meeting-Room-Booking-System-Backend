package com.campus.roombooking.service.impl;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.baomidou.mybatisplus.core.toolkit.Wrappers;
import com.campus.roombooking.common.exception.BizException;
import com.campus.roombooking.common.util.Ids;
import com.campus.roombooking.common.util.TimeUtils;
import com.campus.roombooking.common.util.Validators;
import com.campus.roombooking.dto.IdentitySubmitDTO;
import com.campus.roombooking.vo.IdentityProfileVO;
import com.campus.roombooking.vo.IdentityVO;
import com.campus.roombooking.entity.IdentityReview;
import com.campus.roombooking.entity.User;
import com.campus.roombooking.mapper.IdentityReviewMapper;
import com.campus.roombooking.mapper.UserMapper;
import com.campus.roombooking.service.AuditService;
import com.campus.roombooking.service.IdentityService;
import com.campus.roombooking.service.ScopeLockService;
import com.campus.roombooking.service.UserDirectoryService;
import com.campus.roombooking.service.UserService;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.List;

/**
 * 身份核验实现。
 *
 * <p>资料先写 identity_reviews（快照），审核通过才回写 users。
 * 这样即使后来人事信息变动，历史申请仍保留提交时的内容。</p>
 */
@Slf4j
@Service
public class IdentityServiceImpl implements IdentityService {

    private final IdentityReviewMapper identityReviewMapper;
    private final UserMapper userMapper;
    private final UserDirectoryService userDirectoryService;
    private final UserService userService;
    private final ScopeLockService scopeLockService;
    private final AuditService auditService;

    public IdentityServiceImpl(IdentityReviewMapper identityReviewMapper,
                               UserMapper userMapper,
                               UserDirectoryService userDirectoryService,
                               UserService userService,
                               ScopeLockService scopeLockService,
                               AuditService auditService) {
        this.identityReviewMapper = identityReviewMapper;
        this.userMapper = userMapper;
        this.userDirectoryService = userDirectoryService;
        this.userService = userService;
        this.scopeLockService = scopeLockService;
        this.auditService = auditService;
    }

    @Override
    @Transactional(rollbackFor = Exception.class)
    public IdentityVO submit(String userId, IdentitySubmitDTO request) {
        scopeLockService.lockUser(userId);
        User user = userDirectoryService.require(userId);
        if ("approved".equals(user.getVerification()) || "pending".equals(user.getVerification())) {
            log.warn("身份提交被拒 userId={} 当前核验状态={}", userId, user.getVerification());
            throw BizException.state("已通过或待审核的身份不能重复修改");
        }

        String name = Validators.text(request.getName(), "姓名", 50);
        String studentNo = Validators.text(request.getStudentNo(), "学工号", 30);
        String identityType = request.getIdentityType();
        if (!"student".equals(identityType) && !"teacher".equals(identityType)) {
            throw BizException.validation("请选择学生或教师身份");
        }
        String phone = Validators.phone(request.getPhone());
        if (userMapper.countVerifiedStudentNo(studentNo, userId) > 0) {
            log.warn("身份提交被拒 userId={} 学工号已被占用 studentNo={}", userId, studentNo);
            throw BizException.identityConflict("学工号无法绑定，请联系负责人");
        }

        long now = TimeUtils.now();
        IdentityReview record = new IdentityReview();
        record.setId(Ids.uuid());
        record.setUserId(userId);
        record.setProfileName(name);
        record.setProfileStudentNo(studentNo);
        record.setProfileIdentityType(identityType);
        record.setProfilePhone(phone);
        record.setStatus("pending");
        record.setSubmittedAt(now);
        identityReviewMapper.insert(record);

        user.setVerification("pending");
        userMapper.updateById(user);
        auditService.record(userId, record.getId(), "identity.submit", null);
        log.info("身份提交成功 userId={} 申请={} 类型={} 学工号={}（待审核）",
                userId, record.getId(), identityType, studentNo);
        return toVO(record);
    }

    @Override
    public List<IdentityVO> historyOf(String userId) {
        LambdaQueryWrapper<IdentityReview> query = Wrappers.<IdentityReview>lambdaQuery()
                .eq(IdentityReview::getUserId, userId)
                .orderByDesc(IdentityReview::getSubmittedAt);
        return identityReviewMapper.selectList(query).stream().map(this::toVO).toList();
    }

    @Override
    public List<IdentityVO> list(String adminId, String status) {
        userDirectoryService.requireAdmin(adminId);
        LambdaQueryWrapper<IdentityReview> query = Wrappers.<IdentityReview>lambdaQuery()
                .eq(status != null && !status.isBlank(), IdentityReview::getStatus, status)
                .orderByDesc(IdentityReview::getSubmittedAt);
        return identityReviewMapper.selectList(query).stream().map(this::toVO).toList();
    }

    @Override
    @Transactional(rollbackFor = Exception.class)
    public IdentityVO review(String adminId, String id, String decision, String reason) {
        userDirectoryService.requireAdmin(adminId);
        IdentityReview record = identityReviewMapper.selectById(id);
        if (record == null) {
            throw BizException.notFound("身份审核不存在");
        }

        // 锁住申请人，避免同一份申请被并发处理两次
        scopeLockService.lockUser(record.getUserId());
        record = identityReviewMapper.selectById(id);
        if (!"pending".equals(record.getStatus())) {
            log.warn("身份审核被拒 adminId={} 申请={} 当前状态={}", adminId, id, record.getStatus());
            throw BizException.state("身份申请已被处理");
        }
        if (!"approve".equals(decision) && !"reject".equals(decision)) {
            throw BizException.validation("审核决定无效");
        }

        long now = TimeUtils.now();
        String trimmedReason = "";
        if ("approve".equals(decision)) {
            if (userMapper.countVerifiedStudentNo(record.getProfileStudentNo(), record.getUserId()) > 0) {
                log.warn("身份审核被拒 adminId={} 申请={} 学工号已被占用", adminId, id);
                throw BizException.identityConflict("学工号无法绑定，请联系负责人");
            }
            userService.applyVerifiedProfile(record.getUserId(), record);
        } else {
            trimmedReason = Validators.text(reason, "拒绝原因", 500);
            User owner = userDirectoryService.require(record.getUserId());
            owner.setVerification("rejected");
            userMapper.updateById(owner);
        }

        record.setStatus("approve".equals(decision) ? "approved" : "rejected");
        record.setReviewedBy(adminId);
        record.setReviewedAt(now);
        record.setReason(trimmedReason.isEmpty() ? null : trimmedReason);
        identityReviewMapper.updateById(record);
        auditService.record(adminId, record.getId(), "identity." + decision, trimmedReason);
        log.info("身份审核完成 申请={} adminId={} 申请人={} 结果={} 原因={}",
                record.getId(), adminId, record.getUserId(), record.getStatus(),
                trimmedReason.isEmpty() ? "-" : trimmedReason);
        return toVO(record);
    }

    private IdentityVO toVO(IdentityReview record) {
        IdentityProfileVO profile = new IdentityProfileVO();
        profile.setName(record.getProfileName());
        profile.setStudentNo(record.getProfileStudentNo());
        profile.setIdentityType(record.getProfileIdentityType());
        profile.setPhone(record.getProfilePhone());

        IdentityVO view = new IdentityVO();
        view.setId(record.getId());
        view.setUserId(record.getUserId());
        view.setProfile(profile);
        view.setStatus(record.getStatus());
        view.setSubmittedAt(record.getSubmittedAt());
        view.setReviewedBy(record.getReviewedBy());
        view.setReviewedAt(record.getReviewedAt());
        view.setReason(record.getReason());
        return view;
    }
}

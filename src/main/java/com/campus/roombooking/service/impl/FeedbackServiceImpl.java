package com.campus.roombooking.service.impl;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.baomidou.mybatisplus.core.toolkit.Wrappers;
import com.campus.roombooking.common.constant.BizLabels;
import com.campus.roombooking.common.exception.BizException;
import com.campus.roombooking.common.util.Digests;
import com.campus.roombooking.common.util.Ids;
import com.campus.roombooking.common.util.TimeUtils;
import com.campus.roombooking.common.util.Validators;
import com.campus.roombooking.dto.FeedbackSubmitDTO;
import com.campus.roombooking.vo.FeedbackVO;
import com.campus.roombooking.entity.Feedback;
import com.campus.roombooking.entity.User;
import com.campus.roombooking.mapper.FeedbackMapper;
import com.campus.roombooking.service.AuditService;
import com.campus.roombooking.service.FeedbackService;
import com.campus.roombooking.service.UserDirectoryService;
import lombok.extern.slf4j.Slf4j;
import org.springframework.dao.DuplicateKeyException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.HashMap;
import java.util.List;
import java.util.Map;

/**
 * 反馈实现。
 *
 * <p>未核验用户也能反馈（否则被拦的人没有申诉入口）；
 * 归属只取登录会话，不接受客户端指定 userId。</p>
 */
@Slf4j
@Service
public class FeedbackServiceImpl implements FeedbackService {

    private final FeedbackMapper feedbackMapper;
    private final UserDirectoryService userDirectoryService;
    private final AuditService auditService;

    public FeedbackServiceImpl(FeedbackMapper feedbackMapper,
                               UserDirectoryService userDirectoryService,
                               AuditService auditService) {
        this.feedbackMapper = feedbackMapper;
        this.userDirectoryService = userDirectoryService;
        this.auditService = auditService;
    }

    @Override
    @Transactional(rollbackFor = Exception.class)
    public FeedbackVO submit(String userId, FeedbackSubmitDTO request) {
        String category = Validators.text(request.getCategory(), "反馈类型", 30);
        if (!BizLabels.FEEDBACK_CATEGORY.containsKey(category)) {
            throw BizException.validation("请选择有效的反馈类型");
        }
        String content = Validators.text(request.getContent(), "反馈内容", 1000);
        String requestId = Validators.text(request.getRequestId(), "请求标识", 100, 8);
        String fingerprint = Digests.sha256Hex(category + "\u0001" + content);

        Feedback previous = findByRequestId(userId, requestId);
        if (previous != null) {
            return replay(previous, fingerprint);
        }

        long now = TimeUtils.now();
        Feedback row = new Feedback();
        row.setId(Ids.uuid());
        row.setUserId(userId);
        row.setCategory(category);
        row.setContent(content);
        row.setRequestId(requestId);
        row.setFingerprint(fingerprint);
        row.setStatus("pending");
        row.setCreatedAt(now);
        try {
            feedbackMapper.insert(row);
        } catch (DuplicateKeyException e) {
            // 并发重复提交：唯一键兜底，回读后按幂等语义返回
            return replay(findByRequestId(userId, requestId), fingerprint);
        }

        auditService.record(userId, row.getId(), "feedback.submit", null);
        // 反馈内容属用户隐私，只记长度不记正文
        log.info("提交反馈 id={} userId={} 类型={} 正文长度={}", row.getId(), userId, category, content.length());
        return toVO(row);
    }

    @Override
    public List<FeedbackVO> mine(String userId) {
        LambdaQueryWrapper<Feedback> query = Wrappers.<Feedback>lambdaQuery()
                .eq(Feedback::getUserId, userId)
                .orderByDesc(Feedback::getCreatedAt);
        return feedbackMapper.selectList(query).stream().map(this::toVO).toList();
    }

    @Override
    public List<FeedbackVO> adminList(String adminId, String status) {
        userDirectoryService.requireAdmin(adminId);
        if (status != null && !status.isBlank() && !"pending".equals(status) && !"replied".equals(status)) {
            throw BizException.validation("反馈状态无效");
        }
        LambdaQueryWrapper<Feedback> query = Wrappers.<Feedback>lambdaQuery()
                .eq(status != null && !status.isBlank(), Feedback::getStatus, status)
                .orderByDesc(Feedback::getCreatedAt);

        Map<String, String> names = new HashMap<>();
        for (User user : userDirectoryService.all()) {
            names.put(user.getId(), user.getName());
        }
        return feedbackMapper.selectList(query).stream().map(row -> {
            FeedbackVO view = toVO(row);
            view.setApplicantName(names.getOrDefault(row.getUserId(), "未填写姓名"));
            view.setRepliedBy(row.getRepliedBy());
            return view;
        }).toList();
    }

    @Override
    @Transactional(rollbackFor = Exception.class)
    public FeedbackVO reply(String adminId, String id, String reply) {
        userDirectoryService.requireAdmin(adminId);
        Feedback row = feedbackMapper.selectById(id);
        if (row == null) {
            throw BizException.notFound("反馈记录不存在");
        }
        if (!"pending".equals(row.getStatus())) {
            log.warn("回复反馈被拒 adminId={} 反馈={} 当前状态={}", adminId, id, row.getStatus());
            throw BizException.state("该反馈已回复，请刷新查看");
        }
        long now = TimeUtils.now();
        row.setStatus("replied");
        row.setReply(Validators.text(reply, "回复内容", 1000));
        row.setRepliedBy(adminId);
        row.setRepliedAt(now);
        feedbackMapper.updateById(row);
        auditService.record(adminId, row.getId(), "feedback.reply", null);
        log.info("回复反馈 id={} adminId={} 申请人={} 回复长度={}",
                row.getId(), adminId, row.getUserId(), row.getReply().length());
        return toVO(row);
    }

    /* ---------------- 内部 ---------------- */

    private Feedback findByRequestId(String userId, String requestId) {
        LambdaQueryWrapper<Feedback> query = Wrappers.<Feedback>lambdaQuery()
                .eq(Feedback::getUserId, userId)
                .eq(Feedback::getRequestId, requestId);
        return feedbackMapper.selectOne(query);
    }

    private FeedbackVO replay(Feedback previous, String fingerprint) {
        if (previous == null) {
            throw BizException.state("提交冲突，请重试");
        }
        if (!previous.getFingerprint().equals(fingerprint)) {
            log.warn("反馈幂等冲突 userId={} 反馈={} 同键不同内容", previous.getUserId(), previous.getId());
            throw BizException.idempotencyMismatch("同一请求标识不能用于不同反馈内容");
        }
        FeedbackVO view = toVO(previous);
        view.setReplayed(true);
        log.debug("反馈幂等重放 userId={} 反馈={}", previous.getUserId(), previous.getId());
        return view;
    }

    private FeedbackVO toVO(Feedback row) {
        FeedbackVO view = new FeedbackVO();
        view.setId(row.getId());
        view.setCategory(row.getCategory());
        view.setCategoryText(BizLabels.feedbackCategory(row.getCategory()));
        view.setContent(row.getContent());
        view.setStatus(row.getStatus());
        view.setStatusText("replied".equals(row.getStatus()) ? "已回复" : "待处理");
        view.setReply(row.getReply() == null ? "" : row.getReply());
        view.setCreatedAt(row.getCreatedAt());
        view.setRepliedAt(row.getRepliedAt());
        return view;
    }
}

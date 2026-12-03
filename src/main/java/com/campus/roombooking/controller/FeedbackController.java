package com.campus.roombooking.controller;

import com.campus.roombooking.common.api.ApiResponse;
import com.campus.roombooking.common.context.UserContext;
import com.campus.roombooking.dto.FeedbackSubmitDTO;
import com.campus.roombooking.vo.FeedbackVO;
import com.campus.roombooking.service.FeedbackService;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import java.util.List;

/**
 * 使用反馈（本人视角）。
 *
 * <p>未通过身份核验的账号也能提交——被限制或无法预约时，这里就是申诉入口。</p>
 */
@RestController
@RequestMapping("/api/feedback")
public class FeedbackController {

    private final FeedbackService feedbackService;

    public FeedbackController(FeedbackService feedbackService) {
        this.feedbackService = feedbackService;
    }

    /**
     * 提交反馈。
     *
     * <p>category 只能是 usage / reservation / suggestion / other，content 1—1000 字，
     * requestId 8—100 字。同 requestId 同内容幂等返回原记录，
     * 同 requestId 异内容返回 IDEMPOTENCY_MISMATCH。</p>
     */
    @PostMapping
    public ApiResponse<FeedbackVO> submit(@RequestBody FeedbackSubmitDTO request) {
        return ApiResponse.ok(feedbackService.submit(UserContext.requireUserId(), request));
    }

    /**
     * 本人反馈列表（含处理状态与管理员回复）。
     */
    @GetMapping("/mine")
    public ApiResponse<List<FeedbackVO>> mine() {
        return ApiResponse.ok(feedbackService.mine(UserContext.requireUserId()));
    }
}

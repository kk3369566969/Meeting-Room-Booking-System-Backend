package com.campus.roombooking.controller;

import com.campus.roombooking.common.api.ApiResponse;
import com.campus.roombooking.common.context.UserContext;
import com.campus.roombooking.dto.FeedbackReplyDTO;
import com.campus.roombooking.vo.FeedbackVO;
import com.campus.roombooking.service.FeedbackService;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import java.util.List;

/**
 * 反馈处理（负责人视角）。
 */
@RestController
@RequestMapping("/api/admin/feedback")
public class AdminFeedbackController {

    private final FeedbackService feedbackService;

    public AdminFeedbackController(FeedbackService feedbackService) {
        this.feedbackService = feedbackService;
    }

    /**
     * 反馈列表。
     *
     * <p>status 可选 pending / replied，不传表示全部；按提交时间倒序，
     * 附带提交人姓名与回复人。</p>
     */
    @GetMapping
    public ApiResponse<List<FeedbackVO>> list(@RequestParam(required = false) String status) {
        return ApiResponse.ok(feedbackService.adminList(UserContext.requireUserId(), status));
    }

    /**
     * 回复反馈。
     *
     * <p>回复内容 1—1000 字，记录处理人与时间；已回复的反馈再次处理返回 STATE。</p>
     */
    @PostMapping("/{id}/reply")
    public ApiResponse<FeedbackVO> reply(@PathVariable String id, @RequestBody FeedbackReplyDTO request) {
        return ApiResponse.ok(feedbackService.reply(UserContext.requireUserId(), id, request.getReply()));
    }
}

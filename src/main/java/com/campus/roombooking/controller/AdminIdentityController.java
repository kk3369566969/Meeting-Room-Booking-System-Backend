package com.campus.roombooking.controller;

import com.campus.roombooking.common.api.ApiResponse;
import com.campus.roombooking.common.context.UserContext;
import com.campus.roombooking.dto.ReviewDTO;
import com.campus.roombooking.vo.IdentityVO;
import com.campus.roombooking.service.IdentityService;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import java.util.List;

/**
 * 身份核验审核（负责人视角）。
 */
@RestController
@RequestMapping("/api/admin/identities")
public class AdminIdentityController {

    private final IdentityService identityService;

    public AdminIdentityController(IdentityService identityService) {
        this.identityService = identityService;
    }

    /**
     * 身份申请列表。
     *
     * <p>status 可选 pending / approved / rejected，不传表示全部，按提交时间倒序。
     * 返回提交时的资料快照与审核记录。</p>
     */
    @GetMapping
    public ApiResponse<List<IdentityVO>> list(@RequestParam(required = false) String status) {
        return ApiResponse.ok(identityService.list(UserContext.requireUserId(), status));
    }

    /**
     * 审核身份申请。
     *
     * <p>approve：学工号未被其他已核验账号占用时，把资料回写到用户并置为已通过；
     * reject：需填 1—500 字原因，用户可修改后重新提交。已处理过的申请返回 STATE。</p>
     */
    @PostMapping("/{id}/review")
    public ApiResponse<IdentityVO> review(@PathVariable String id, @RequestBody ReviewDTO request) {
        return ApiResponse.ok(identityService.review(
                UserContext.requireUserId(), id, request.getDecision(), request.getReason()));
    }
}

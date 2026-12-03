package com.campus.roombooking.controller;

import com.campus.roombooking.common.api.ApiResponse;
import com.campus.roombooking.common.context.UserContext;
import com.campus.roombooking.dto.AvatarUpdateDTO;
import com.campus.roombooking.dto.IdentitySubmitDTO;
import com.campus.roombooking.vo.IdentityVO;
import com.campus.roombooking.vo.UserVO;
import com.campus.roombooking.service.IdentityService;
import com.campus.roombooking.service.UserService;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import java.util.List;

/**
 * 个人资料与身份核验（本人视角）。
 */
@RestController
@RequestMapping("/api/profile")
public class ProfileController {

    private final UserService userService;
    private final IdentityService identityService;

    public ProfileController(UserService userService, IdentityService identityService) {
        this.userService = userService;
        this.identityService = identityService;
    }

    /**
     * 更新本人头像。
     *
     * <p>只接受 PNG/JPG 的 base64 数据地址（解码后 ≤64KB），
     * 且只改头像字段——姓名、身份、权限一律不接受客户端修改。</p>
     */
    @PutMapping("/avatar")
    public ApiResponse<UserVO> updateAvatar(@RequestBody AvatarUpdateDTO request) {
        return ApiResponse.ok(userService.updateAvatar(UserContext.requireUserId(), request.getAvatarUrl()));
    }

    /**
     * 提交身份核验资料。
     *
     * <p>姓名 1—50 字、学工号 1—30 字、手机号须为大陆 11 位格式，
     * 身份只能选 student / teacher。已通过或待审核时不允许重复提交。</p>
     */
    @PostMapping("/identity")
    public ApiResponse<IdentityVO> submitIdentity(@RequestBody IdentitySubmitDTO request) {
        return ApiResponse.ok(identityService.submit(UserContext.requireUserId(), request));
    }

    /**
     * 本人身份申请历史（按提交时间倒序）。
     *
     * <p>个人中心用最近一条记录展示「审核中/被驳回」时的资料快照。</p>
     */
    @GetMapping("/identity/history")
    public ApiResponse<List<IdentityVO>> identityHistory() {
        return ApiResponse.ok(identityService.historyOf(UserContext.requireUserId()));
    }
}

package com.campus.roombooking.service;

import com.campus.roombooking.dto.CheckinDTO;
import com.campus.roombooking.vo.ReservationVO;

/**
 * 会议签到。
 *
 * <p>签到是「到场」的唯一凭证：会议开始后 15 分钟内、定位在会议室 200 米内、
 * 且上传现场照片才算成功。未按时签到先由 {@link ReservationStatusService}
 * 把预约置为 no_show 并释放时段，再由他人预约。</p>
 */
public interface CheckinService {

    /**
     * 为本人预约签到。
     *
     * @param userId        当前登录用户（必须是预约人本人）
     * @param reservationId 预约 ID
     * @param request       照片与定位
     * @return 签到后的预约视图
     */
    ReservationVO checkin(String userId, String reservationId, CheckinDTO request);

    /**
     * 读取签到照片。
     *
     * <p>照片是 base64 大字段，不能进列表响应，只能单独取；仅本人或管理员可看。</p>
     */
    String photo(String actorId, String reservationId);
}

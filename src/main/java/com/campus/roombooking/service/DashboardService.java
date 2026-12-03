package com.campus.roombooking.service;

import com.campus.roombooking.vo.DashboardVO;

/**
 * 负责人看板。
 */
public interface DashboardService {

    /** 待确认预约、待审核身份、待处理反馈、生效限制与预约总数。 */
    DashboardVO stats(String adminId);
}

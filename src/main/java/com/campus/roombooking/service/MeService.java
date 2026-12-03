package com.campus.roombooking.service;

import com.campus.roombooking.vo.MeVO;

/**
 * 「我的」聚合服务：首页与个人中心只调一个接口即可拿齐所需数据。
 */
public interface MeService {

    /** 本人资料、身份历史、服务器时间、可预约窗口、生效限制、提醒。 */
    MeVO me(String userId);
}

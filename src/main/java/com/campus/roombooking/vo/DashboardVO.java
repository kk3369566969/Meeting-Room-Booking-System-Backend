package com.campus.roombooking.vo;

import lombok.AllArgsConstructor;
import lombok.Data;

/**
 * 管理员看板：待办数量与总记录数。
 */
@Data
@AllArgsConstructor
public class DashboardVO {

    /** 待确认预约数。 */
    private long reservations;
    /** 待审核身份数。 */
    private long identities;
    /** 待处理反馈数。 */
    private long feedback;
    /** 生效中的使用限制数。 */
    private long punishments;
    /** 预约总记录数。 */
    private long total;
}

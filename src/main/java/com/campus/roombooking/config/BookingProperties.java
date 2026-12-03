package com.campus.roombooking.config;

import com.campus.roombooking.common.util.TimeUtils;
import com.campus.roombooking.vo.BookingWindowVO;
import lombok.Data;
import org.springframework.boot.context.properties.ConfigurationProperties;

/**
 * 预约策略配置（application.yml 的 booking.*）。
 * 窗口天数、取消提前量、惩罚区间都从这里取，不在业务代码里写魔法数字。
 */
@Data
@ConfigurationProperties(prefix = "booking")
public class BookingProperties {

    private Policy policy = new Policy();
    /** 本地开发登录开关。 */
    private boolean devLogin = true;
    /** 空库启动时是否写入演示数据。 */
    private boolean seedOnEmpty = true;

    @Data
    public static class Policy {
        private int bookingDays = 7;
        private int maxAdvanceDays = 6;
        private int selfCancellationLeadHours = 5;
        private Punishment punishment = new Punishment();
        private Manager manager = new Manager();
    }

    @Data
    public static class Punishment {
        private int minDays = 7;
        private int maxDays = 180;
    }

    @Data
    public static class Manager {
        private String name = "曹闯老师";
        private String qq = "";
    }

    /** 可预约窗口：今天 ~ 今天+maxAdvanceDays。 */
    public BookingWindowVO window(long now) {
        String first = TimeUtils.dateOf(now);
        String last = TimeUtils.dateOf(TimeUtils.dayStartMillis(first) + (long) policy.getMaxAdvanceDays() * TimeUtils.DAY_MILLIS);
        return new BookingWindowVO(first, last, policy.getBookingDays(), policy.getMaxAdvanceDays(),
                new BookingWindowVO.Manager(policy.getManager().getName(), policy.getManager().getQq()));
    }

    /** 本人取消需提前的毫秒数。 */
    public long cancellationLeadMillis() {
        return policy.getSelfCancellationLeadHours() * 3_600_000L;
    }
}

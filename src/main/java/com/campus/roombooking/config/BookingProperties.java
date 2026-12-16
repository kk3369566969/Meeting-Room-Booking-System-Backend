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
        /** 会议开始后允许签到的时长（分钟），超时未签到即释放时段。 */
        private int checkinWindowMinutes = 15;
        /** 学生预约须至少提前的分钟数（提交下限，双条件之一）。 */
        private int minLeadMinutes = 15;
        /** 批次处理缓冲（分钟）：下一批次时间 + 缓冲不得晚于会议开始。 */
        private int batchBufferMinutes = 1;
        /** 待人工审核的处理截止：距开始不足该分钟数自动转「未能及时审核」。 */
        private int manualReviewCutoffMinutes = 30;
        /** 签到定位允许的最大偏差（米），超出拒绝签到。 */
        private int checkinRadiusMeters = 200;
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

    /** 学生预约最小提前量（毫秒）。 */
    public long minLeadMillis() {
        return policy.getMinLeadMinutes() * 60_000L;
    }

    /** 批次处理缓冲（毫秒）。 */
    public long batchBufferMillis() {
        return policy.getBatchBufferMinutes() * 60_000L;
    }

    /** 人工审核截止提前量（毫秒）。 */
    public long manualReviewCutoffMillis() {
        return policy.getManualReviewCutoffMinutes() * 60_000L;
    }

    /** 签到窗口长度（毫秒）：开始时间 + 该值仍是签到有效期。 */
    public long checkinWindowMillis() {
        return policy.getCheckinWindowMinutes() * 60_000L;
    }

    /** 签到定位允许的最大偏差（米）。 */
    public int checkinRadiusMeters() {
        return policy.getCheckinRadiusMeters();
    }
}

package com.campus.roombooking.service.impl;

import com.campus.roombooking.common.util.TimeUtils;
import com.campus.roombooking.service.ReviewBatchService;
import lombok.extern.slf4j.Slf4j;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

/**
 * 自动审核批次定时任务：每小时 00/15/30/45 分（服务器本地时间）启动一轮。
 *
 * <p>多实例/重复触发的安全由 {@code review_batches} 主键与落库条件更新保证，
 * 这里不额外做分布式锁。测试/本地调试可用 {@code booking.policy.review-scheduler-enabled=false}
 * 关闭调度，改用管理员手动触发接口。</p>
 */
@Slf4j
@Component
@ConditionalOnProperty(name = "booking.policy.review-scheduler-enabled", havingValue = "true", matchIfMissing = true)
public class ReviewBatchJob {

    private final ReviewBatchService reviewBatchService;

    public ReviewBatchJob(ReviewBatchService reviewBatchService) {
        this.reviewBatchService = reviewBatchService;
    }

    @Scheduled(cron = "0 0/15 * * * *")
    public void runScheduledBatch() {
        long deadline = TimeUtils.floorBatchAt(TimeUtils.now());
        log.info("自动审核批次定时触发 deadline={}", TimeUtils.clockOf(deadline));
        try {
            reviewBatchService.runBatch(deadline);
        } catch (Exception e) {
            log.error("自动审核批次定时执行异常", e);
        }
    }
}

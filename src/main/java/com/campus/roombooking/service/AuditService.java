package com.campus.roombooking.service;

/**
 * 审计日志：所有写操作留痕，便于追责与问题复盘。
 */
public interface AuditService {

    /** 记录一次操作（失败只告警，不影响主流程）。 */
    void record(String actorId, String objectId, String operation, String detail);
}

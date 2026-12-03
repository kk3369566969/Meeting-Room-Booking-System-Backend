package com.campus.roombooking.service.impl;

import com.campus.roombooking.common.util.Ids;
import com.campus.roombooking.common.util.TimeUtils;
import com.campus.roombooking.entity.AuditLog;
import com.campus.roombooking.mapper.AuditLogMapper;
import com.campus.roombooking.service.AuditService;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Service;

/**
 * 审计日志实现。审计失败不抛出，避免因为日志问题回滚业务事务。
 */
@Service
public class AuditServiceImpl implements AuditService {

    private static final Logger log = LoggerFactory.getLogger(AuditServiceImpl.class);

    private final AuditLogMapper auditLogMapper;

    public AuditServiceImpl(AuditLogMapper auditLogMapper) {
        this.auditLogMapper = auditLogMapper;
    }

    @Override
    public void record(String actorId, String objectId, String operation, String detail) {
        try {
            AuditLog entry = new AuditLog();
            entry.setId(Ids.uuid());
            entry.setActorId(actorId);
            entry.setObjectId(objectId);
            entry.setOperation(operation);
            entry.setDetail(detail == null || detail.isBlank() ? null : detail);
            entry.setAt(TimeUtils.now());
            auditLogMapper.insert(entry);
        } catch (RuntimeException e) {
            log.warn("写入审计日志失败 operation={} objectId={}", operation, objectId, e);
        }
    }
}

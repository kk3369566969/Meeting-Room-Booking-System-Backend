package com.campus.roombooking.service.impl;

import com.campus.roombooking.mapper.ScopeLockMapper;
import com.campus.roombooking.service.ScopeLockService;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;

/**
 * 作用域锁实现。
 *
 * <p>房间事务先拿 global 的共享锁再拿房间排他锁，于是：不同房间互不阻塞，
 * 而会议室增删这类全局操作会与所有房间事务互斥。行不存在时 FOR UPDATE 不加锁，
 * 所以先做幂等建行。</p>
 */
@Slf4j
@Service
public class ScopeLockServiceImpl implements ScopeLockService {

    private static final String GLOBAL = "global";
    /** 等锁超过该阈值视为存在竞争，记 WARN 便于排查慢请求。 */
    private static final long SLOW_LOCK_MILLIS = 500;

    private final ScopeLockMapper scopeLockMapper;

    public ScopeLockServiceImpl(ScopeLockMapper scopeLockMapper) {
        this.scopeLockMapper = scopeLockMapper;
    }

    @Override
    public void lockRoom(String roomId) {
        long began = System.currentTimeMillis();
        scopeLockMapper.insertIgnore(GLOBAL);
        scopeLockMapper.lockShared(GLOBAL);
        String key = "room:" + roomId;
        scopeLockMapper.insertIgnore(key);
        scopeLockMapper.lockExclusive(key);
        logLock("房间锁", key, began);
    }

    @Override
    public void lockGlobal() {
        long began = System.currentTimeMillis();
        scopeLockMapper.insertIgnore(GLOBAL);
        scopeLockMapper.lockExclusive(GLOBAL);
        logLock("全局锁", GLOBAL, began);
    }

    @Override
    public void lockUser(String userId) {
        long began = System.currentTimeMillis();
        String key = "user:" + userId;
        scopeLockMapper.insertIgnore(key);
        scopeLockMapper.lockExclusive(key);
        logLock("用户锁", key, began);
    }

    /** 记录等锁耗时：正常走 DEBUG，超过阈值升级为 WARN。 */
    private void logLock(String kind, String key, long began) {
        long cost = System.currentTimeMillis() - began;
        if (cost >= SLOW_LOCK_MILLIS) {
            log.warn("等锁偏慢 {} key={} 耗时={}ms", kind, key, cost);
        } else {
            log.debug("获取{}成功 key={} 耗时={}ms", kind, key, cost);
        }
    }
}

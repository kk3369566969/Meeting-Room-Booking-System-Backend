package com.campus.roombooking.service.impl;

import com.campus.roombooking.mapper.ScopeLockMapper;
import com.campus.roombooking.service.ScopeLockService;
import org.springframework.stereotype.Service;

/**
 * 作用域锁实现。
 *
 * <p>房间事务先拿 global 的共享锁再拿房间排他锁，于是：不同房间互不阻塞，
 * 而会议室增删这类全局操作会与所有房间事务互斥。行不存在时 FOR UPDATE 不加锁，
 * 所以先做幂等建行。</p>
 */
@Service
public class ScopeLockServiceImpl implements ScopeLockService {

    private static final String GLOBAL = "global";

    private final ScopeLockMapper scopeLockMapper;

    public ScopeLockServiceImpl(ScopeLockMapper scopeLockMapper) {
        this.scopeLockMapper = scopeLockMapper;
    }

    @Override
    public void lockRoom(String roomId) {
        scopeLockMapper.insertIgnore(GLOBAL);
        scopeLockMapper.lockShared(GLOBAL);
        String key = "room:" + roomId;
        scopeLockMapper.insertIgnore(key);
        scopeLockMapper.lockExclusive(key);
    }

    @Override
    public void lockGlobal() {
        scopeLockMapper.insertIgnore(GLOBAL);
        scopeLockMapper.lockExclusive(GLOBAL);
    }

    @Override
    public void lockUser(String userId) {
        String key = "user:" + userId;
        scopeLockMapper.insertIgnore(key);
        scopeLockMapper.lockExclusive(key);
    }
}

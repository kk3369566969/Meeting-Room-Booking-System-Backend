package com.campus.roombooking.service;

/**
 * 数据库作用域锁：让同一房间的写事务在库层面串行，不同房间互不阻塞。
 *
 * <p>实现基于 scope_locks 表的行锁，因此多实例部署下同样有效。
 * 必须在 {@code @Transactional} 方法内部调用，事务结束锁才释放。</p>
 */
public interface ScopeLockService {

    /** 锁住指定房间：先取 global 共享锁，再取房间排他锁。 */
    void lockRoom(String roomId);

    /** 全局排他锁：会议室增删等跨房间操作使用。 */
    void lockGlobal();

    /** 用户维度排他锁：只影响本人，不阻塞任何房间。 */
    void lockUser(String userId);
}

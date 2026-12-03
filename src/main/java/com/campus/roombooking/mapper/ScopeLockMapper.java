package com.campus.roombooking.mapper;

import org.apache.ibatis.annotations.Insert;
import org.apache.ibatis.annotations.Param;
import org.apache.ibatis.annotations.Select;

/**
 * 作用域锁表 scope_locks。
 *
 * <p>同一个「房间键」上的写事务严格串行，不同房间互不阻塞；
 * 跨房间的元数据操作（会议室增删、身份审核）用 'global' 键，
 * 通过与所有房间事务共享一把 global 共享锁来互斥。</p>
 */
public interface ScopeLockMapper {

    @Insert("INSERT IGNORE INTO scope_locks (scope_key) VALUES (#{key})")
    int insertIgnore(@Param("key") String key);

    /** 排他锁：锁住这一行直到事务提交。 */
    @Select("SELECT scope_key FROM scope_locks WHERE scope_key = #{key} FOR UPDATE")
    String lockExclusive(@Param("key") String key);

    /** 共享锁：允许并发读，阻止 global 排他锁进入。 */
    @Select("SELECT scope_key FROM scope_locks WHERE scope_key = #{key} FOR SHARE")
    String lockShared(@Param("key") String key);
}

package com.campus.roombooking.mapper;

import com.baomidou.mybatisplus.core.mapper.BaseMapper;
import com.campus.roombooking.entity.IdempotencyRecord;

/**
 * 幂等表数据访问。
 */
public interface IdempotencyMapper extends BaseMapper<IdempotencyRecord> {
}

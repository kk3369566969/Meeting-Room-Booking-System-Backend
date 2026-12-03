package com.campus.roombooking.service;

import com.campus.roombooking.vo.RoomBlockVO;
import com.campus.roombooking.entity.RoomBlock;

/**
 * 停用记录视图装配。
 *
 * <p>会议室总览与停用管理都要展示同一份记录，装配逻辑放在这里，
 * 两个 service 共用而不互相依赖。</p>
 */
public interface RoomBlockVOAssembler {

    /** 实体 → 视图，补充操作者姓名、可解除判定与状态文案。 */
    RoomBlockVO toVO(RoomBlock block, long now);
}

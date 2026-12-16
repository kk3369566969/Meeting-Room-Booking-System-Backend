package com.campus.roombooking.service;

import java.util.List;
import java.util.Map;

/**
 * 批次分配求解器（设计说明 §6 的抽象入口）。
 *
 * <p>输入是批次快照：待分配申请、可用房间、已确认占用与停用区间；输出每个申请
 * 分配到的房间（未分配为 null）。硬约束：每申请至多一房、人数不超容量、
 * 同房间时间不重叠（[开始,结束)）、不与已确认占用/停用冲突、未同意换房仅原选房间。
 * 目标按分层：先最大化高优先级成功数，再最大化低优先级成功数，最后同优先级内
 * 按提交先后弱偏好保留原选房间。</p>
 */
public interface AllocationSolver {

    /**
     * @param requests 待分配申请（按提交时间升序）
     * @param rooms    全部房间
     * @param blocked  已确认占用与停用区间（不可再分配）
     * @return 每个申请 → 房间 id 或 null
     */
    Solution solve(List<Request> requests, List<Room> rooms, List<Block> blocked);

    record Request(String id, long startAt, long endAt, int attendees,
                   String originalRoomId, boolean acceptSwap, int priority, long createdAt) {
    }

    record Room(String id, Integer capacity) {
    }

    record Block(String roomId, long startAt, long endAt) {
    }

    /**
     * @param assignment   申请 id → 房间 id；未分配不在 map 中或为 null
     * @param solverStatus 求解状态说明（如 OR_TOOLS:OPTIMAL / OR_TOOLS:FEASIBLE / BACKTRACKING / INFEASIBLE）
     */
    record Solution(Map<String, String> assignment, String solverStatus) {
    }
}

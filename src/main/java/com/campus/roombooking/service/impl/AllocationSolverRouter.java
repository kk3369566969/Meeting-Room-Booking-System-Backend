package com.campus.roombooking.service.impl;

import com.campus.roombooking.service.AllocationSolver;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Component;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

/**
 * 分配求解器入口：优先 OR-Tools CP-SAT，原生库不可用/求解异常时降级到纯 Java 回溯。
 *
 * <p>降级不保证「总量最优」，只保证硬约束不被突破（不会分给不合格的房间），
 * 并在 solverStatus 标记 BACKTRACKING，便于事后核查批次质量。</p>
 */
@Slf4j
@Component
public class AllocationSolverRouter implements AllocationSolver {

    private final OrToolsAllocationSolver orTools;
    private final BacktrackingAllocationSolver backtracking;
    private volatile Boolean orToolsAvailable;

    public AllocationSolverRouter() {
        this.orTools = new OrToolsAllocationSolver();
        this.backtracking = new BacktrackingAllocationSolver();
    }

    @Override
    public Solution solve(List<Request> requests, List<Room> rooms, List<Block> blocked) {
        if (orToolsAvailable == null) {
            orToolsAvailable = orTools.probe();
            log.info("OR-Tools 可用性探测结果：{}", orToolsAvailable ? "可用" : "不可用，降级为回溯求解");
        }
        if (orToolsAvailable) {
            try {
                Solution solution = orTools.solve(requests, rooms, blocked);
                if (solution != null) {
                    return solution;
                }
                log.warn("OR-Tools 求解异常，本批降级为回溯求解");
            } catch (Throwable t) {
                log.error("OR-Tools 求解异常，本批降级为回溯求解", t);
            }
        }
        return backtracking.solve(requests, rooms, blocked);
    }

    /** 合法性工具：判断申请能否分配给某房间（硬约束的候选判定，供各求解器共用）。 */
    public static boolean candidate(Request request, Room room, List<Block> blocked) {
        if (room.capacity() != null && request.attendees() > room.capacity()) {
            return false;
        }
        if (!request.acceptSwap() && !room.id().equals(request.originalRoomId())) {
            return false;
        }
        for (Block block : blocked) {
            if (block.roomId().equals(room.id())
                    && block.startAt() < request.endAt() && block.endAt() > request.startAt()) {
                return false;
            }
        }
        return true;
    }

    /** 兜底求解器：按（优先级降序，提交时间升序）贪心，优先原选房间再其他候选房间。 */
    @Slf4j
    public static class BacktrackingAllocationSolver implements AllocationSolver {

        @Override
        public Solution solve(List<Request> requests, List<Room> rooms, List<Block> blocked) {
            List<Request> ordered = new ArrayList<>(requests);
            ordered.sort(Comparator.comparingInt(Request::priority).reversed()
                    .thenComparingLong(Request::createdAt)
                    .thenComparing(Request::id));
            Map<String, List<Interval>> taken = new HashMap<>();
            Map<String, String> assignment = new HashMap<>();
            for (Request request : ordered) {
                List<Room> candidates = new ArrayList<>();
                for (Room room : rooms) {
                    if (!candidate(request, room, blocked)) {
                        continue;
                    }
                    if (request.originalRoomId().equals(room.id())) {
                        candidates.add(0, room);
                    } else {
                        candidates.add(room);
                    }
                }
                for (Room room : candidates) {
                    if (!overlaps(taken.getOrDefault(room.id(), List.of()), request.startAt(), request.endAt())) {
                        assignment.put(request.id(), room.id());
                        taken.computeIfAbsent(room.id(), k -> new ArrayList<>())
                                .add(new Interval(request.startAt(), request.endAt()));
                        break;
                    }
                }
            }
            return new Solution(assignment, "BACKTRACKING");
        }

        private boolean overlaps(List<Interval> intervals, long start, long end) {
            for (Interval interval : intervals) {
                if (interval.start() < end && interval.end() > start) {
                    return true;
                }
            }
            return false;
        }

        private record Interval(long start, long end) {
        }
    }
}

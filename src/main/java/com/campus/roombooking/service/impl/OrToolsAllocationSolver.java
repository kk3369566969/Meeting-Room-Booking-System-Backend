package com.campus.roombooking.service.impl;

import com.campus.roombooking.service.AllocationSolver;
import com.google.ortools.Loader;
import com.google.ortools.sat.BoolVar;
import com.google.ortools.sat.CpModel;
import com.google.ortools.sat.CpSolver;
import com.google.ortools.sat.CpSolverStatus;
import com.google.ortools.sat.Literal;
import com.google.ortools.sat.LinearArgument;
import com.google.ortools.sat.LinearExpr;
import lombok.extern.slf4j.Slf4j;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

/**
 * OR-Tools CP-SAT 分配求解器（设计说明 §6）。
 *
 * <p>分层目标（多次求解逐层固定最优值，避免权重串级让低优先级意外压过高优先级）：
 * ① 最大化高优先级申请成功数；② 固定①后最大化低优先级成功数；
 * ③ 固定①②后，同优先级内按提交先后加权，尽量让早提交者保留原选房间。</p>
 *
 * <p>求解时限 2 秒；返回 FEASIBLE（未证明最优）时如实记录状态，不宣称全局最优；
 * INFEASIBLE / 异常返回 null 由上层降级到回溯求解。</p>
 */
@Slf4j
public class OrToolsAllocationSolver implements AllocationSolver {

    private static final double TIME_LIMIT_SECONDS = 2.0;

    private volatile boolean loaded;

    /** 原生库探测；失败返回 false（上层将降级到回溯求解）。 */
    public boolean probe() {
        if (!loaded) {
            try {
                Loader.loadNativeLibraries();
                loaded = true;
            } catch (Throwable t) {
                log.warn("OR-Tools 原生库加载失败：{}", t.toString());
                return false;
            }
        }
        return true;
    }

    @Override
    public Solution solve(List<Request> requests, List<Room> rooms, List<Block> blocked) {
        if (requests == null || requests.isEmpty()) {
            return new Solution(new HashMap<>(), "OR_TOOLS:EMPTY");
        }
        // 申请按提交时间升序排定同优先级内的先后（tie-break 权重依据）
        List<Request> ordered = new ArrayList<>(requests);
        ordered.sort(Comparator.comparingLong(Request::createdAt).thenComparing(Request::id));

        // 每个申请的候选房间
        List<List<Room>> candidates = new ArrayList<>();
        for (Request request : ordered) {
            List<Room> list = new ArrayList<>();
            for (Room room : rooms) {
                if (AllocationSolverRouter.candidate(request, room, blocked)) {
                    list.add(room);
                }
            }
            candidates.add(list);
        }

        CpModel model = new CpModel();
        // x[i][j]：第 i 个申请分到候选列表第 j 个房间
        List<List<BoolVar>> x = new ArrayList<>();
        for (int i = 0; i < ordered.size(); i++) {
            List<BoolVar> vars = new ArrayList<>();
            for (Room room : candidates.get(i)) {
                vars.add(model.newBoolVar("x_" + i + "_" + room.id()));
            }
            x.add(vars);
            if (!vars.isEmpty()) {
                // 硬约束 1：每个申请至多一个房间
                model.addLessOrEqual(LinearExpr.sum(vars.toArray(new LinearArgument[0])), 1);
            }
        }

        // 硬约束 3/4：同房间重叠的申请不能同时分到该房间（已确认占用/停用已在候选判定里排除）
        for (Room room : rooms) {
            List<int[]> overlappingPairs = new ArrayList<>();
            List<Integer> usersOfRoom = new ArrayList<>();
            for (int i = 0; i < ordered.size(); i++) {
                for (int j = 0; j < candidates.get(i).size(); j++) {
                    if (candidates.get(i).get(j).id().equals(room.id())) {
                        usersOfRoom.add(i);
                        break;
                    }
                }
            }
            for (int a = 0; a < usersOfRoom.size(); a++) {
                for (int b = a + 1; b < usersOfRoom.size(); b++) {
                    Request ra = ordered.get(usersOfRoom.get(a));
                    Request rb = ordered.get(usersOfRoom.get(b));
                    if (ra.startAt() < rb.endAt() && rb.startAt() < ra.endAt()) {
                        overlappingPairs.add(new int[]{usersOfRoom.get(a), usersOfRoom.get(b)});
                    }
                }
            }
            for (int[] pair : overlappingPairs) {
                BoolVar va = varOf(x.get(pair[0]), candidates.get(pair[0]), room.id());
                BoolVar vb = varOf(x.get(pair[1]), candidates.get(pair[1]), room.id());
                if (va != null && vb != null) {
                    model.addBoolOr(new Literal[]{va.not(), vb.not()});
                }
            }
        }

        // 分层目标：按批次中出现的优先级档位分组（高 → 低，任意档数；如 10 / 8 / 5）
        Map<Integer, List<BoolVar>> assignedByPriority = new java.util.TreeMap<>(Comparator.reverseOrder());
        int[] rankInPriority = new int[ordered.size()];
        Map<Integer, Integer> priorityCounts = new HashMap<>();
        for (int i = 0; i < ordered.size(); i++) {
            Request request = ordered.get(i);
            rankInPriority[i] = priorityCounts.merge(request.priority(), 1, Integer::sum);
            List<BoolVar> assigned = x.get(i);
            if (assigned.isEmpty()) {
                continue;
            }
            LinearExpr sum = LinearExpr.sum(assigned.toArray(new LinearArgument[0]));
            BoolVar assignedVar = model.newBoolVar("assigned_" + i);
            model.addEquality(sum, assignedVar);
            assignedByPriority.computeIfAbsent(request.priority(), k -> new ArrayList<>()).add(assignedVar);
        }
        // 第 3 层权重：保留原选（同优先级内越早提交权重越大）+ 容量适配（优先刚好够用的房间）
        // + 房间序号的固定小偏好（等值解时确定选房结果，与房间列表顺序一致）。
        Map<String, Integer> roomIndex = new HashMap<>();
        for (int k = 0; k < rooms.size(); k++) {
            roomIndex.put(rooms.get(k).id(), k);
        }
        List<LinearArgument> stage3Vars = new ArrayList<>();
        List<Long> stage3Weights = new ArrayList<>();
        for (int i = 0; i < ordered.size(); i++) {
            Request request = ordered.get(i);
            for (int j = 0; j < candidates.get(i).size(); j++) {
                Room room = candidates.get(i).get(j);
                long weight = 0;
                if (room.id().equals(request.originalRoomId())) {
                    int keepW = Math.max(1, priorityCounts.get(request.priority()) - rankInPriority[i]);
                    weight += keepW * 1000L;
                }
                int cap = room.capacity() == null ? 999 : room.capacity();
                weight += (500 - Math.min(cap, 500));
                weight += (50 - Math.min(roomIndex.getOrDefault(room.id(), 50), 50));
                stage3Vars.add(x.get(i).get(j));
                stage3Weights.add(weight);
            }
        }

        CpSolver solver = new CpSolver();
        solver.getParameters().setMaxTimeInSeconds(TIME_LIMIT_SECONDS);

        try {
            // 逐层：按优先级档位从高到低，每层最大化该档成功数后固定其最优值
            boolean allOptimal = true;
            for (List<BoolVar> levelVars : assignedByPriority.values()) {
                if (levelVars.isEmpty()) {
                    continue;
                }
                LinearExpr levelExpr = LinearExpr.sum(levelVars.toArray(new LinearArgument[0]));
                model.maximize(levelExpr);
                CpSolverStatus st = solver.solve(model);
                if (!usable(st)) {
                    return null;
                }
                allOptimal &= st == CpSolverStatus.OPTIMAL;
                model.addEquality(levelExpr, sumValues(solver, levelVars));
            }

            // 最后一层：固定各档数量后按保留原选 / 容量适配 / 房间序号的加权和择优
            if (!stage3Vars.isEmpty()) {
                long[] weights = stage3Weights.stream().mapToLong(Long::longValue).toArray();
                model.maximize(LinearExpr.weightedSum(stage3Vars.toArray(new LinearArgument[0]), weights));
                CpSolverStatus s3 = solver.solve(model);
                if (!usable(s3)) {
                    return null;
                }
                allOptimal &= s3 == CpSolverStatus.OPTIMAL;
            }

            Map<String, String> assignment = new HashMap<>();
            for (int i = 0; i < ordered.size(); i++) {
                List<BoolVar> vars = x.get(i);
                for (int j = 0; j < vars.size(); j++) {
                    if (solver.value(vars.get(j)) == 1) {
                        assignment.put(ordered.get(i).id(), candidates.get(i).get(j).id());
                        break;
                    }
                }
            }
            String statusText = allOptimal ? "OR_TOOLS:OPTIMAL" : "OR_TOOLS:FEASIBLE";
            return new Solution(assignment, statusText);
        } catch (Exception e) {
            log.error("CP-SAT 求解异常", e);
            return null;
        }
    }

    private boolean usable(CpSolverStatus status) {
        return status == CpSolverStatus.OPTIMAL || status == CpSolverStatus.FEASIBLE;
    }

    private long sumValues(CpSolver solver, List<BoolVar> vars) {
        long total = 0;
        for (BoolVar var : vars) {
            total += solver.value(var) == 1 ? 1 : 0;
        }
        return total;
    }

    private BoolVar varOf(List<BoolVar> vars, List<Room> candidateRooms, String roomId) {
        for (int j = 0; j < candidateRooms.size(); j++) {
            if (candidateRooms.get(j).id().equals(roomId)) {
                return vars.get(j);
            }
        }
        return null;
    }
}

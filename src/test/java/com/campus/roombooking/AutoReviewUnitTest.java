package com.campus.roombooking;

import com.campus.roombooking.common.util.TimeUtils;
import com.campus.roombooking.service.AllocationSolver;
import com.campus.roombooking.service.PurposeClassifier;
import com.campus.roombooking.service.impl.OrToolsAllocationSolver;
import com.campus.roombooking.service.impl.PurposeClassifierImpl;
import org.junit.jupiter.api.Test;
import tools.jackson.databind.ObjectMapper;

import java.time.OffsetDateTime;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * 自动审核核心纯逻辑单测：批次时间、理由识别、CP-SAT 分层目标与硬约束。
 */
class AutoReviewUnitTest {

    @Test
    void batchTimeMath() {
        long t = at(2026, 12, 16, 10, 0);
        assertEquals(t, TimeUtils.floorBatchAt(t));
        assertEquals(at(2026, 12, 16, 10, 15), TimeUtils.nextBatchAt(t));
        assertEquals(at(2026, 12, 16, 10, 15), TimeUtils.nextBatchAt(t + 1));
        assertEquals(t, TimeUtils.nextBatchAt(t - 1));
        assertEquals(t, TimeUtils.floorBatchAt(t + 14 * 60_000L + 59_999));
        assertEquals("b202612161000", TimeUtils.batchIdOf(t));
        assertEquals(t, TimeUtils.parseBatchId("b202612161000"));
    }

    @Test
    void purposeClassificationTable() {
        PurposeClassifier classifier = new PurposeClassifierImpl(new ObjectMapper());
        PurposeClassifier.Result r1 = classifier.classify("2024 级 1 班召开班会，讨论班级事务");
        assertEquals(PurposeClassifier.CATEGORY_CLASS_MEETING, r1.category());
        assertEquals(10, r1.priority());
        assertTrue(r1.known());

        PurposeClassifier.Result r2 = classifier.classify("课程小组拍摄作业展示视频");
        assertEquals(PurposeClassifier.CATEGORY_HOMEWORK_FILM, r2.category());
        assertEquals(5, r2.priority());

        // 含糊短文本 → 未知
        assertEquals(PurposeClassifier.CATEGORY_UNKNOWN, classifier.classify("开会").category());
        assertEquals(PurposeClassifier.CATEGORY_UNKNOWN, classifier.classify("拍摄").category());
        assertEquals(PurposeClassifier.CATEGORY_UNKNOWN, classifier.classify("学习").category());
        // 多义 → 未知
        assertEquals(PurposeClassifier.CATEGORY_UNKNOWN, classifier.classify("班会和作业拍摄，具体待定").category());
        // 不在范围内 → 未知（不直接拒绝）
        assertEquals(PurposeClassifier.CATEGORY_UNKNOWN, classifier.classify("学术报告分享会").category());
        // 空白 → 未知
        assertEquals(PurposeClassifier.CATEGORY_UNKNOWN, classifier.classify("  ").category());
        assertEquals(PurposeClassifier.CATEGORY_UNKNOWN, classifier.classify(null).category());
        // 规则版本随结果返回
        assertFalse(r1.ruleVersion().isBlank());
    }

    @Test
    void declaredPurposeTypeRouting() {
        PurposeClassifier classifier = new PurposeClassifierImpl(new ObjectMapper());
        // 声明班会：即使只写“班会”也按高优先级自动审核
        PurposeClassifier.Result declared = classifier.classify("班会", "class_meeting");
        assertEquals(PurposeClassifier.CATEGORY_CLASS_MEETING, declared.category());
        assertEquals(10, declared.priority());
        assertFalse(declared.spotCheck());
        // 声明与文本完全不符：仍自动审核，但打抽查标记
        PurposeClassifier.Result mismatch = classifier.classify("随便写点什么", "class_meeting");
        assertEquals(10, mismatch.priority());
        assertTrue(mismatch.spotCheck());
        // 声明作业拍摄 + 模板文本：低优先级、无抽查
        PurposeClassifier.Result film = classifier.classify("课程小组拍摄作业展示视频", "homework_film");
        assertEquals(PurposeClassifier.CATEGORY_HOMEWORK_FILM, film.category());
        assertEquals(5, film.priority());
        assertFalse(film.spotCheck());
        // 声明其他：转人工
        PurposeClassifier.Result other = classifier.classify("学院例会", "other");
        assertFalse(other.known());
        assertNull(other.priority());
        // 未声明：旧规则兜底，行为不变
        assertEquals(PurposeClassifier.CATEGORY_CLASS_MEETING,
                classifier.classify("2024 级 1 班召开班会，讨论班级事务").category());
        assertEquals(PurposeClassifier.CATEGORY_UNKNOWN, classifier.classify("班会").category());
    }

    @Test
    void newCategoriesDeclared() {
        PurposeClassifier classifier = new PurposeClassifierImpl(new ObjectMapper());
        PurposeClassifier.Result league = classifier.classify("xxx部门会议使用", "league_meeting");
        assertEquals("league_meeting", league.category());
        assertEquals(8, league.priority());
        assertFalse(league.spotCheck());
        PurposeClassifier.Result academic = classifier.classify("xxx部门会议使用", "academic_meeting");
        assertEquals("academic_meeting", academic.category());
        assertEquals(10, academic.priority());
        assertFalse(academic.spotCheck());
        // 声明学术会议但文本完全不相关 → 抽查标记
        assertTrue(classifier.classify("随便写点", "academic_meeting").spotCheck());
    }

    @Test
    void solverMultiTierPriority() {
        OrToolsAllocationSolver solver = new OrToolsAllocationSolver();
        if (!solver.probe()) {
            return;
        }
        List<AllocationSolver.Room> rooms = List.of(new AllocationSolver.Room("A", 10));
        long s = at(2026, 12, 17, 14, 0);
        long e = at(2026, 12, 17, 15, 0);
        List<AllocationSolver.Request> three = List.of(
                new AllocationSolver.Request("拍摄5", s, e, 5, "A", false, 5, 1000L),
                new AllocationSolver.Request("团学8", s, e, 5, "A", false, 8, 2000L),
                new AllocationSolver.Request("学术10", s, e, 5, "A", false, 10, 3000L));
        AllocationSolver.Solution solution = solver.solve(three, rooms, List.of());
        assertEquals("A", solution.assignment().get("学术10"));
        assertNull(solution.assignment().get("团学8"));
        assertNull(solution.assignment().get("拍摄5"));
        List<AllocationSolver.Request> two = List.of(
                new AllocationSolver.Request("拍摄5", s, e, 5, "A", false, 5, 1000L),
                new AllocationSolver.Request("团学8", s, e, 5, "A", false, 8, 2000L));
        AllocationSolver.Solution solution2 = solver.solve(two, rooms, List.of());
        assertEquals("A", solution2.assignment().get("团学8"));
        assertNull(solution2.assignment().get("拍摄5"));
    }

    @Test
    void solverSwapsEarlierToFitLater() {
        OrToolsAllocationSolver solver = new OrToolsAllocationSolver();
        if (!solver.probe()) {
            return; // 原生库不可用环境跳过（由回溯兜底，不保证总量最优）
        }
        List<AllocationSolver.Room> rooms = List.of(
                new AllocationSolver.Room("A", 10), new AllocationSolver.Room("B", 10));
        long s = at(2026, 12, 17, 14, 0);
        long e = at(2026, 12, 17, 15, 0);
        // 甲 10:01 提交，同意换房，想要 A；乙 10:02 提交，不同意换房，想要 A。
        // 总量优先：甲→B，乙→A，两人都成功。
        List<AllocationSolver.Request> requests = List.of(
                new AllocationSolver.Request("甲", s, e, 5, "A", true, 10, 1000L),
                new AllocationSolver.Request("乙", s, e, 5, "A", false, 10, 2000L));
        AllocationSolver.Solution solution = solver.solve(requests, rooms, List.of());
        assertEquals("B", solution.assignment().get("甲"));
        assertEquals("A", solution.assignment().get("乙"));
    }

    @Test
    void solverPriorityLayering() {
        OrToolsAllocationSolver solver = new OrToolsAllocationSolver();
        if (!solver.probe()) {
            return;
        }
        List<AllocationSolver.Room> rooms = List.of(new AllocationSolver.Room("A", 10));
        long s = at(2026, 12, 17, 14, 0);
        long e = at(2026, 12, 17, 15, 0);
        // 作业拍摄（低）先提交，班会（高）后提交，同房间同时段：高优先级必须赢
        List<AllocationSolver.Request> requests = List.of(
                new AllocationSolver.Request("低", s, e, 5, "A", false, 5, 1000L),
                new AllocationSolver.Request("高", s, e, 5, "A", false, 10, 2000L));
        AllocationSolver.Solution solution = solver.solve(requests, rooms, List.of());
        assertEquals("A", solution.assignment().get("高"));
        assertNull(solution.assignment().get("低"));
    }

    @Test
    void solverAdjacentTimesDoNotConflict() {
        OrToolsAllocationSolver solver = new OrToolsAllocationSolver();
        if (!solver.probe()) {
            return;
        }
        List<AllocationSolver.Room> rooms = List.of(new AllocationSolver.Room("A", 10));
        long s = at(2026, 12, 17, 14, 0);
        long m = at(2026, 12, 17, 15, 0);
        long e = at(2026, 12, 17, 16, 0);
        List<AllocationSolver.Request> requests = List.of(
                new AllocationSolver.Request("前", s, m, 5, "A", false, 10, 1000L),
                new AllocationSolver.Request("后", m, e, 5, "A", false, 10, 2000L));
        AllocationSolver.Solution solution = solver.solve(requests, rooms, List.of());
        assertEquals("A", solution.assignment().get("前"));
        assertEquals("A", solution.assignment().get("后"));
    }

    @Test
    void solverRespectsCapacityBlocksAndSwapConsent() {
        OrToolsAllocationSolver solver = new OrToolsAllocationSolver();
        if (!solver.probe()) {
            return;
        }
        List<AllocationSolver.Room> rooms = List.of(
                new AllocationSolver.Room("小", 10), new AllocationSolver.Room("大", 40));
        long s = at(2026, 12, 17, 14, 0);
        long e = at(2026, 12, 17, 15, 0);
        // 20 人只能进"大"；"大"被停用区间占用 → 未分配
        List<AllocationSolver.Block> blocked = List.of(new AllocationSolver.Block("大", s, e));
        List<AllocationSolver.Request> requests = List.of(
                new AllocationSolver.Request("人多的", s, e, 20, "小", true, 10, 1000L));
        AllocationSolver.Solution solution = solver.solve(requests, rooms, blocked);
        assertNull(solution.assignment().get("人多的"));
        // 不同意换房只能原选房间
        AllocationSolver.Solution noSwap = solver.solve(List.of(
                new AllocationSolver.Request("不换房的", s, e, 5, "小", false, 10, 1000L)), rooms, blocked);
        assertEquals("小", noSwap.assignment().get("不换房的"));
    }

    private long at(int y, int mo, int d, int h, int mi) {
        return OffsetDateTime.of(y, mo, d, h, mi, 0, 0, TimeUtils.BEIJING).toInstant().toEpochMilli();
    }
}

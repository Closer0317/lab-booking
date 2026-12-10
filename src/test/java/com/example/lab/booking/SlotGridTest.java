package com.example.lab.booking;

import com.example.lab.common.BizException;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * 时段栅格是所有防双订逻辑的地基，边界必须钉死。
 * 这里不启动 Spring，纯函数直接测。
 */
class SlotGridTest {

    private final SlotGrid grid = new SlotGrid(30, 8, 22);
    private final LocalDate day = LocalDate.of(2026, 12, 11);

    @Test
    @DisplayName("一天 28 格，首格 08:00，末格 21:30")
    void slotsPerDay() {
        List<LocalDateTime> slots = grid.slotsOfDay(day);
        assertEquals(28, slots.size());
        assertEquals(LocalDateTime.of(2026, 12, 11, 8, 0), slots.get(0));
        assertEquals(LocalDateTime.of(2026, 12, 11, 21, 30), slots.get(27));
        assertEquals(28, grid.getSlotsPerDay());
    }

    @Test
    @DisplayName("整格对齐：分钟能被 30 整除，且秒和纳秒为 0")
    void alignment() {
        assertTrue(grid.isAligned(LocalDateTime.of(2026, 12, 11, 9, 0)));
        assertTrue(grid.isAligned(LocalDateTime.of(2026, 12, 11, 9, 30)));
        assertFalse(grid.isAligned(LocalDateTime.of(2026, 12, 11, 9, 15)));
        assertFalse(grid.isAligned(LocalDateTime.of(2026, 12, 11, 9, 0, 30)));
        assertFalse(grid.isAligned(LocalDateTime.of(2026, 12, 11, 9, 0, 0, 1)));
        assertFalse(grid.isAligned(null));
    }

    @Test
    @DisplayName("工作时段含左端点、不含右端点")
    void openHours() {
        assertTrue(grid.isWithinOpenHours(LocalDateTime.of(2026, 12, 11, 8, 0)));
        assertTrue(grid.isWithinOpenHours(LocalDateTime.of(2026, 12, 11, 21, 30)));
        assertFalse(grid.isWithinOpenHours(LocalDateTime.of(2026, 12, 11, 7, 30)));
        assertFalse(grid.isWithinOpenHours(LocalDateTime.of(2026, 12, 11, 22, 0)));
    }

    @Test
    @DisplayName("09:00-10:00 切成两格")
    void twoHour() {
        List<LocalDateTime> slots = grid.slotsOf(
                LocalDateTime.of(2026, 12, 11, 9, 0),
                LocalDateTime.of(2026, 12, 11, 10, 0));
        assertEquals(2, slots.size());
        assertEquals(LocalDateTime.of(2026, 12, 11, 9, 0), slots.get(0));
        assertEquals(LocalDateTime.of(2026, 12, 11, 9, 30), slots.get(1));
    }

    @Test
    @DisplayName("11:00-14:00 切成 6 格")
    void threeHour() {
        assertEquals(6, grid.slotsOf(
                LocalDateTime.of(2026, 12, 11, 11, 0),
                LocalDateTime.of(2026, 12, 11, 14, 0)).size());
    }

    @Test
    @DisplayName("空值 / 反向区间被拒")
    void badRange() {
        BizException e1 = assertThrows(BizException.class, () -> grid.slotsOf(null, null));
        assertTrue(e1.getMessage().contains("请选择"));
        BizException e2 = assertThrows(BizException.class, () -> grid.slotsOf(
                LocalDateTime.of(2026, 12, 11, 10, 0),
                LocalDateTime.of(2026, 12, 11, 10, 0)));
        assertTrue(e2.getMessage().contains("晚于"));
    }

    @Test
    @DisplayName("未对齐到 30 分钟被拒")
    void notAligned() {
        BizException e = assertThrows(BizException.class, () -> grid.slotsOf(
                LocalDateTime.of(2026, 12, 11, 9, 10),
                LocalDateTime.of(2026, 12, 11, 10, 0)));
        assertTrue(e.getMessage().contains("对齐"));
    }

    @Test
    @DisplayName("早于开门、晚于关门被拒")
    void outOfHours() {
        BizException e1 = assertThrows(BizException.class, () -> grid.slotsOf(
                LocalDateTime.of(2026, 12, 11, 7, 0),
                LocalDateTime.of(2026, 12, 11, 8, 0)));
        assertTrue(e1.getMessage().contains("不在实验时段"));
        BizException e2 = assertThrows(BizException.class, () -> grid.slotsOf(
                LocalDateTime.of(2026, 12, 11, 21, 30),
                LocalDateTime.of(2026, 12, 11, 22, 30)));
        assertTrue(e2.getMessage().contains("超出实验时段"));
    }

    @Test
    @DisplayName("结束时间正好 22:00 是允许的")
    void endAtCloseHour() {
        assertEquals(1, grid.slotsOf(
                LocalDateTime.of(2026, 12, 11, 21, 30),
                LocalDateTime.of(2026, 12, 11, 22, 0)).size());
    }

    @Test
    @DisplayName("跨日被拒")
    void crossDay() {
        BizException e = assertThrows(BizException.class, () -> grid.slotsOf(
                LocalDateTime.of(2026, 12, 11, 21, 30),
                LocalDateTime.of(2026, 12, 12, 9, 0)));
        assertTrue(e.getMessage().contains("跨"));
    }

    @Test
    @DisplayName("重叠判定：端点相接不算重叠")
    void overlaps() {
        LocalDateTime a0 = LocalDateTime.of(2026, 12, 11, 9, 0);
        LocalDateTime a1 = LocalDateTime.of(2026, 12, 11, 10, 0);
        LocalDateTime b0 = LocalDateTime.of(2026, 12, 11, 10, 0);
        LocalDateTime b1 = LocalDateTime.of(2026, 12, 11, 11, 0);
        assertFalse(SlotGrid.overlaps(a0, a1, b0, b1));
        assertTrue(SlotGrid.overlaps(a0, a1, LocalDateTime.of(2026, 12, 11, 9, 30),
                LocalDateTime.of(2026, 12, 11, 10, 30)));
        assertTrue(SlotGrid.overlaps(a0, a1, LocalDateTime.of(2026, 12, 11, 8, 0),
                LocalDateTime.of(2026, 12, 11, 9, 1)));
    }

    @Test
    @DisplayName("构造参数不合法直接崩，避免带着错误配置启动")
    void badConfig() {
        assertThrows(IllegalArgumentException.class, () -> new SlotGrid(45, 8, 22));
        assertThrows(IllegalArgumentException.class, () -> new SlotGrid(30, 22, 8));
    }
}

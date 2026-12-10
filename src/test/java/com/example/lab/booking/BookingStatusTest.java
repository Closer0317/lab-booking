package com.example.lab.booking;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * 状态机：把「哪些迁移合法」写死在枚举里，接口层只管调用。
 */
class BookingStatusTest {

    @Test
    @DisplayName("待审批只能走向 通过 / 驳回 / 取消")
    void pendingTransitions() {
        assertTrue(BookingStatus.PENDING.canTransitionTo(BookingStatus.APPROVED));
        assertTrue(BookingStatus.PENDING.canTransitionTo(BookingStatus.REJECTED));
        assertTrue(BookingStatus.PENDING.canTransitionTo(BookingStatus.CANCELED));
        assertFalse(BookingStatus.PENDING.canTransitionTo(BookingStatus.CHECKED_IN));
        assertFalse(BookingStatus.PENDING.canTransitionTo(BookingStatus.COMPLETED));
        assertFalse(BookingStatus.PENDING.canTransitionTo(BookingStatus.NO_SHOW));
    }

    @Test
    @DisplayName("已通过的预约可以签到 / 取消 / 爽约，但不能直接完成")
    void approvedTransitions() {
        assertTrue(BookingStatus.APPROVED.canTransitionTo(BookingStatus.CHECKED_IN));
        assertTrue(BookingStatus.APPROVED.canTransitionTo(BookingStatus.CANCELED));
        assertTrue(BookingStatus.APPROVED.canTransitionTo(BookingStatus.NO_SHOW));
        assertFalse(BookingStatus.APPROVED.canTransitionTo(BookingStatus.COMPLETED));
        assertFalse(BookingStatus.APPROVED.canTransitionTo(BookingStatus.REJECTED));
    }

    @Test
    @DisplayName("使用中只能完成，不能取消")
    void checkedInTransitions() {
        assertTrue(BookingStatus.CHECKED_IN.canTransitionTo(BookingStatus.COMPLETED));
        assertFalse(BookingStatus.CHECKED_IN.canTransitionTo(BookingStatus.CANCELED));
        assertFalse(BookingStatus.CHECKED_IN.canTransitionTo(BookingStatus.NO_SHOW));
    }

    @Test
    @DisplayName("终态不可再迁移")
    void terminalStates() {
        for (BookingStatus t : BookingStatus.values()) {
            assertFalse(BookingStatus.COMPLETED.canTransitionTo(t));
            assertFalse(BookingStatus.CANCELED.canTransitionTo(t));
            assertFalse(BookingStatus.REJECTED.canTransitionTo(t));
            assertFalse(BookingStatus.NO_SHOW.canTransitionTo(t));
        }
    }

    @Test
    @DisplayName("只有 待审批/已通过/使用中 占着时段")
    void occupiesSlots() {
        assertTrue(BookingStatus.PENDING.occupiesSlots());
        assertTrue(BookingStatus.APPROVED.occupiesSlots());
        assertTrue(BookingStatus.CHECKED_IN.occupiesSlots());
        assertFalse(BookingStatus.COMPLETED.occupiesSlots());
        assertFalse(BookingStatus.CANCELED.occupiesSlots());
        assertFalse(BookingStatus.REJECTED.occupiesSlots());
        assertFalse(BookingStatus.NO_SHOW.occupiesSlots());
    }
}
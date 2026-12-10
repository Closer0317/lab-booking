package com.example.lab.booking;

/**
 * 预约状态机。允许的迁移只有：
 *   PENDING    → APPROVED / REJECTED / CANCELED
 *   APPROVED   → CHECKED_IN / CANCELED / NO_SHOW
 *   CHECKED_IN → COMPLETED
 * 其余（比如 CANCELED → APPROVED、NO_SHOW → CHECKED_IN）全部拒绝。
 * 把迁移写进一个枚举方法，而不是散落在各个接口里 —— 否则迟早出现
 * 「已签到的预约被取消」这种没法解释的数据。
 */
public enum BookingStatus {
    /** 待审批：贵重设备提交后的初始状态，同样占用时段 */
    PENDING,
    /** 已通过：可以等到时间签到 */
    APPROVED,
    /** 已签到：学生到场核销成功，设备正在被使用 */
    CHECKED_IN,
    /** 已完成：用完并核销完成，按时守信会加分 */
    COMPLETED,
    /** 已取消：用户主动放弃，释放时段 */
    CANCELED,
    /** 已驳回：管理员拒绝，释放时段 */
    REJECTED,
    /** 爽约：到点没签到，扣信用分 */
    NO_SHOW;

    /** 是否仍然占着时段（取消、驳回、完成之后才释放） */
    public boolean occupiesSlots() {
        return this == PENDING || this == APPROVED || this == CHECKED_IN;
    }

    public boolean canTransitionTo(BookingStatus target) {
        return switch (this) {
            case PENDING -> target == APPROVED || target == REJECTED || target == CANCELED;
            case APPROVED -> target == CHECKED_IN || target == CANCELED || target == NO_SHOW;
            case CHECKED_IN -> target == COMPLETED;
            case COMPLETED, CANCELED, REJECTED, NO_SHOW -> false;
        };
    }
}
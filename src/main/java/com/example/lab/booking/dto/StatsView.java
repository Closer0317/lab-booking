package com.example.lab.booking.dto;

/**
 * 运营看板数据。
 * utilizationPercent 是"本周已被占用的格 / 本周可用格"，按全部可预约设备算 ——
 * 这是实验室管理员真正关心的数字（设备买来闲置比买贵更浪费）。
 */
public record StatsView(
        long equipmentCount,
        long frozenCount,
        long totalBookings,
        long pendingApprovals,
        long todayBookings,
        long noShowCount,
        long weekOccupiedSlots,
        long weekCapacitySlots,
        int utilizationPercent,
        long activeUsers,
        double averageCredit) {
}
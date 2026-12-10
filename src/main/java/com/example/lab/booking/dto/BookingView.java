package com.example.lab.booking.dto;

import java.time.LocalDateTime;

/**
 * 预约单的对外视图：把设备名、预约人昵称一起带上。
 * 前端只发一次请求就能渲染列表，不用为每条预约再查两次接口（N+1 请求）。
 */
public record BookingView(
        Long id,
        Long equipmentId,
        String equipmentCode,
        String equipmentName,
        String location,
        Long userId,
        String ownerName,
        LocalDateTime startTime,
        LocalDateTime endTime,
        String purpose,
        String status,
        String statusText,
        String rejectReason,
        boolean mine,
        boolean requiresApproval,
        LocalDateTime createdAt) {
}
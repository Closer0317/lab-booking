package com.example.lab.booking.dto;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;

import java.time.LocalDateTime;

/**
 * 新建预约请求。
 * 时间用 ISO 本地时间（2026-12-10T09:00:00），不传时区 ——
 * 这是个单校区的实验室系统，全校都在同一时区，传时区只会制造"到底按谁的时间算"的歧义。
 */
public record CreateBookingRequest(
        @NotNull(message = "请选择设备") Long equipmentId,
        @NotNull(message = "请选择开始时间") LocalDateTime start,
        @NotNull(message = "请选择结束时间") LocalDateTime end,
        @NotBlank(message = "请填写实验用途")
        @Size(max = 200, message = "用途不能超过 200 字") String purpose) {
}
package com.example.lab.booking.dto;

import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.List;

/**
 * 某台设备某一天的排期。
 *
 * slots 是"格"（渲染时间轴骨架，28 个半小时格），bookings 是"块"（谁从几点到几点）。
 * 两者都给：前端画格子用 slots，画色块和 tooltip 用 bookings，
 * 这样"把相邻同一次预约的格子染成一块"这种展示逻辑留在前端，服务端不重复算。
 */
public record ScheduleView(
        LocalDate date,
        Long equipmentId,
        String equipmentName,
        String equipmentCode,
        int openHour,
        int closeHour,
        int slotMinutes,
        boolean frozen,
        List<SlotCell> slots,
        List<SlotBlock> bookings) {

    public enum SlotState {
        /** 空闲可约 */
        FREE,
        /** 被别人的预约占用 */
        TAKEN,
        /** 被我自己的预约占用 */
        MINE,
        /** 待审批（别人） */
        PENDING_OTHER
    }

    public record SlotCell(LocalDateTime start, String label, SlotState state, Long bookingId) {
    }

    public record SlotBlock(Long id, String ownerName, LocalDateTime start, LocalDateTime end,
                            String status, String purpose, boolean mine) {
    }
}
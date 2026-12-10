package com.example.lab.booking;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.Index;
import jakarta.persistence.Table;
import jakarta.persistence.UniqueConstraint;
import lombok.Data;

import java.time.LocalDateTime;

/**
 * 时段格 —— 整个并发防双订的支点。
 *
 * 一行代表「某台设备的某个半小时被占用了」。唯一约束 (equipment_id, slot_start)
 * 由数据库保证：两个请求同时抢同一格，第二个 INSERT 必然抛唯一键冲突，
 * 业务层把它翻译成 409「该时段刚被抢走了」，而不是两条重叠预约都写进去。
 *
 * 为什么不用数据库的时间区间排斥约束（PostgreSQL 的 EXCLUDE USING gist）：
 * MySQL/H2 不支持；即在 PG 上也要额外装 btree_gist 扩展，可移植性差。
 * 用格 + 唯一索引的代价是时间粒度固定为半小时，好处是任何关系型数据库都能跑。
 */
@Data
@Entity
@Table(name = "booking_slot",
        uniqueConstraints = @UniqueConstraint(name = "uk_slot_equipment_start",
                columnNames = {"equipmentId", "slotStart"}),
        indexes = @Index(name = "idx_slot_start", columnList = "slotStart"))
public class BookingSlot {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(nullable = false)
    private Long equipmentId;

    /** 这一格的起点，必须落在整格线上 */
    @Column(nullable = false)
    private LocalDateTime slotStart;

    @Column(nullable = false)
    private Long bookingId;

    public static BookingSlot of(Long equipmentId, LocalDateTime slotStart, Long bookingId) {
        BookingSlot s = new BookingSlot();
        s.setEquipmentId(equipmentId);
        s.setSlotStart(slotStart);
        s.setBookingId(bookingId);
        return s;
    }
}
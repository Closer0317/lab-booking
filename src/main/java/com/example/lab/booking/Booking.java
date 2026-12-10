package com.example.lab.booking;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.Index;
import jakarta.persistence.Table;
import jakarta.persistence.Version;
import lombok.Data;

import java.time.LocalDateTime;

/**
 * 预约单。这里是"业务视图"：谁、用哪台设备、从几点到几点、什么用途、什么状态。
 *
 * 并发控制交给两层：
 *  1. 新建时同设备同格的唯一索引（booking_slot）挡住并发的重复占用；
 *  2. 状态变更用 @Version 乐观锁，挡住"两个人同时审批/同时签到"导致的重复扣分。
 */
@Data
@Entity
@Table(name = "booking", indexes = {
        @Index(name = "idx_booking_user", columnList = "userId"),
        @Index(name = "idx_booking_equipment", columnList = "equipmentId"),
        @Index(name = "idx_booking_status_time", columnList = "status,startTime")
})
public class Booking {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(nullable = false)
    private Long equipmentId;

    @Column(nullable = false)
    private Long userId;

    @Column(nullable = false)
    private LocalDateTime startTime;

    /** 不含右端点：09:00–10:00 表示 09:00、09:30 两格 */
    @Column(nullable = false)
    private LocalDateTime endTime;

    @Column(nullable = false, length = 200)
    private String purpose;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false, length = 16)
    private BookingStatus status;

    @Column(length = 200)
    private String rejectReason;

    @Column(nullable = false)
    private LocalDateTime createdAt;

    @Column(nullable = false)
    private LocalDateTime updatedAt;

    /** 乐观锁：状态变更必须基于最新版本，冲突时调用方重读再判断 */
    @Version
    private long version;
}
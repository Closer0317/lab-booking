package com.example.lab.booking;

import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.time.LocalDateTime;
import java.util.Collection;
import java.util.List;
import java.util.Optional;

public interface BookingRepository extends JpaRepository<Booking, Long> {

    Page<Booking> findByUserIdOrderByStartTimeDesc(Long userId, Pageable pageable);

    Page<Booking> findByUserIdAndStatusOrderByStartTimeDesc(Long userId, BookingStatus status, Pageable pageable);

    Page<Booking> findByStatusOrderByCreatedAtAsc(BookingStatus status, Pageable pageable);

    List<Booking> findByStatusAndStartTimeBefore(BookingStatus status, LocalDateTime time);

    Optional<Booking> findByIdAndUserId(Long id, Long userId);

    long countByStatus(BookingStatus status);

    long countByStartTimeBetween(LocalDateTime from, LocalDateTime to);

    /** 某设备在某时间窗内仍占用的预约（排期表把格映射回"谁的预约"） */
    @Query("""
            select b from Booking b
             where b.equipmentId = :equipmentId
               and b.status in :statuses
               and b.startTime < :to and b.endTime > :from
             order by b.startTime asc
            """)
    List<Booking> findActiveInRange(@Param("equipmentId") Long equipmentId,
                                    @Param("from") LocalDateTime from,
                                    @Param("to") LocalDateTime to,
                                    @Param("statuses") Collection<BookingStatus> statuses);

    /** 同一用户在同一时段是否已有别的预约（防止一个人同时占多台设备） */
    @Query("""
            select count(b) from Booking b
             where b.userId = :userId
               and b.status in :statuses
               and b.startTime < :end and b.endTime > :start
            """)
    long countUserOverlap(@Param("userId") Long userId,
                          @Param("start") LocalDateTime start,
                          @Param("end") LocalDateTime end,
                          @Param("statuses") Collection<BookingStatus> statuses);
}
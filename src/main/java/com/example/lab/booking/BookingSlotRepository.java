package com.example.lab.booking;

import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;
import org.springframework.transaction.annotation.Transactional;

import java.time.LocalDateTime;
import java.util.List;

public interface BookingSlotRepository extends JpaRepository<BookingSlot, Long> {

    /** 批量释放：取消/驳回/爽约/完成都要把占用的格删掉 */
    @Modifying
    @Transactional
    void deleteByBookingId(Long bookingId);

    List<BookingSlot> findByEquipmentIdAndSlotStartBetweenOrderBySlotStartAsc(
            Long equipmentId, LocalDateTime from, LocalDateTime to);

    boolean existsByEquipmentIdAndSlotStart(Long equipmentId, LocalDateTime slotStart);

    Page<BookingSlot> findByEquipmentId(Long equipmentId, Pageable pageable);

    @Query("select coalesce(count(s), 0) from BookingSlot s where s.equipmentId = :equipmentId "
            + "and s.slotStart >= :from and s.slotStart < :to")
    long countOccupied(@Param("equipmentId") Long equipmentId,
                       @Param("from") LocalDateTime from,
                       @Param("to") LocalDateTime to);

    @Query("select coalesce(count(s), 0) from BookingSlot s where s.slotStart >= :from and s.slotStart < :to")
    long countOccupiedInRange(@Param("from") LocalDateTime from, @Param("to") LocalDateTime to);
}
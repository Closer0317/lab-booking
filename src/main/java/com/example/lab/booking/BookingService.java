package com.example.lab.booking;

import com.example.lab.auth.AuthService;
import com.example.lab.auth.Role;
import com.example.lab.auth.User;
import com.example.lab.auth.UserRepository;
import com.example.lab.booking.dto.BookingView;
import com.example.lab.booking.dto.CreateBookingRequest;
import com.example.lab.booking.dto.ScheduleView;
import com.example.lab.booking.dto.StatsView;
import com.example.lab.common.BizException;
import com.example.lab.common.PageResult;
import com.example.lab.credit.CreditService;
import com.example.lab.equipment.Equipment;
import com.example.lab.equipment.EquipmentRepository;
import com.example.lab.equipment.EquipmentStatus;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Pageable;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Service;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.transaction.support.TransactionTemplate;

import java.time.Duration;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.Collection;
import java.util.Comparator;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.stream.Collectors;

/**
 * 预约核心服务。
 *
 * 这里最重要的是「并发正确性怎么保证」：
 *  - 时段重叠：把区间拆成格，唯一索引 (equipment_id, slot_start) 让数据库拒绝第二个写入者；
 *  - 状态变更：@Version 乐观锁，两个人同时审批同一条预约时只有一个能成功；
 *  - 信用分：与状态变更放在同一个事务里，绝不出现"判了爽约但没扣分"。
 *
 * 另外一个刻意的设计：create() 必须开事务（预约单 + 多行时段格是一个原子单元），
 * 这与文件网盘项目里"合并 I/O 故意不开事务"正好相反 —— 事务该不该开，
 * 取决于这段逻辑里是"多条写"还是"一次长 IO"。
 */
@Slf4j
@Service
@RequiredArgsConstructor
public class BookingService {

    private static final List<BookingStatus> OCCUPYING =
            List.of(BookingStatus.PENDING, BookingStatus.APPROVED, BookingStatus.CHECKED_IN);
    private static final DateTimeFormatter TIME_LABEL = DateTimeFormatter.ofPattern("HH:mm");

    private final BookingRepository bookingRepo;
    private final BookingSlotRepository slotRepo;
    private final EquipmentRepository equipmentRepo;
    private final UserRepository userRepo;
    private final CreditService creditService;
    private final AuthService authService;
    private final SlotGrid grid;
    private final PlatformTransactionManager txManager;

    @Value("${lab.max-hours-per-booking:4}")
    private int maxHoursPerBooking;

    @Value("${lab.max-advance-days:14}")
    private int maxAdvanceDays;

    @Value("${lab.check-in-grace-minutes:15}")
    private int checkInGraceMinutes;

    @Value("${lab.credit.late-cancel-window-hours:2}")
    private int lateCancelWindowHours;

    // ───────────────────────────── 预约创建 ─────────────────────────────

    @Transactional(rollbackFor = Exception.class)
    public BookingView create(Long userId, CreateBookingRequest req) {
        User user = requireUser(userId);
        creditService.assertCanBook(user);

        Equipment eq = equipmentRepo.findById(req.equipmentId())
                .orElseThrow(() -> BizException.notFound("设备不存在"));
        if (eq.getStatus() == EquipmentStatus.FROZEN) {
            throw BizException.conflict("设备「" + eq.getName() + "」正在维护，暂不可预约");
        }

        LocalDateTime start = req.start();
        LocalDateTime end = req.end();
        // 这一步把"格式 / 对齐 / 工作时段 / 跨天"全部校验掉，并返回要占用的格
        List<LocalDateTime> slots = grid.slotsOf(start, end);

        long minutes = Duration.between(start, end).toMinutes();
        if (minutes > maxHoursPerBooking * 60L) {
            throw BizException.badRequest("单次预约最长 " + maxHoursPerBooking + " 小时");
        }

        LocalDateTime now = LocalDateTime.now();
        if (start.isBefore(now.withSecond(0).withNano(0))) {
            throw BizException.badRequest("开始时间已经过去了，请选择之后的时段");
        }
        if (start.toLocalDate().isAfter(LocalDate.now().plusDays(maxAdvanceDays))) {
            throw BizException.badRequest("最多只能提前 " + maxAdvanceDays + " 天预约");
        }

        // 同一用户同一时段只能有一条：一个人不能同时占着两台设备
        if (bookingRepo.countUserOverlap(userId, start, end, OCCUPYING) > 0) {
            throw BizException.conflict("你在这个时段已有另一条预约，同一时间只能占一台设备");
        }

        Booking booking = new Booking();
        booking.setEquipmentId(eq.getId());
        booking.setUserId(userId);
        booking.setStartTime(start);
        booking.setEndTime(end);
        booking.setPurpose(req.purpose().trim());
        booking.setStatus(eq.isRequiresApproval() ? BookingStatus.PENDING : BookingStatus.APPROVED);
        booking.setCreatedAt(now);
        booking.setUpdatedAt(now);
        // 存成 final 变量：后面 lambda 里要用它的 id，Java 不允许捕获被重新赋值的局部变量
        final Booking saved = bookingRepo.save(booking);

        // 先查一次是为了给出"精确到格子"的报错；真正防并发的是下面的唯一索引。
        // 这两者不是重复劳动：查询负责体验，索引负责正确性。
        for (LocalDateTime slot : slots) {
            if (slotRepo.existsByEquipmentIdAndSlotStart(eq.getId(), slot)) {
                throw BizException.conflict("时段 " + slot.format(TIME_LABEL) + " 刚被别人预约了，请刷新后重选");
            }
        }

        try {
            List<BookingSlot> rows = slots.stream()
                    .map(s -> BookingSlot.of(eq.getId(), s, saved.getId()))
                    .toList();
            slotRepo.saveAll(rows);
        } catch (DataIntegrityViolationException e) {
            // 唯一索引拒绝了第二个写入者 —— 这正是我们要的结果，翻译成人话给前端
            throw BizException.conflict("该时段刚被别人抢走，请刷新后重新选择");
        }

        log.info("booking created id={} user={} equipment={} {}~{}",
                saved.getId(), userId, eq.getCode(), start, end);
        return toViews(List.of(saved), userId).get(0);
    }

    // ───────────────────────────── 状态流转 ─────────────────────────────

    @Transactional(rollbackFor = Exception.class)
    public void cancel(Long actorId, Long bookingId) {
        User actor = requireUser(actorId);
        Booking b = requireBooking(bookingId);
        boolean admin = actor.getRole() == Role.ADMIN;

        if (!admin && !b.getUserId().equals(actorId)) {
            throw BizException.forbidden("只能取消自己的预约");
        }
        if (!b.getStatus().canTransitionTo(BookingStatus.CANCELED)) {
            throw BizException.conflict("当前状态「" + statusText(b.getStatus()) + "」不允许取消");
        }

        // 临近开始才取消要扣分：占着热门设备到最后时刻才放，别人已经来不及安排了。
        // 管理员代取消不算用户的错，所以只在本人操作时扣。
        if (!admin && b.getStatus() == BookingStatus.APPROVED) {
            long minutesToStart = Duration.between(LocalDateTime.now(), b.getStartTime()).toMinutes();
            if (minutesToStart >= 0 && minutesToStart < lateCancelWindowHours * 60L) {
                creditService.penalizeLateCancel(b.getUserId(), b.getId());
            }
        }

        slotRepo.deleteByBookingId(bookingId);
        b.setStatus(BookingStatus.CANCELED);
        b.setUpdatedAt(LocalDateTime.now());
        bookingRepo.save(b);
        log.info("booking canceled id={} by={} admin={}", bookingId, actorId, admin);
    }

    @Transactional(rollbackFor = Exception.class)
    public void checkIn(Long userId, Long bookingId) {
        Booking b = requireBooking(bookingId);
        if (!b.getUserId().equals(userId)) {
            throw BizException.forbidden("只能签到自己的预约");
        }
        if (b.getStatus() != BookingStatus.APPROVED) {
            throw BizException.conflict("只有「已通过」的预约可以签到，当前是「"
                    + statusText(b.getStatus()) + "」");
        }

        LocalDateTime now = LocalDateTime.now();
        if (now.isBefore(b.getStartTime())) {
            throw BizException.badRequest("还没到预约开始时间（"
                    + b.getStartTime().toLocalTime() + "）");
        }
        LocalDateTime deadline = b.getStartTime().plusMinutes(checkInGraceMinutes);
        if (now.isAfter(deadline)) {
            throw BizException.conflict("已超过签到时限（开始后 " + checkInGraceMinutes
                    + " 分钟内），本次预约将按爽约处理");
        }

        b.setStatus(BookingStatus.CHECKED_IN);
        b.setUpdatedAt(now);
        bookingRepo.save(b);
        log.info("booking checked-in id={} user={}", bookingId, userId);
    }

    @Transactional(rollbackFor = Exception.class)
    public void complete(Long userId, Long bookingId) {
        Booking b = requireBooking(bookingId);
        if (!b.getUserId().equals(userId)) {
            throw BizException.forbidden("只能完成自己的预约");
        }
        if (b.getStatus() != BookingStatus.CHECKED_IN) {
            throw BizException.conflict("只有「使用中」的预约可以点完成，当前是「"
                    + statusText(b.getStatus()) + "」");
        }

        b.setStatus(BookingStatus.COMPLETED);
        b.setUpdatedAt(LocalDateTime.now());
        bookingRepo.save(b);
        slotRepo.deleteByBookingId(bookingId);
        creditService.rewardForComplete(b.getUserId(), b.getId());
        log.info("booking completed id={} user={}", bookingId, userId);
    }

    @Transactional(rollbackFor = Exception.class)
    public void approve(Long adminId, Long bookingId) {
        authService.requireAdmin(adminId);
        Booking b = requireBooking(bookingId);
        if (b.getStatus() != BookingStatus.PENDING) {
            throw BizException.conflict("该预约不是待审批状态，当前是「"
                    + statusText(b.getStatus()) + "」");
        }
        b.setStatus(BookingStatus.APPROVED);
        b.setUpdatedAt(LocalDateTime.now());
        bookingRepo.save(b);
        log.info("booking approved id={} by={}", bookingId, adminId);
    }

    @Transactional(rollbackFor = Exception.class)
    public void reject(Long adminId, Long bookingId, String reason) {
        authService.requireAdmin(adminId);
        Booking b = requireBooking(bookingId);
        if (b.getStatus() != BookingStatus.PENDING) {
            throw BizException.conflict("该预约不是待审批状态，当前是「"
                    + statusText(b.getStatus()) + "」");
        }
        slotRepo.deleteByBookingId(bookingId);
        b.setStatus(BookingStatus.REJECTED);
        b.setRejectReason(reason == null || reason.isBlank() ? "管理员驳回" : reason.trim());
        b.setUpdatedAt(LocalDateTime.now());
        bookingRepo.save(b);
        log.info("booking rejected id={} by={}", bookingId, adminId);
    }

    // ───────────────────────────── 定时收尾 ─────────────────────────────

    /**
     * 每 5 分钟扫一次两类"没人管的预约"：
     *  1. 已通过但过了签到宽限还没签到 → 爽约，扣分，释放时段；
     *  2. 已签到但结束时间已过 → 自动完成（否则时段永远被占着，设备等于被锁死）。
     *
     * 用 TransactionTemplate 逐条包事务，而不是整个循环一个事务：
     * 一条预约异常不应该把同批其它预约的判定也一起回滚掉。
     */
    @Scheduled(cron = "${lab.no-show-sweep-cron:0 */5 * * * *}")
    public void sweepExpiredBookings() {
        TransactionTemplate tx = new TransactionTemplate(txManager);
        LocalDateTime now = LocalDateTime.now();

        LocalDateTime noShowDeadline = now.minusMinutes(checkInGraceMinutes);
        List<Booking> missed = bookingRepo.findByStatusAndStartTimeBefore(BookingStatus.APPROVED, noShowDeadline);
        for (Booking b : missed) {
            try {
                tx.executeWithoutResult(s -> {
                    Booking fresh = requireBooking(b.getId());
                    if (fresh.getStatus() != BookingStatus.APPROVED) {
                        return;
                    }
                    fresh.setStatus(BookingStatus.NO_SHOW);
                    fresh.setUpdatedAt(LocalDateTime.now());
                    bookingRepo.save(fresh);
                    slotRepo.deleteByBookingId(fresh.getId());
                    creditService.penalizeNoShow(fresh.getUserId(), fresh.getId());
                });
                log.info("booking auto NO_SHOW id={} user={}", b.getId(), b.getUserId());
            } catch (Exception e) {
                log.warn("failed to mark no-show for booking {}: {}", b.getId(), e.getMessage());
            }
        }

        List<Booking> running = bookingRepo.findByStatusAndStartTimeBefore(BookingStatus.CHECKED_IN, now);
        for (Booking b : running) {
            if (b.getEndTime().isAfter(now)) {
                continue;
            }
            try {
                tx.executeWithoutResult(s -> {
                    Booking fresh = requireBooking(b.getId());
                    if (fresh.getStatus() != BookingStatus.CHECKED_IN) {
                        return;
                    }
                    fresh.setStatus(BookingStatus.COMPLETED);
                    fresh.setUpdatedAt(LocalDateTime.now());
                    bookingRepo.save(fresh);
                    slotRepo.deleteByBookingId(fresh.getId());
                    creditService.rewardForComplete(fresh.getUserId(), fresh.getId());
                });
                log.info("booking auto COMPLETED id={} user={}", b.getId(), b.getUserId());
            } catch (Exception e) {
                log.warn("failed to auto-complete booking {}: {}", b.getId(), e.getMessage());
            }
        }
    }

    // ───────────────────────────── 查询 ─────────────────────────────

    public PageResult<BookingView> myBookings(Long userId, String status, int page, int size) {
        int p = Math.max(1, page);
        int s = Math.max(1, Math.min(100, size));
        Pageable pageable = PageRequest.of(p - 1, s);

        Page<Booking> result;
        if (status == null || status.isBlank()) {
            result = bookingRepo.findByUserIdOrderByStartTimeDesc(userId, pageable);
        } else {
            BookingStatus st = parseStatus(status);
            result = bookingRepo.findByUserIdAndStatusOrderByStartTimeDesc(userId, st, pageable);
        }
        return PageResult.of(result.getTotalElements(), p, s,
                toViews(result.getContent(), userId));
    }

    /** 管理员审批队列：按提交时间升序，先来先处理 */
    public PageResult<BookingView> pendingApprovals(Long adminId, int page, int size) {
        authService.requireAdmin(adminId);
        int p = Math.max(1, page);
        int s = Math.max(1, Math.min(100, size));
        Pageable pageable = PageRequest.of(p - 1, s);
        Page<Booking> result = bookingRepo.findByStatusOrderByCreatedAtAsc(BookingStatus.PENDING, pageable);
        return PageResult.of(result.getTotalElements(), p, s, toViews(result.getContent(), adminId));
    }

    /**
     * 某设备某天的排期。返回「格骨架 + 预约块」两套数据：
     * 格是给时间轴画背景用的，块是给"谁占了 9:00-11:00"用的。
     */
    public ScheduleView schedule(Long viewerId, Long equipmentId, LocalDate date) {
        Equipment eq = equipmentRepo.findById(equipmentId)
                .orElseThrow(() -> BizException.notFound("设备不存在"));

        LocalDate day = date == null ? LocalDate.now() : date;
        List<LocalDateTime> gridSlots = grid.slotsOfDay(day);
        LocalDateTime from = day.atTime(grid.getOpenHour(), 0);
        LocalDateTime to = day.plusDays(1).atTime(0, 0);

        Map<LocalDateTime, Booking> slotOwners = new HashMap<>();
        for (BookingSlot s : slotRepo.findByEquipmentIdAndSlotStartBetweenOrderBySlotStartAsc(
                equipmentId, from, to)) {
            slotOwners.put(s.getSlotStart(), null); // 占位，下面统一补
        }
        List<Booking> active = bookingRepo.findActiveInRange(equipmentId, from, to, OCCUPYING);
        // 用区间覆盖求每格归属：区间只有几条，直接线性铺比再查一遍库便宜
        for (Booking b : active) {
            LocalDateTime cursor = b.getStartTime();
            while (cursor.isBefore(b.getEndTime())) {
                if (slotOwners.containsKey(cursor)) {
                    slotOwners.put(cursor, b);
                }
                cursor = cursor.plusMinutes(grid.getSlotMinutes());
            }
        }

        List<ScheduleView.SlotCell> cells = new ArrayList<>(gridSlots.size());
        for (LocalDateTime slot : gridSlots) {
            Booking owner = slotOwners.get(slot);
            boolean occupied = slotOwners.containsKey(slot);
            ScheduleView.SlotState state;
            if (!occupied) {
                state = ScheduleView.SlotState.FREE;
            } else if (owner == null) {
                state = ScheduleView.SlotState.TAKEN;
            } else if (owner.getUserId().equals(viewerId)) {
                state = ScheduleView.SlotState.MINE;
            } else if (owner.getStatus() == BookingStatus.PENDING) {
                state = ScheduleView.SlotState.PENDING_OTHER;
            } else {
                state = ScheduleView.SlotState.TAKEN;
            }
            cells.add(new ScheduleView.SlotCell(slot,
                    slot.format(TIME_LABEL) + "–" + slot.plusMinutes(grid.getSlotMinutes()).format(TIME_LABEL),
                    state, owner == null ? null : owner.getId()));
        }

        Map<Long, User> users = batchUsers(active);
        List<ScheduleView.SlotBlock> blocks = active.stream()
                .sorted(Comparator.comparing(Booking::getStartTime))
                .map(b -> new ScheduleView.SlotBlock(
                        b.getId(),
                        nameOf(users, b.getUserId()),
                        b.getStartTime(),
                        b.getEndTime(),
                        b.getStatus().name(),
                        b.getPurpose(),
                        b.getUserId().equals(viewerId)))
                .toList();

        return new ScheduleView(day, eq.getId(), eq.getName(), eq.getCode(),
                grid.getOpenHour(), grid.getCloseHour(), grid.getSlotMinutes(),
                eq.getStatus() == EquipmentStatus.FROZEN, cells, blocks);
    }

    public StatsView stats(Long viewerId) {
        requireUser(viewerId);
        List<Equipment> all = equipmentRepo.findAll();
        long frozen = all.stream().filter(e -> e.getStatus() == EquipmentStatus.FROZEN).count();
        long bookable = all.size() - frozen;

        LocalDate monday = LocalDate.now().with(java.time.DayOfWeek.MONDAY);
        LocalDateTime weekFrom = monday.atTime(0, 0);
        LocalDateTime weekTo = monday.plusDays(7).atTime(0, 0);
        long occupied = slotRepo.countOccupiedInRange(weekFrom, weekTo);
        long capacity = bookable * grid.getSlotsPerDay() * 7L;

        List<User> users = userRepo.findAll();
        double avgCredit = users.isEmpty() ? 0
                : users.stream().mapToInt(User::getCreditScore).average().orElse(0);

        LocalDate today = LocalDate.now();
        return new StatsView(
                all.size(),
                frozen,
                bookingRepo.count(),
                bookingRepo.countByStatus(BookingStatus.PENDING),
                bookingRepo.countByStartTimeBetween(today.atTime(0, 0), today.plusDays(1).atTime(0, 0)),
                bookingRepo.countByStatus(BookingStatus.NO_SHOW),
                occupied,
                capacity,
                capacity == 0 ? 0 : (int) Math.round(occupied * 100.0 / capacity),
                users.size(),
                Math.round(avgCredit * 10) / 10.0
        );
    }

    // ───────────────────────────── 内部工具 ─────────────────────────────

    private User requireUser(Long userId) {
        return userRepo.findById(userId)
                .orElseThrow(() -> BizException.unauthorized("用户不存在，请重新登录"));
    }

    private Booking requireBooking(Long bookingId) {
        return bookingRepo.findById(bookingId)
                .orElseThrow(() -> BizException.notFound("预约不存在"));
    }

    private static BookingStatus parseStatus(String status) {
        try {
            return BookingStatus.valueOf(status.trim().toUpperCase());
        } catch (IllegalArgumentException e) {
            throw BizException.badRequest("未知的预约状态: " + status);
        }
    }

    /** 批量取用户，避免为每条预约各查一次库（N+1） */
    private Map<Long, User> batchUsers(Collection<Booking> list) {
        return userRepo.findAllById(list.stream().map(Booking::getUserId).distinct().toList())
                .stream().collect(Collectors.toMap(User::getId, u -> u));
    }

    private static String nameOf(Map<Long, User> users, Long userId) {
        User u = users.get(userId);
        return u == null ? "未知用户" : u.getDisplayName();
    }

    private List<BookingView> toViews(List<Booking> list, Long viewerId) {
        if (list.isEmpty()) {
            return List.of();
        }
        Map<Long, Equipment> eqs = equipmentRepo
                .findAllById(list.stream().map(Booking::getEquipmentId).distinct().toList())
                .stream().collect(Collectors.toMap(Equipment::getId, e -> e));
        Map<Long, User> users = batchUsers(list);

        return list.stream().map(b -> {
            Equipment eq = eqs.get(b.getEquipmentId());
            return new BookingView(
                    b.getId(),
                    b.getEquipmentId(),
                    eq == null ? "?" : eq.getCode(),
                    eq == null ? "已删除设备" : eq.getName(),
                    eq == null ? "" : eq.getLocation(),
                    b.getUserId(),
                    nameOf(users, b.getUserId()),
                    b.getStartTime(),
                    b.getEndTime(),
                    b.getPurpose(),
                    b.getStatus().name(),
                    statusText(b.getStatus()),
                    b.getRejectReason(),
                    viewerId != null && b.getUserId().equals(viewerId),
                    eq != null && eq.isRequiresApproval(),
                    b.getCreatedAt());
        }).toList();
    }

    public static String statusText(BookingStatus status) {
        return switch (status) {
            case PENDING -> "待审批";
            case APPROVED -> "已通过";
            case CHECKED_IN -> "使用中";
            case COMPLETED -> "已完成";
            case CANCELED -> "已取消";
            case REJECTED -> "已驳回";
            case NO_SHOW -> "已爽约";
        };
    }
}
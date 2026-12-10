package com.example.lab.booking;

import com.example.lab.common.BizException;
import lombok.Getter;

import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.List;

/**
 * 时段栅格：把「时间区间」离散成「固定长度的格」，是整个系统防双订的基础。
 *
 * 为什么这么做：数据库里判断两个区间是否重叠只能靠 SQL 条件（start < newEnd and end > newStart），
 * 而"查询—插入"之间天然有窗口，两个请求同时通过检查就会写进两条重叠预约。
 * 把区间拆成独立的格行之后，"重叠"退化成"同一格被插两次"，
 * 一个 (equipment_id, slot_start) 唯一索引就能让数据库自己拒绝第二个写入者 ——
 * 并发正确性交给最可靠的那一层，而不是靠代码里的 if。
 *
 * 注意：这个类不依赖 Spring，纯函数式，方便直接用单元测试把所有边界钉死。
 */
@Getter
public final class SlotGrid {

    private final int slotMinutes;
    private final int openHour;
    private final int closeHour;
    private final int slotsPerDay;

    public SlotGrid(int slotMinutes, int openHour, int closeHour) {
        if (slotMinutes <= 0 || 60 % slotMinutes != 0) {
            throw new IllegalArgumentException("slotMinutes 必须能整除 60");
        }
        if (openHour < 0 || closeHour > 24 || openHour >= closeHour) {
            throw new IllegalArgumentException("工作时段不合法");
        }
        this.slotMinutes = slotMinutes;
        this.openHour = openHour;
        this.closeHour = closeHour;
        this.slotsPerDay = (closeHour - openHour) * 60 / slotMinutes;
    }

    /** 某一格的时间必须落在整格线上：分钟能被 slotMinutes 整除，秒和纳秒为 0 */
    public boolean isAligned(LocalDateTime time) {
        return time != null
                && time.getSecond() == 0
                && time.getNano() == 0
                && time.getMinute() % slotMinutes == 0;
    }

    /** 该时刻是否落在工作时段内（含左端点，不含右端点） */
    public boolean isWithinOpenHours(LocalDateTime time) {
        int minutesOfDay = time.getHour() * 60 + time.getMinute();
        return minutesOfDay >= openHour * 60 && minutesOfDay < closeHour * 60;
    }

    /** 一天的格起点：08:00、08:30 … 21:30（closeHour 本身不可作为开始） */
    public List<LocalDateTime> slotsOfDay(LocalDate day) {
        List<LocalDateTime> list = new ArrayList<>(slotsPerDay);
        LocalDateTime cursor = day.atTime(openHour, 0);
        for (int i = 0; i < slotsPerDay; i++) {
            list.add(cursor);
            cursor = cursor.plusMinutes(slotMinutes);
        }
        return list;
    }

    /**
     * 把一次预约的 [start, end) 切成格起点列表。
     * 校验顺序有讲究：先报"格式不对"，再报"时段不对" —— 前端拿到哪种错误就知道该改什么。
     */
    public List<LocalDateTime> slotsOf(LocalDateTime start, LocalDateTime end) {
        if (start == null || end == null) {
            throw BizException.badRequest("请选择开始和结束时间");
        }
        if (!start.isBefore(end)) {
            throw BizException.badRequest("结束时间必须晚于开始时间");
        }
        if (!isAligned(start) || !isAligned(end)) {
            throw BizException.badRequest("时间必须按 " + slotMinutes + " 分钟对齐（例如 09:00 / 09:30）");
        }
        if (!isWithinOpenHours(start)) {
            throw BizException.badRequest("开始时间不在实验时段内（"
                    + openHour + ":00 – " + closeHour + ":00）");
        }
        if (end.getHour() > closeHour || (end.getHour() == closeHour && end.getMinute() > 0)
                || end.getHour() == 24) {
            throw BizException.badRequest("结束时间超出实验时段（最晚到 " + closeHour + ":00）");
        }
        if (!start.toLocalDate().equals(end.toLocalDate())) {
            throw BizException.badRequest("不能跨日期预约，请把跨天的时段拆成两次");
        }

        List<LocalDateTime> list = new ArrayList<>();
        LocalDateTime cursor = start;
        while (cursor.isBefore(end)) {
            list.add(cursor);
            cursor = cursor.plusMinutes(slotMinutes);
            if (list.size() > 10_000) {
                throw BizException.badRequest("预约时段过长");
            }
        }
        return list;
    }

    /** 两段预约是否重叠（纯判定，用不上栅格，但语义必须与栅格化一致） */
    public static boolean overlaps(LocalDateTime aStart, LocalDateTime aEnd,
                                   LocalDateTime bStart, LocalDateTime bEnd) {
        return aStart.isBefore(bEnd) && bStart.isBefore(aEnd);
    }
}
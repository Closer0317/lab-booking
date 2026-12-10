package com.example.lab.booking;

import com.example.lab.booking.dto.BookingView;
import com.example.lab.booking.dto.CreateBookingRequest;
import com.example.lab.booking.dto.ScheduleView;
import com.example.lab.common.AuthContext;
import com.example.lab.common.PageResult;
import com.example.lab.common.Result;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.format.annotation.DateTimeFormat;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import java.time.LocalDate;

@RestController
@RequestMapping("/api/bookings")
@RequiredArgsConstructor
public class BookingController {

    private final BookingService bookingService;

    /** 新建预约：贵重设备会落成「待审批」，普通设备直接「已通过」 */
    @PostMapping
    public Result<BookingView> create(@Valid @RequestBody CreateBookingRequest req) {
        return Result.ok(bookingService.create(AuthContext.userId(), req));
    }

    @GetMapping("/my")
    public Result<PageResult<BookingView>> my(@RequestParam(required = false) String status,
                                              @RequestParam(defaultValue = "1") int page,
                                              @RequestParam(defaultValue = "20") int size) {
        return Result.ok(bookingService.myBookings(AuthContext.userId(), status, page, size));
    }

    /** 排期表：某台设备某一天的格与占用块 */
    @GetMapping("/schedule")
    public Result<ScheduleView> schedule(@RequestParam Long equipmentId,
                                         @RequestParam(required = false)
                                         @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate date) {
        return Result.ok(bookingService.schedule(AuthContext.userId(), equipmentId, date));
    }

    /**
     * 取消：用 POST 而不是 DELETE，因为"取消"是一次状态变更（要留痕、可能扣分），
     * 不是删除资源。DELETE 语义上应该让资源消失，而这里记录必须留着。
     */
    @PostMapping("/{id}/cancel")
    public Result<Void> cancel(@PathVariable Long id) {
        bookingService.cancel(AuthContext.userId(), id);
        return Result.ok();
    }

    @PostMapping("/{id}/check-in")
    public Result<Void> checkIn(@PathVariable Long id) {
        bookingService.checkIn(AuthContext.userId(), id);
        return Result.ok();
    }

    @PostMapping("/{id}/complete")
    public Result<Void> complete(@PathVariable Long id) {
        bookingService.complete(AuthContext.userId(), id);
        return Result.ok();
    }
}
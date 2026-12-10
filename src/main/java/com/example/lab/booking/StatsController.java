package com.example.lab.booking;

import com.example.lab.booking.dto.StatsView;
import com.example.lab.common.AuthContext;
import com.example.lab.common.Result;
import lombok.RequiredArgsConstructor;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/stats")
@RequiredArgsConstructor
public class StatsController {

    private final BookingService bookingService;

    /** 管理看板：设备数、今日预约、本周使用率、爽约数、平均信用分 */
    @GetMapping
    public Result<StatsView> stats() {
        return Result.ok(bookingService.stats(AuthContext.userId()));
    }
}
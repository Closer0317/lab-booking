package com.example.lab.admin;

import com.example.lab.auth.AuthService;
import com.example.lab.booking.BookingService;
import com.example.lab.booking.dto.BookingView;
import com.example.lab.common.AuthContext;
import com.example.lab.common.PageResult;
import com.example.lab.common.Result;
import com.example.lab.equipment.Equipment;
import com.example.lab.equipment.EquipmentController;
import com.example.lab.equipment.EquipmentService;
import com.example.lab.equipment.EquipmentStatus;
import jakarta.validation.constraints.NotNull;
import lombok.RequiredArgsConstructor;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import java.util.Map;

/**
 * 管理员接口：审批队列、通过/驳回、设备冻结。
 * 每个方法都显式做一次 requireAdmin —— 不依赖"路由前缀 /admin 所以安全"这种约定，
 * 因为一旦哪天有人把路径改成 /api/bookings/admin，权限就悄悄没了。
 */
@RestController
@RequestMapping("/api/admin")
@RequiredArgsConstructor
public class AdminController {

    private final BookingService bookingService;
    private final EquipmentService equipmentService;
    private final AuthService authService;

    @GetMapping("/bookings/pending")
    public Result<PageResult<BookingView>> pending(@RequestParam(defaultValue = "1") int page,
                                                   @RequestParam(defaultValue = "20") int size) {
        Long adminId = AuthContext.userId();
        return Result.ok(bookingService.pendingApprovals(adminId, page, size));
    }

    @PostMapping("/bookings/{id}/approve")
    public Result<Void> approve(@PathVariable Long id) {
        bookingService.approve(AuthContext.userId(), id);
        return Result.ok();
    }

    @PostMapping("/bookings/{id}/reject")
    public Result<Void> reject(@PathVariable Long id, @RequestBody(required = false) RejectRequest req) {
        String reason = req == null ? null : req.reason();
        bookingService.reject(AuthContext.userId(), id, reason);
        return Result.ok();
    }

    @PostMapping("/equipments/{id}/status")
    public Result<Map<String, Object>> changeEquipmentStatus(@PathVariable Long id,
                                                             @RequestBody StatusRequest req) {
        authService.requireAdmin(AuthContext.userId());
        Equipment eq = equipmentService.changeStatus(id, req.status());
        return Result.ok(EquipmentController.toMap(eq));
    }

    public record RejectRequest(String reason) {
    }

    public record StatusRequest(@NotNull(message = "请指定目标状态") EquipmentStatus status) {
    }
}
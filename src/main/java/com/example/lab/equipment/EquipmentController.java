package com.example.lab.equipment;

import com.example.lab.common.Result;
import lombok.RequiredArgsConstructor;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import java.util.List;
import java.util.Map;

@RestController
@RequestMapping("/api/equipments")
@RequiredArgsConstructor
public class EquipmentController {

    private final EquipmentService equipmentService;

    @GetMapping
    public Result<List<Map<String, Object>>> list(@RequestParam(required = false) String keyword) {
        List<Map<String, Object>> items = equipmentService.list(keyword).stream()
                .map(e -> toMap(e))
                .toList();
        return Result.ok(items);
    }

    @GetMapping("/{id}")
    public Result<Map<String, Object>> detail(@PathVariable Long id) {
        return Result.ok(toMap(equipmentService.detail(id)));
    }

    /** 把设备实体转成前端要的字段；管理员接口也复用这套字段，保证两处展示一致 */
    public static Map<String, Object> toMap(Equipment e) {
        return Map.of(
                "id", e.getId(),
                "code", e.getCode(),
                "name", e.getName(),
                "category", e.getCategory(),
                "model", e.getModel() == null ? "" : e.getModel(),
                "location", e.getLocation() == null ? "" : e.getLocation(),
                "description", e.getDescription() == null ? "" : e.getDescription(),
                "status", e.getStatus().name(),
                "statusText", e.getStatus() == EquipmentStatus.FROZEN ? "维护中" : "可预约",
                "requiresApproval", e.isRequiresApproval());
    }
}
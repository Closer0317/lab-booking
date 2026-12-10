package com.example.lab.equipment;

import com.example.lab.common.BizException;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.List;

@Service
@RequiredArgsConstructor
public class EquipmentService {

    private final EquipmentRepository equipmentRepository;

    public List<Equipment> list(String keyword) {
        String kw = keyword == null || keyword.isBlank() ? null : keyword.trim();
        return equipmentRepository.search(kw);
    }

    public Equipment detail(Long id) {
        return equipmentRepository.findById(id)
                .orElseThrow(() -> BizException.notFound("设备不存在"));
    }

    /** 管理员冻结/恢复：冻结后新预约一律拒绝，已存在的预约保持不动（由管理员另行处理） */
    @Transactional
    public Equipment changeStatus(Long id, EquipmentStatus status) {
        Equipment eq = detail(id);
        eq.setStatus(status);
        return equipmentRepository.save(eq);
    }
}
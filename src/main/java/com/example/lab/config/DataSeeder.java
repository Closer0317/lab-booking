package com.example.lab.config;

import com.example.lab.auth.Role;
import com.example.lab.auth.User;
import com.example.lab.auth.UserRepository;
import com.example.lab.equipment.Equipment;
import com.example.lab.equipment.EquipmentRepository;
import com.example.lab.equipment.EquipmentStatus;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.boot.CommandLineRunner;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Component;

import java.time.LocalDateTime;

/**
 * 启动时塞演示数据：三个账号 + 五台设备。真实项目里应该删掉这个类，改成后台录入。
 * 演示账号是故意分开角色的 —— 学生演示预约，管理员演示审批。
 */
@Slf4j
@Component
@RequiredArgsConstructor
public class DataSeeder implements CommandLineRunner {

    private final UserRepository userRepository;
    private final EquipmentRepository equipmentRepository;
    private final PasswordEncoder passwordEncoder;

    @Override
    public void run(String... args) {
        seedUser("alice", "林小艾", Role.STUDENT, "123456");
        seedUser("bob", "陈博", Role.STUDENT, "123456");
        seedUser("admin", "设备管理员", Role.ADMIN, "admin123");

        seedEquipment("MX-1001", "倒置荧光显微镜", "显微成像", "Nikon Ti2-E",
                "生物楼 3F-301", "细胞荧光成像，需 30 分钟预热，用完请关闭光源", true);
        seedEquipment("UP-300", "光固化 3D 打印机", "增材制造", "Formlabs Form 3",
                "工程训练中心 B102", "配套清洗与二次固化箱，耗材自备", false);
        seedEquipment("DS-2012", "数字示波器", "电子测量", "Rigol DS1104Z",
                "电子楼 2F-208", "100MHz 四通道，含差分探头两套", false);
        seedEquipment("C-6", "台式高速离心机", "样品处理", "Eppendorf 5424R",
                "生物楼 1F-105", "最高 21130×g，使用前必须配平", true);
        seedEquipment("GPU-01", "GPU 工作站", "算力", "RTX 4090 × 2",
                "信息楼 4F-412", "仅限课程与科研训练，禁止挖矿与商业项目", true);
    }

    private void seedUser(String username, String displayName, Role role, String password) {
        if (userRepository.existsByUsername(username)) {
            return;
        }
        User u = new User();
        u.setUsername(username);
        u.setDisplayName(displayName);
        u.setRole(role);
        u.setPasswordHash(passwordEncoder.encode(password));
        u.setCreditScore(100);
        u.setCreatedAt(LocalDateTime.now());
        userRepository.save(u);
        log.info("seeded user {} / {} ({})", username, password, role);
    }

    private void seedEquipment(String code, String name, String category, String model,
                               String location, String description, boolean requiresApproval) {
        if (equipmentRepository.findByCode(code).isPresent()) {
            return;
        }
        Equipment e = new Equipment();
        e.setCode(code);
        e.setName(name);
        e.setCategory(category);
        e.setModel(model);
        e.setLocation(location);
        e.setDescription(description);
        e.setStatus(EquipmentStatus.AVAILABLE);
        e.setRequiresApproval(requiresApproval);
        e.setCreatedAt(LocalDateTime.now());
        equipmentRepository.save(e);
        log.info("seeded equipment {} {}", code, name);
    }
}
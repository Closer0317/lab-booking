package com.example.lab.equipment;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import lombok.Data;

import java.time.LocalDateTime;

/**
 * 共享设备（垂类的核心资产）：显微镜、3D 打印机、示波器、离心机、GPU 工作站。
 * 关键设计：设备上不存"当前占用"字段，占用完全由 booking_slot 表达，
 * 否则"设备说空闲但时段表里有预约"这类两份真相的矛盾迟早出现。
 */
@Data
@Entity
@Table(name = "equipment")
public class Equipment {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    /** 资产编号，实验室贴标签用 */
    @Column(nullable = false, unique = true, length = 32)
    private String code;

    @Column(nullable = false, length = 80)
    private String name;

    @Column(nullable = false, length = 40)
    private String category;

    @Column(length = 80)
    private String model;

    @Column(length = 80)
    private String location;

    @Column(length = 500)
    private String description;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false, length = 16)
    private EquipmentStatus status;

    /** 贵重设备需要管理员审批才生效，普通设备提交即生效 */
    @Column(nullable = false)
    private boolean requiresApproval;

    @Column(nullable = false)
    private LocalDateTime createdAt;
}
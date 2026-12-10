package com.example.lab.equipment;

/**
 * 设备状态：可预约 / 维护中（冻结，已占用时段不受影响，新预约一律拒绝）。
 * 「借用中」不做成状态：设备的占用完全由时段表表达，
 * 设备本身没有"当下是否被占"这种易变字段，避免两份真相。
 */
public enum EquipmentStatus {
    AVAILABLE,
    FROZEN
}
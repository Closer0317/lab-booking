package com.example.lab.credit;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.Index;
import jakarta.persistence.Table;
import lombok.Data;

import java.time.LocalDateTime;

/**
 * 信用分流水。用户表里的 credit_score 是"当前余额"，这张表是"账本"。
 * 为什么要两个：余额用来判断能不能预约（快），账本用来回答"我这分怎么少的"（可追溯）。
 * 只存余额不存流水，用户投诉"我明明没爽约"时没法解释。
 */
@Data
@Entity
@Table(name = "credit_log", indexes = @Index(name = "idx_credit_user", columnList = "userId"))
public class CreditLog {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(nullable = false)
    private Long userId;

    /** 关联的预约，可能为空（比如管理员手工调整） */
    private Long bookingId;

    /** 正数加分、负数扣分 */
    @Column(nullable = false)
    private int delta;

    @Column(nullable = false, length = 100)
    private String reason;

    /** 变更后的余额，便于对账 */
    @Column(nullable = false)
    private int balanceAfter;

    @Column(nullable = false)
    private LocalDateTime createdAt;
}
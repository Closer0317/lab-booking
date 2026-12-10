package com.example.lab.auth;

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
 * 用户表。表名加 app_ 前缀 —— user 是 H2/PostgreSQL 的保留字。
 * 信用分放在用户表而不是单独流水表，是因为它是"当前余额"，
 * 流水（CreditLog）另行记录，便于追溯。
 */
@Data
@Entity
@Table(name = "app_user")
public class User {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(nullable = false, unique = true, length = 64)
    private String username;

    @Column(nullable = false, length = 64)
    private String displayName;

    @Column(nullable = false, length = 100)
    private String passwordHash;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false, length = 16)
    private Role role;

    /** 信用分：爽约扣分、按时完成加分，低于阈值禁止继续预约 */
    @Column(nullable = false)
    private int creditScore;

    @Column(nullable = false)
    private LocalDateTime createdAt;
}
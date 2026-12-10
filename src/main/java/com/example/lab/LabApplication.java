package com.example.lab;

import org.springframework.boot.SpringApplication;
import org.springframework.boot.autoconfigure.SpringBootApplication;
import org.springframework.scheduling.annotation.EnableScheduling;

/**
 * 高校实验室共享设备预约系统的入口。
 * 打开 @EnableScheduling 是因为爽约判定依赖定时任务（每 5 分钟扫一次）。
 */
@EnableScheduling
@SpringBootApplication
public class LabApplication {

    public static void main(String[] args) {
        SpringApplication.run(LabApplication.class, args);
    }
}
package com.example.lab.credit;

import org.springframework.data.jpa.repository.JpaRepository;

import java.util.List;

public interface CreditLogRepository extends JpaRepository<CreditLog, Long> {

    List<CreditLog> findTop20ByUserIdOrderByIdDesc(Long userId);
}
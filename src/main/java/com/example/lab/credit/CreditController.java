package com.example.lab.credit;

import com.example.lab.auth.User;
import com.example.lab.auth.UserRepository;
import com.example.lab.common.AuthContext;
import com.example.lab.common.BizException;
import com.example.lab.common.Result;
import lombok.RequiredArgsConstructor;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import java.util.List;
import java.util.Map;

@RestController
@RequestMapping("/api/credits")
@RequiredArgsConstructor
public class CreditController {

    private final CreditService creditService;
    private final UserRepository userRepository;

    /** 我的信用分 + 最近 20 条流水：让用户能自己看清"这分是怎么少的" */
    @GetMapping("/me")
    public Result<Map<String, Object>> mine() {
        Long userId = AuthContext.userId();
        User user = userRepository.findById(userId)
                .orElseThrow(() -> BizException.unauthorized("用户不存在"));
        List<Map<String, Object>> logs = creditService.recentLogs(userId).stream()
                .map(l -> Map.<String, Object>of(
                        "delta", l.getDelta(),
                        "reason", l.getReason(),
                        "balanceAfter", l.getBalanceAfter(),
                        "createdAt", l.getCreatedAt().toString()))
                .toList();
        return Result.ok(Map.of(
                "creditScore", user.getCreditScore(),
                "minToBook", creditService.minToBook(),
                "canBook", user.getCreditScore() >= creditService.minToBook(),
                "logs", logs));
    }
}
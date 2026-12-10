package com.example.lab.credit;

import com.example.lab.auth.User;
import com.example.lab.auth.UserRepository;
import com.example.lab.common.BizException;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.LocalDateTime;
import java.util.List;

/**
 * 信用分：爽约扣分、按时完成加分、扣到阈值以下就暂停预约资格。
 *
 * 规则全部走配置，不在代码里硬编码数字 —— 因为"扣多少分"是实验室管理规定，
 * 不是技术决策，管理员调规则时不应该改代码、重新打包。
 */
@Slf4j
@Service
@RequiredArgsConstructor
public class CreditService {

    private final UserRepository userRepository;
    private final CreditLogRepository creditLogRepository;

    @Value("${lab.credit.initial:100}")
    private int initialScore;

    @Value("${lab.credit.min-to-book:60}")
    private int minToBook;

    @Value("${lab.credit.no-show-penalty:10}")
    private int noShowPenalty;

    @Value("${lab.credit.late-cancel-penalty:3}")
    private int lateCancelPenalty;

    @Value("${lab.credit.complete-reward:2}")
    private int completeReward;

    /** 预约前的准入检查：分不够直接 403，连时段都不让他选 */
    public void assertCanBook(User user) {
        if (user.getCreditScore() < minToBook) {
            throw BizException.forbidden("信用分 " + user.getCreditScore() + " 低于 " + minToBook
                    + "，已被暂停预约资格（按时完成预约可恢复信用分）");
        }
    }

    /**
     * 记一次信用分变更并写流水。
     * 用 REQUIRED 参与调用方事务：预约状态和信用分必须一起变，
     * 否则会出现"预约已判爽约但分没扣"的半截数据。
     */
    @Transactional
    public int apply(Long userId, Long bookingId, int delta, String reason) {
        if (delta == 0) {
            return currentScore(userId);
        }
        User user = userRepository.findById(userId)
                .orElseThrow(() -> BizException.notFound("用户不存在"));
        int newScore = clamp(user.getCreditScore() + delta, 0, 100);
        user.setCreditScore(newScore);
        userRepository.save(user);

        CreditLog entry = new CreditLog();
        entry.setUserId(userId);
        entry.setBookingId(bookingId);
        entry.setDelta(delta);
        entry.setReason(reason);
        entry.setBalanceAfter(newScore);
        entry.setCreatedAt(LocalDateTime.now());
        creditLogRepository.save(entry);
        return newScore;
    }

    public int rewardForComplete(Long userId, Long bookingId) {
        return apply(userId, bookingId, completeReward, "按时完成预约");
    }

    public int penalizeNoShow(Long userId, Long bookingId) {
        return apply(userId, bookingId, -noShowPenalty, "爽约：预约到点未签到");
    }

    public int penalizeLateCancel(Long userId, Long bookingId) {
        return apply(userId, bookingId, -lateCancelPenalty, "临近开始才取消（不足 2 小时）");
    }

    public List<CreditLog> recentLogs(Long userId) {
        return creditLogRepository.findTop20ByUserIdOrderByIdDesc(userId);
    }

    public int currentScore(Long userId) {
        return userRepository.findById(userId)
                .map(User::getCreditScore)
                .orElseThrow(() -> BizException.notFound("用户不存在"));
    }

    public int minToBook() {
        return minToBook;
    }

    private static int clamp(int v, int lo, int hi) {
        return Math.max(lo, Math.min(hi, v));
    }
}
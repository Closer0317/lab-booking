package com.example.lab.config;

import com.example.lab.auth.AuthInterceptor;
import com.example.lab.booking.SlotGrid;
import lombok.RequiredArgsConstructor;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.security.crypto.bcrypt.BCryptPasswordEncoder;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.web.servlet.config.annotation.InterceptorRegistry;
import org.springframework.web.servlet.config.annotation.WebMvcConfigurer;

@Configuration
@RequiredArgsConstructor
public class WebConfig implements WebMvcConfigurer {

    private final AuthInterceptor authInterceptor;

    /**
     * 只引 spring-security-crypto 拿 BCrypt，不启用 Security 的过滤链。
     * cost=10：哈希一次约 50~100ms，能明显拖慢离线爆破，又不至于让登录卡顿。
     */
    @Bean
    public PasswordEncoder passwordEncoder() {
        return new BCryptPasswordEncoder(10);
    }

    /**
     * 时段栅格做成 Bean：所有业务类共用同一套工作时段配置，
     * 不会出现"控制器按 8 点开、服务按 9 点开"的错位。
     */
    @Bean
    public SlotGrid slotGrid(@Value("${lab.slot-minutes:30}") int slotMinutes,
                             @Value("${lab.open-hour:8}") int openHour,
                             @Value("${lab.close-hour:22}") int closeHour) {
        return new SlotGrid(slotMinutes, openHour, closeHour);
    }

    @Override
    public void addInterceptors(InterceptorRegistry registry) {
        registry.addInterceptor(authInterceptor)
                .addPathPatterns("/api/**")
                .excludePathPatterns("/api/auth/login");
    }
}
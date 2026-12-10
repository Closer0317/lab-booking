package com.example.lab.common;

import lombok.Getter;
import org.springframework.http.HttpStatus;

/**
 * 业务异常：带 HTTP 状态码，由 GlobalExceptionHandler 统一转成 {code,message}。
 * 好处是 service 层可以只管抛，不用关心怎么写响应。
 */
@Getter
public class BizException extends RuntimeException {

    private final HttpStatus status;

    public BizException(HttpStatus status, String message) {
        super(message);
        this.status = status;
    }

    public static BizException badRequest(String msg) {
        return new BizException(HttpStatus.BAD_REQUEST, msg);
    }

    public static BizException unauthorized(String msg) {
        return new BizException(HttpStatus.UNAUTHORIZED, msg);
    }

    public static BizException forbidden(String msg) {
        return new BizException(HttpStatus.FORBIDDEN, msg);
    }

    public static BizException notFound(String msg) {
        return new BizException(HttpStatus.NOT_FOUND, msg);
    }

    public static BizException conflict(String msg) {
        return new BizException(HttpStatus.CONFLICT, msg);
    }
}
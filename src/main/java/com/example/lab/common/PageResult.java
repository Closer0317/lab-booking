package com.example.lab.common;

import java.util.List;

/**
 * 分页结果。page 从 1 开始（跟页面上的页码一致），service 内部再转成 0 基给 JPA。
 */
public record PageResult<T>(long total, int page, int size, List<T> items) {

    public static <T> PageResult<T> of(long total, int page, int size, List<T> items) {
        return new PageResult<>(total, page, size, items);
    }
}
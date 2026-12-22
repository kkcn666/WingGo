package com.winggo.common;

import java.util.List;

import lombok.AllArgsConstructor;
import lombok.Data;
import lombok.NoArgsConstructor;

/**
 * 统一分页响应。
 *
 * <p>约定：page 从 1 开始，size 取值 1–100，pages = ceil(total / size)（total=0 时为 0）。</p>
 *
 * @param <T> 列表元素类型
 */
@Data
@NoArgsConstructor
@AllArgsConstructor
public class PageResult<T> {

    /** 当前页数据。 */
    private List<T> items;

    /** 总记录数。 */
    private long total;

    /** 当前页码（从 1 开始）。 */
    private int page;

    /** 每页条数。 */
    private int size;

    /** 总页数。 */
    private int pages;

    /**
     * 根据当前页数据、总数与分页参数构造分页结果。
     *
     * @param items 当前页数据
     * @param total 总记录数
     * @param page  页码
     * @param size  每页条数
     * @param <T>   元素类型
     * @return 分页结果
     */
    public static <T> PageResult<T> of(List<T> items, long total, int page, int size) {
        int pages = total <= 0 ? 0 : (int) ((total + size - 1) / size);
        return new PageResult<>(items, total, page, size, pages);
    }
}

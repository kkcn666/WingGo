package com.winggo.common;

/**
 * 分页参数校验与规范化工具：page≥1，1≤size≤100，默认 page=1,size=10。
 */
public final class PageUtils {

    private PageUtils() {
    }

    /**
     * 校验并规范化分页参数；非法时抛出 400/10001。
     *
     * @param page 页码（可空，默认 1）
     * @param size 每页条数（可空，默认 10）
     * @return 规范化后的分页参数
     */
    public static PageParam normalize(Integer page, Integer size) {
        int p = page == null ? 1 : page;
        int s = size == null ? 10 : size;
        if (p < 1) {
            throw new BusinessException(ErrorCode.VALIDATION_FAILED, "page 必须大于等于 1");
        }
        if (s < 1 || s > 100) {
            throw new BusinessException(ErrorCode.VALIDATION_FAILED, "size 必须在 1–100 之间");
        }
        return new PageParam(p, s);
    }

    /**
     * 校验并规范化分页参数。
     *
     * @param page 页码
     * @param size 每页条数
     * @return 分页参数
     */
    public static PageParam normalize(int page, int size) {
        return normalize(Integer.valueOf(page), Integer.valueOf(size));
    }

    /**
     * 分页参数。
     *
     * @param page 页码（从 1 开始）
     * @param size 每页条数
     */
    public record PageParam(int page, int size) {
    }
}

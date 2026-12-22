package com.winggo.common;

import java.time.LocalDateTime;

import lombok.AllArgsConstructor;
import lombok.Data;
import lombok.NoArgsConstructor;

/**
 * 统一响应包装。
 *
 * <p>成功：{@code code=0, message="success"}；失败：非 0 业务码与中文 message。
 * {@code timestamp} 使用 {@code yyyy-MM-dd HH:mm:ss}（Asia/Shanghai）。</p>
 *
 * @param <T> data 的业务类型
 */
@Data
@NoArgsConstructor
@AllArgsConstructor
public class Result<T> {

    /** 业务码：0 表示成功，其余为错误码。 */
    private int code;

    /** 提示信息。 */
    private String message;

    /** 业务数据，可为 null。 */
    private T data;

    /** 响应时间（Asia/Shanghai）。 */
    private LocalDateTime timestamp;

    /**
     * 构造成功响应。
     *
     * @param data 业务数据
     * @param <T>  数据类型
     * @return 成功响应
     */
    public static <T> Result<T> success(T data) {
        return new Result<>(0, "success", data, TimeUtil.now());
    }

    /**
     * 构造无数据的成功响应。
     *
     * @return 成功响应（data=null）
     */
    public static Result<Void> success() {
        return new Result<>(0, "success", null, TimeUtil.now());
    }

    /**
     * 构造失败响应。
     *
     * @param errorCode 错误码
     * @param message   中文提示
     * @param data      错误明细，可为 null
     * @param <T>       数据类型
     * @return 失败响应
     */
    public static <T> Result<T> failure(ErrorCode errorCode, String message, T data) {
        return new Result<>(errorCode.getCode(), message, data, TimeUtil.now());
    }

    /**
     * 使用错误码默认提示构造失败响应。
     *
     * @param errorCode 错误码
     * @param <T>       数据类型
     * @return 失败响应
     */
    public static <T> Result<T> failure(ErrorCode errorCode) {
        return failure(errorCode, errorCode.getMessage(), null);
    }
}

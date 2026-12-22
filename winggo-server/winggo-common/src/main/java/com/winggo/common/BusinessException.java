package com.winggo.common;

import lombok.Getter;

/**
 * 统一业务异常：携带 {@link ErrorCode} 与可选的错误明细 data。
 *
 * <p>由 Web 层全局异常处理器 转换为统一 {@link Result} 响应；不向调用方暴露堆栈。</p>
 */
@Getter
public class BusinessException extends RuntimeException {

    /** 业务错误码。 */
    private final ErrorCode errorCode;

    /** 错误明细（例如派单无候选时的 DispatchFailureVO），可为 null。 */
    private final transient Object data;

    /**
     * 使用错误码默认提示构造异常。
     *
     * @param errorCode 错误码
     */
    public BusinessException(ErrorCode errorCode) {
        this(errorCode, errorCode.getMessage(), null);
    }

    /**
     * 使用自定义提示构造异常。
     *
     * @param errorCode 错误码
     * @param message   自定义中文提示
     */
    public BusinessException(ErrorCode errorCode, String message) {
        this(errorCode, message, null);
    }

    /**
     * 使用错误码、自定义提示与错误明细构造异常。
     *
     * @param errorCode 错误码
     * @param message   自定义中文提示
     * @param data      错误明细
     */
    public BusinessException(ErrorCode errorCode, String message, Object data) {
        super(message == null || message.isBlank() ? errorCode.getMessage() : message);
        this.errorCode = errorCode;
        this.data = data;
    }
}

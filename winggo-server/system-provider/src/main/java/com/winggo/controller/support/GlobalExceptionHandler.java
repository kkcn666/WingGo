package com.winggo.controller.support;

import com.winggo.common.BusinessException;
import com.winggo.common.ErrorCode;
import com.winggo.common.Result;

import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.dao.DuplicateKeyException;
import org.springframework.http.ResponseEntity;
import org.springframework.http.converter.HttpMessageNotReadableException;
import org.springframework.validation.BindException;
import org.springframework.validation.FieldError;
import org.springframework.web.HttpMediaTypeNotSupportedException;
import org.springframework.web.HttpRequestMethodNotSupportedException;
import org.springframework.web.bind.MethodArgumentNotValidException;
import org.springframework.web.bind.MissingServletRequestParameterException;
import org.springframework.web.bind.ServletRequestBindingException;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.RestControllerAdvice;
import org.springframework.web.method.annotation.HandlerMethodValidationException;
import org.springframework.web.method.annotation.MethodArgumentTypeMismatchException;
import org.springframework.web.servlet.NoHandlerFoundException;
import org.springframework.web.servlet.resource.NoResourceFoundException;

import jakarta.validation.ConstraintViolationException;
import lombok.extern.slf4j.Slf4j;

/**
 * 全局异常处理器：全部异常统一输出 {@link Result}，不向前端泄露堆栈或 SQL 细节。
 */
@Slf4j
@RestControllerAdvice
public class GlobalExceptionHandler {

    /**
     * 业务异常（错误码 + HTTP 状态 + 可选错误明细）。
     *
     * @param e 业务异常
     * @return 统一失败响应
     */
    @ExceptionHandler(BusinessException.class)
    public ResponseEntity<Result<Object>> handleBusiness(BusinessException e) {
        ErrorCode code = e.getErrorCode();
        return ResponseEntity.status(code.getHttpStatus())
                .body(Result.failure(code, e.getMessage(), e.getData()));
    }

    /**
     * @Valid 请求体校验失败 → 400/10001。
     *
     * @param e 校验异常
     * @return 统一失败响应
     */
    @ExceptionHandler(MethodArgumentNotValidException.class)
    public ResponseEntity<Result<Object>> handleMethodArgumentNotValid(MethodArgumentNotValidException e) {
        String message = "参数校验失败";
        FieldError fieldError = e.getBindingResult().getFieldError();
        if (fieldError != null) {
            message = fieldError.getField() + "：" + fieldError.getDefaultMessage();
        } else if (e.getBindingResult().getGlobalError() != null) {
            message = e.getBindingResult().getGlobalError().getDefaultMessage();
        }
        return fail(ErrorCode.VALIDATION_FAILED, message);
    }

    /**
     * 表单/对象绑定校验失败 → 400/10001。
     *
     * @param e 绑定异常
     * @return 统一失败响应
     */
    @ExceptionHandler(BindException.class)
    public ResponseEntity<Result<Object>> handleBind(BindException e) {
        FieldError fieldError = e.getBindingResult().getFieldError();
        String message = fieldError == null ? "参数校验失败"
                : fieldError.getField() + "：" + fieldError.getDefaultMessage();
        return fail(ErrorCode.VALIDATION_FAILED, message);
    }

    /**
     * 方法参数约束校验失败 → 400/10001。
     *
     * @param e 约束校验异常
     * @return 统一失败响应
     */
    @ExceptionHandler({ConstraintViolationException.class, HandlerMethodValidationException.class})
    public ResponseEntity<Result<Object>> handleConstraint(Exception e) {
        String message = "参数校验失败";
        if (e instanceof ConstraintViolationException cve && !cve.getConstraintViolations().isEmpty()) {
            message = cve.getConstraintViolations().iterator().next().getMessage();
        }
        return fail(ErrorCode.VALIDATION_FAILED, message);
    }

    /**
     * 缺少必需查询参数 → 400/10001。
     *
     * @param e 异常
     * @return 统一失败响应
     */
    @ExceptionHandler({MissingServletRequestParameterException.class, ServletRequestBindingException.class})
    public ResponseEntity<Result<Object>> handleMissingParam(Exception e) {
        return fail(ErrorCode.VALIDATION_FAILED, "缺少必需的请求参数：" + e.getMessage());
    }

    /**
     * 参数类型不匹配（如分页参数非数字）→ 400/10001。
     *
     * @param e 异常
     * @return 统一失败响应
     */
    @ExceptionHandler(MethodArgumentTypeMismatchException.class)
    public ResponseEntity<Result<Object>> handleTypeMismatch(MethodArgumentTypeMismatchException e) {
        return fail(ErrorCode.VALIDATION_FAILED, "参数 " + e.getName() + " 格式不正确");
    }

    /**
     * 请求体 JSON 解析失败 → 400/10006。
     *
     * @param e 异常
     * @return 统一失败响应
     */
    @ExceptionHandler(HttpMessageNotReadableException.class)
    public ResponseEntity<Result<Object>> handleNotReadable(HttpMessageNotReadableException e) {
        log.warn("请求体解析失败: {}", e.getMostSpecificCause().getMessage());
        return fail(ErrorCode.JSON_PARSE_ERROR, "请求体 JSON 解析失败或字段类型不正确");
    }

    /**
     * 请求方法不允许 → 405/10005。
     *
     * @param e 异常
     * @return 统一失败响应
     */
    @ExceptionHandler(HttpRequestMethodNotSupportedException.class)
    public ResponseEntity<Result<Object>> handleMethodNotSupported(HttpRequestMethodNotSupportedException e) {
        return fail(ErrorCode.METHOD_NOT_ALLOWED, "请求方法 " + e.getMethod() + " 不被该接口支持");
    }

    /**
     * 不存在的接口路径 → 404/10002。
     *
     * @param e 异常
     * @return 统一失败响应
     */
    @ExceptionHandler({NoHandlerFoundException.class, NoResourceFoundException.class})
    public ResponseEntity<Result<Object>> handleNotFound(Exception e) {
        return fail(ErrorCode.API_NOT_FOUND, "接口不存在，请检查请求路径");
    }

    /**
     * 不支持的 Content-Type → 400/10000。
     *
     * @param e 异常
     * @return 统一失败响应
     */
    @ExceptionHandler(HttpMediaTypeNotSupportedException.class)
    public ResponseEntity<Result<Object>> handleMediaType(HttpMediaTypeNotSupportedException e) {
        return fail(ErrorCode.BAD_REQUEST, "不支持的 Content-Type，请使用 application/json");
    }

    /**
     * 数据库唯一键冲突（兜底）→ 409/10003。
     *
     * @param e 异常
     * @return 统一失败响应
     */
    @ExceptionHandler(DuplicateKeyException.class)
    public ResponseEntity<Result<Object>> handleDuplicateKey(DuplicateKeyException e) {
        log.warn("数据库唯一键冲突: {}", e.getMostSpecificCause().getMessage());
        return fail(ErrorCode.DATA_CONFLICT, "数据已存在或发生冲突，请刷新后重试");
    }

    /**
     * 数据完整性/外键约束冲突（兜底）→ 409/10003。
     *
     * @param e 异常
     * @return 统一失败响应
     */
    @ExceptionHandler(DataIntegrityViolationException.class)
    public ResponseEntity<Result<Object>> handleDataIntegrity(DataIntegrityViolationException e) {
        log.warn("数据库完整性约束冲突: {}", e.getMostSpecificCause().getMessage());
        return fail(ErrorCode.DATA_CONFLICT, "数据存在关联或约束冲突，请刷新后重试");
    }

    /**
     * 非法参数（如日期格式错误）→ 400/10000。
     *
     * @param e 异常
     * @return 统一失败响应
     */
    @ExceptionHandler(IllegalArgumentException.class)
    public ResponseEntity<Result<Object>> handleIllegalArgument(IllegalArgumentException e) {
        return fail(ErrorCode.BAD_REQUEST, e.getMessage() == null ? "请求参数不合法" : e.getMessage());
    }

    /**
     * 未预期异常兜底 → 500/10004（仅服务端记录堆栈）。
     *
     * @param e 异常
     * @return 统一失败响应
     */
    @ExceptionHandler(org.springframework.web.multipart.MaxUploadSizeExceededException.class)
    public ResponseEntity<Result<Object>> tooLarge() {
        return fail(ErrorCode.VALIDATION_FAILED, "图片不能超过 5 MB");
    }

    @ExceptionHandler(Exception.class)
    public ResponseEntity<Result<Object>> handleUnexpected(Exception e) {
        log.error("未处理的服务端异常", e);
        return fail(ErrorCode.INTERNAL_ERROR, ErrorCode.INTERNAL_ERROR.getMessage());
    }

    /**
     * 构造统一失败响应。
     *
     * @param code    错误码
     * @param message 中文提示
     * @return 响应实体
     */
    private ResponseEntity<Result<Object>> fail(ErrorCode code, String message) {
        return ResponseEntity.status(code.getHttpStatus()).body(Result.failure(code, message, null));
    }
}

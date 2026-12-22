package com.winggo.controller.support;

import com.winggo.common.ErrorCode;
import com.winggo.common.Result;

import org.springframework.boot.web.servlet.error.ErrorController;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import jakarta.servlet.RequestDispatcher;
import jakarta.servlet.http.HttpServletRequest;

/**
 * 容器级错误兜底：把 Tomcat/Spring Boot 的 /error 也转换为统一 {@link Result} 结构。
 *
 * <p>正常情况下业务异常由 {@link GlobalExceptionHandler} 处理；此控制器只兜底未进入
 * Controller 的 4xx/5xx（如非法 URI、容器级拒绝等），保证任何错误都不是 Whitelabel 页面。</p>
 */
@RestController
public class ApiErrorController implements ErrorController {

    /**
     * 统一错误响应。
     *
     * @param request 请求（含容器设置的错误状态码）
     * @return 统一失败响应
     */
    @RequestMapping("${server.error.path:${error.path:/error}}")
    public ResponseEntity<Result<Object>> handleError(HttpServletRequest request) {
        Object statusAttr = request.getAttribute(RequestDispatcher.ERROR_STATUS_CODE);
        int status = statusAttr instanceof Integer value ? value : 500;
        ErrorCode code;
        String message;
        switch (status) {
            case 400 -> {
                code = ErrorCode.BAD_REQUEST;
                message = "请求错误";
            }
            case 401 -> {
                code = ErrorCode.UNAUTHORIZED;
                message = code.getMessage();
            }
            case 403 -> {
                code = ErrorCode.FORBIDDEN;
                message = code.getMessage();
            }
            case 404 -> {
                code = ErrorCode.API_NOT_FOUND;
                message = code.getMessage();
            }
            case 405 -> {
                code = ErrorCode.METHOD_NOT_ALLOWED;
                message = code.getMessage();
            }
            case 409 -> {
                code = ErrorCode.DATA_CONFLICT;
                message = code.getMessage();
            }
            default -> {
                if (status >= 500) {
                    code = ErrorCode.INTERNAL_ERROR;
                    message = code.getMessage();
                } else {
                    code = ErrorCode.BAD_REQUEST;
                    message = "请求错误";
                }
            }
        }
        return ResponseEntity.status(status).body(Result.failure(code, message, null));
    }
}

package com.winggo.dto;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;
import lombok.Data;

/**
 * 认证相关请求 DTO。
 */
public final class AuthDtos {

    private AuthDtos() {
    }

    /**
     * 注册请求（仅注册 CUSTOMER）。
     */
    @Data
    public static class RegisterRequest {

        /** 用户名：3–30 位字母、数字、下划线。 */
        @NotBlank(message = "用户名不能为空")
        @Pattern(regexp = "^[A-Za-z0-9_]{3,30}$", message = "用户名须为 3–30 位字母、数字或下划线")
        private String username;

        /** 手机号：11 位大陆手机号。 */
        @NotBlank(message = "手机号不能为空")
        @Pattern(regexp = "^1[3-9]\\d{9}$", message = "手机号须为 11 位大陆手机号")
        private String phone;

        /** 密码：8–32 位且同时包含字母和数字。 */
        @NotBlank(message = "密码不能为空")
        @Pattern(regexp = "^(?=.*[A-Za-z])(?=.*\\d).{8,32}$", message = "密码须为 8–32 位且同时包含字母和数字")
        private String password;

        /** 昵称（可选，默认用户名）。 */
        @Size(max = 50, message = "昵称最多 50 个字符")
        private String nickname;
    }

    /**
     * 登录请求：account 为用户名或手机号。
     */
    @Data
    public static class LoginRequest {

        /** 用户名或手机号。 */
        @NotBlank(message = "账号不能为空")
        private String account;

        /** 密码。 */
        @NotBlank(message = "密码不能为空")
        private String password;
    }

    /**
     * 修改密码请求。
     */
    @Data
    public static class ChangePasswordRequest {

        /** 原密码。 */
        @NotBlank(message = "原密码不能为空")
        private String oldPassword;

        /** 新密码（规则同注册）。 */
        @NotBlank(message = "新密码不能为空")
        @Pattern(regexp = "^(?=.*[A-Za-z])(?=.*\\d).{8,32}$", message = "新密码须为 8–32 位且同时包含字母和数字")
        private String newPassword;
    }
}

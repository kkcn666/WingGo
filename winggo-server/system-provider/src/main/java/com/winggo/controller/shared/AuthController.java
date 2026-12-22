package com.winggo.controller.shared;

import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import com.winggo.common.Result;
import com.winggo.dto.AuthDtos;
import com.winggo.security.PublicAccess;
import com.winggo.service.AuthService;
import com.winggo.vo.AuthVO;
import com.winggo.vo.UserVO;

import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;

/**
 * 认证接口（A-02 ~ A-06）。
 */
@RestController
@RequestMapping("/v1/auth")
@RequiredArgsConstructor
public class AuthController {

    private final AuthService authService;

    /**
     * 注册消费者账号（A-02，仅注册 CUSTOMER）并自动登录。
     *
     * @param request 注册请求
     * @return 认证信息
     */
    @PublicAccess
    @PostMapping("/register")
    public Result<AuthVO> register(@Valid @RequestBody AuthDtos.RegisterRequest request) {
        return Result.success(authService.register(request));
    }

    /**
     * 登录（A-03）：account 可为用户名或手机号。
     *
     * @param request 登录请求
     * @return 认证信息
     */
    @PublicAccess
    @PostMapping("/login")
    public Result<AuthVO> login(@Valid @RequestBody AuthDtos.LoginRequest request) {
        return Result.success(authService.login(request));
    }

    /**
     * 当前登录用户信息（A-04，含商家档案状态）。
     *
     * @return 用户 VO
     */
    @GetMapping("/me")
    public Result<UserVO> me() {
        return Result.success(authService.me());
    }

    /**
     * 修改密码（A-05，校验旧密码）。
     *
     * @param request 修改密码请求
     * @return 空数据成功响应
     */
    @PutMapping("/password")
    public Result<Void> changePassword(@Valid @RequestBody AuthDtos.ChangePasswordRequest request) {
        authService.changePassword(request);
        return Result.success();
    }

    /**
     * 退出登录（A-06）：JWT 无状态，服务端仅返回成功，由前端清理 token。
     *
     * @return 空数据成功响应
     */
    @PostMapping("/logout")
    public Result<Void> logout() {
        return Result.success();
    }
}

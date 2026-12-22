package com.winggo.security;

import java.util.Arrays;

import org.springframework.http.HttpHeaders;
import org.springframework.stereotype.Component;
import org.springframework.web.method.HandlerMethod;
import org.springframework.web.servlet.HandlerInterceptor;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.winggo.common.BusinessException;
import com.winggo.common.ErrorCode;
import com.winggo.common.UserContext;
import com.winggo.common.UserPrincipal;
import com.winggo.entity.Merchant;
import com.winggo.entity.SysUser;
import com.winggo.mapper.MerchantMapper;
import com.winggo.mapper.SysUserMapper;

import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import lombok.RequiredArgsConstructor;

/**
 * JWT 认证与角色拦截器。
 *
 * <p>流程：公开接口放行 → 解析 Bearer Token → 从数据库加载用户（角色以库为准）→
 * 校验 {@link RequireRole} → 对 {@code /v1/merchant/**}（profile 除外）校验商家已通过审核。
 * 失败统一抛出 {@link BusinessException}，由全局异常处理器输出 JSON；不会返回登录页。</p>
 */
@Component
@RequiredArgsConstructor
public class AuthInterceptor implements HandlerInterceptor {

    private final JwtService jwtService;
    private final SysUserMapper sysUserMapper;
    private final MerchantMapper merchantMapper;

    /**
     * 请求前认证与鉴权。
     *
     * @param request  请求
     * @param response 响应
     * @param handler  处理器
     * @return 是否继续
     */
    @Override
    public boolean preHandle(HttpServletRequest request, HttpServletResponse response, Object handler) {
        if ("OPTIONS".equalsIgnoreCase(request.getMethod())) {
            return true;
        }
        if (!(handler instanceof HandlerMethod handlerMethod)) {
            return true;
        }
        try {
            if (isPublic(handlerMethod)) {
                return true;
            }
            String authorization = request.getHeader(HttpHeaders.AUTHORIZATION);
            if (authorization == null || authorization.isBlank()) {
                throw new BusinessException(ErrorCode.UNAUTHORIZED);
            }
            if (!authorization.startsWith("Bearer ")) {
                throw new BusinessException(ErrorCode.TOKEN_INVALID, "Authorization 头格式应为 Bearer <token>");
            }
            String token = authorization.substring("Bearer ".length()).trim();
            if (token.isEmpty()) {
                throw new BusinessException(ErrorCode.TOKEN_INVALID);
            }

            Long userId = jwtService.parseUserId(token);
            SysUser user = sysUserMapper.selectById(userId);
            if (user == null) {
                throw new BusinessException(ErrorCode.TOKEN_INVALID, "令牌对应的用户不存在，请重新登录");
            }
            if ("DISABLED".equals(user.getStatus())) {
                throw new BusinessException(ErrorCode.ACCOUNT_DISABLED);
            }

            Merchant merchant = null;
            if ("MERCHANT".equals(user.getRole())) {
                merchant = merchantMapper.selectOne(new LambdaQueryWrapper<Merchant>()
                        .eq(Merchant::getOwnerUserId, user.getId()).last("LIMIT 1"));
            }
            UserPrincipal principal = new UserPrincipal(user.getId(), user.getUsername(), user.getNickname(),
                    user.getRole(), user.getPhone(),
                    merchant == null ? null : merchant.getId(),
                    merchant == null ? null : merchant.getShopName(),
                    merchant == null ? null : merchant.getStatus());
            UserContext.set(principal);

            String required = resolveRequireRole(handlerMethod);
            if (required != null) {
                boolean allowed = false;
                for (String role : required.split(",")) {
                    if (role.trim().equals(user.getRole())) {
                        allowed = true;
                        break;
                    }
                }
                if (!allowed) {
                    throw new BusinessException(ErrorCode.ROLE_FORBIDDEN);
                }
            }

            // /merchant/** 除 profile 外要求商家已通过审核（待审核/已驳回仅可查看/维护 profile 与入驻状态）
            String path = request.getRequestURI().substring(request.getContextPath().length());
            boolean merchantArea = path.startsWith("/v1/merchant/");
            boolean profilePath = path.equals("/v1/merchant/profile") || path.equals("/v1/merchant/profile/");
            if (merchantArea && !profilePath) {
                if (merchant == null || !"APPROVED".equals(merchant.getStatus())) {
                    throw new BusinessException(ErrorCode.MERCHANT_NOT_APPROVED);
                }
            }
            return true;
        } catch (BusinessException e) {
            UserContext.clear();
            throw e;
        }
    }

    /**
     * 请求结束后清理 ThreadLocal，避免线程复用串号。
     *
     * @param request  请求
     * @param response 响应
     * @param handler  处理器
     * @param ex       异常
     */
    @Override
    public void afterCompletion(HttpServletRequest request, HttpServletResponse response, Object handler, Exception ex) {
        UserContext.clear();
    }

    /**
     * 判断接口是否公开（方法或类上标注 {@link PublicAccess}）。
     *
     * @param handlerMethod 处理器方法
     * @return 是否公开
     */
    private boolean isPublic(HandlerMethod handlerMethod) {
        return handlerMethod.getMethodAnnotation(PublicAccess.class) != null
                || handlerMethod.getBeanType().getAnnotation(PublicAccess.class) != null;
    }

    /**
     * 解析方法或类上的 {@link RequireRole}。
     *
     * @param handlerMethod 处理器方法
     * @return 逗号分隔的角色要求；无则返回 null
     */
    private String resolveRequireRole(HandlerMethod handlerMethod) {
        RequireRole role = handlerMethod.getMethodAnnotation(RequireRole.class);
        if (role == null) {
            role = handlerMethod.getBeanType().getAnnotation(RequireRole.class);
        }
        if (role == null || role.value().length == 0) {
            return null;
        }
        return String.join(",", Arrays.asList(role.value()));
    }
}

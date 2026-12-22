package com.winggo.common;

/**
 * 当前请求的用户上下文（ThreadLocal）。
 *
 * <p>由 JWT 认证拦截器在 preHandle 中写入、afterCompletion 中清理；业务层通过
 * {@link #requireUser()} 获取当前登录人。</p>
 */
public final class UserContext {

    private static final ThreadLocal<UserPrincipal> HOLDER = new ThreadLocal<>();

    private UserContext() {
    }

    /**
     * 写入当前请求用户。
     *
     * @param principal 登录用户
     */
    public static void set(UserPrincipal principal) {
        HOLDER.set(principal);
    }

    /**
     * 获取当前请求用户（可能为 null）。
     *
     * @return 登录用户或 null
     */
    public static UserPrincipal get() {
        return HOLDER.get();
    }

    /**
     * 获取当前请求用户；未登录时抛出 401/20000。
     *
     * @return 登录用户
     */
    public static UserPrincipal requireUser() {
        UserPrincipal principal = HOLDER.get();
        if (principal == null) {
            throw new BusinessException(ErrorCode.UNAUTHORIZED);
        }
        return principal;
    }

    /**
     * 清理当前线程上下文，防止线程复用导致串号。
     */
    public static void clear() {
        HOLDER.remove();
    }
}

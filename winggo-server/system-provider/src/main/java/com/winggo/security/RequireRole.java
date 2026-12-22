package com.winggo.security;

import java.lang.annotation.ElementType;
import java.lang.annotation.Retention;
import java.lang.annotation.RetentionPolicy;
import java.lang.annotation.Target;

/**
 * 接口角色要求：标注在方法或 Controller 类上，未满足时返回 403/30002。
 *
 * <p>角色以数据库用户记录为准，不信任 Token 或前端传入的 role。</p>
 */
@Target({ElementType.METHOD, ElementType.TYPE})
@Retention(RetentionPolicy.RUNTIME)
public @interface RequireRole {

    /**
     * 允许访问的角色编码（ADMIN / MERCHANT / CUSTOMER）。
     *
     * @return 角色数组
     */
    String[] value();
}

package com.winggo.common;

import lombok.AllArgsConstructor;
import lombok.Data;
import lombok.NoArgsConstructor;

/**
 * 当前登录用户上下文（每次请求由 JWT 拦截器从数据库重新加载，角色以数据库为准）。
 */
@Data
@NoArgsConstructor
@AllArgsConstructor
public class UserPrincipal {

    /** 用户 id。 */
    private Long userId;

    /** 登录用户名。 */
    private String username;

    /** 昵称。 */
    private String nickname;

    /** 角色：ADMIN / MERCHANT / CUSTOMER（以数据库为准）。 */
    private String role;

    /** 手机号（仅服务端内部使用，不直接序列化给前端）。 */
    private String phone;

    /** 本人商家档案 id（无则为 null）。 */
    private Long merchantId;

    /** 本人商家名称（无则为 null）。 */
    private String merchantName;

    /** 本人商家审核状态（无则为 null）。 */
    private String merchantStatus;

    /**
     * 是否管理员。
     *
     * @return true 表示 ADMIN
     */
    public boolean isAdmin() {
        return "ADMIN".equals(role);
    }

    /**
     * 是否消费者。
     *
     * @return true 表示 CUSTOMER
     */
    public boolean isCustomer() {
        return "CUSTOMER".equals(role);
    }

    /**
     * 是否商家。
     *
     * @return true 表示 MERCHANT
     */
    public boolean isMerchant() {
        return "MERCHANT".equals(role);
    }
}

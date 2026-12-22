package com.winggo.vo;

import lombok.Data;

/**
 * 用户信息 VO（不含口令哈希；手机号脱敏展示）。
 */
@Data
public class UserVO {

    /** 用户 id。 */
    private Long id;

    /** 登录用户名。 */
    private String username;

    /** 原始手机号（仅返回给本人，用于资料展示/编辑）。 */
    private String phone;

    /** 脱敏手机号，如 138****0001。 */
    private String maskedPhone;

    /** 昵称。 */
    private String nickname;

    /** 角色编码：ADMIN / MERCHANT / CUSTOMER。 */
    private String role;

    /** 角色中文标签。 */
    private String roleLabel;

    /** 本人商家档案 id（无则为 null）。 */
    private Long merchantId;

    /** 本人商家审核状态（无则为 null）。 */
    private String merchantStatus;

    /** 本人商家名称（无则为 null）。 */
    private String merchantName;
}

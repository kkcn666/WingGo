package com.winggo.vo;

import lombok.AllArgsConstructor;
import lombok.Data;
import lombok.NoArgsConstructor;

/**
 * 登录/注册成功返回的认证信息。
 */
@Data
@NoArgsConstructor
@AllArgsConstructor
public class AuthVO {

    /** JWT 字符串。 */
    private String token;

    /** Token 类型，固定 Bearer。 */
    private String tokenType;

    /** 过期秒数。 */
    private long expiresInSeconds;

    /** 当前用户信息。 */
    private UserVO user;
}

package com.winggo.entity;

import java.time.LocalDateTime;

import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;

import lombok.Data;

/**
 * 系统用户实体（sys_user）：消费者 / 商家 / 管理员统一认证。
 */
@Data
@TableName("sys_user")
public class SysUser {

    /** 主键。 */
    @TableId(type = IdType.AUTO)
    private Long id;

    /** 登录用户名（唯一）。 */
    private String username;

    /** 手机号（唯一，可登录）。 */
    private String phone;

    /** BCrypt 口令哈希（永不返回给前端）。 */
    private String passwordHash;

    /** 昵称。 */
    private String nickname;

    /** 角色：CUSTOMER / MERCHANT / ADMIN。 */
    private String role;

    /** 账号状态：ACTIVE / DISABLED。 */
    private String status;

    /** 创建时间。 */
    private LocalDateTime createdAt;

    /** 更新时间。 */
    private LocalDateTime updatedAt;
}

package com.winggo.service;

import org.springframework.dao.DuplicateKeyException;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.baomidou.mybatisplus.core.conditions.update.LambdaUpdateWrapper;
import com.winggo.common.BusinessException;
import com.winggo.common.ErrorCode;
import com.winggo.common.UserContext;
import com.winggo.common.UserPrincipal;
import com.winggo.common.enums.Role;
import com.winggo.dto.AuthDtos;
import com.winggo.entity.Merchant;
import com.winggo.entity.SysUser;
import com.winggo.mapper.MerchantMapper;
import com.winggo.mapper.SysUserMapper;
import com.winggo.security.JwtService;
import com.winggo.vo.AuthVO;
import com.winggo.vo.UserVO;

import lombok.RequiredArgsConstructor;

/**
 * 认证服务：注册、登录、当前用户、修改密码。
 *
 * <p>角色与账号状态始终以数据库为准；密码使用 BCrypt 哈希；手机号在 UserVO 中脱敏。</p>
 */
@Service
@RequiredArgsConstructor
public class AuthService {

    private final SysUserMapper sysUserMapper;
    private final MerchantMapper merchantMapper;
    private final PasswordEncoder passwordEncoder;
    private final JwtService jwtService;

    /**
     * 注册消费者账号并自动登录。
     *
     * @param request 注册请求
     * @return 认证信息
     */
    @Transactional
    public AuthVO register(AuthDtos.RegisterRequest request) {
        String username = request.getUsername() == null ? "" : request.getUsername().trim();
        String phone = request.getPhone() == null ? "" : request.getPhone().trim();
        String nickname = request.getNickname() == null || request.getNickname().isBlank()
                ? username : request.getNickname().trim();

        // Both columns are accepted by login. Check the phone first even if both fields conflict.
        if (sysUserMapper.selectCount(new LambdaQueryWrapper<SysUser>()
                .eq(SysUser::getPhone, phone).or().eq(SysUser::getUsername, phone)) > 0) {
            throw new BusinessException(ErrorCode.PHONE_EXISTS);
        }
        if (username.matches("1[3-9][0-9]{9}")) {
            throw new BusinessException(ErrorCode.VALIDATION_FAILED, "用户名不能使用手机号格式，请使用字母开头的用户名");
        }
        if (sysUserMapper.selectCount(new LambdaQueryWrapper<SysUser>().eq(SysUser::getUsername, username)) > 0) {
            throw new BusinessException(ErrorCode.USERNAME_EXISTS);
        }

        SysUser user = new SysUser();
        user.setUsername(username);
        user.setPhone(phone);
        user.setPasswordHash(passwordEncoder.encode(request.getPassword()));
        user.setNickname(nickname);
        user.setRole(Role.CUSTOMER.name());
        user.setStatus("ACTIVE");
        try {
            sysUserMapper.insert(user);
        } catch (DuplicateKeyException e) {
            if (sysUserMapper.selectCount(new LambdaQueryWrapper<SysUser>().eq(SysUser::getUsername, username)) > 0) {
                throw new BusinessException(ErrorCode.USERNAME_EXISTS);
            }
            if (sysUserMapper.selectCount(new LambdaQueryWrapper<SysUser>().eq(SysUser::getPhone, phone)) > 0) {
                throw new BusinessException(ErrorCode.PHONE_EXISTS);
            }
            throw new BusinessException(ErrorCode.DATA_CONFLICT, "用户名或手机号已被注册");
        }
        SysUser saved = sysUserMapper.selectById(user.getId());
        return buildAuth(saved);
    }

    /**
     * 账号密码登录（account 支持用户名或手机号）。
     *
     * @param request 登录请求
     * @return 认证信息
     */
    public AuthVO login(AuthDtos.LoginRequest request) {
        String account = request.getAccount() == null ? "" : request.getAccount().trim();
        SysUser user = sysUserMapper.selectOne(new LambdaQueryWrapper<SysUser>()
                .and(w -> w.eq(SysUser::getUsername, account).or().eq(SysUser::getPhone, account))
                .last("LIMIT 1"));
        if (user == null || !passwordEncoder.matches(request.getPassword(), user.getPasswordHash())) {
            throw new BusinessException(ErrorCode.BAD_CREDENTIALS);
        }
        if ("DISABLED".equals(user.getStatus())) {
            throw new BusinessException(ErrorCode.ACCOUNT_DISABLED);
        }
        return buildAuth(user);
    }

    /**
     * 获取当前登录用户信息（含商家档案状态）。
     *
     * @return 用户 VO
     */
    public UserVO me() {
        UserPrincipal principal = UserContext.requireUser();
        SysUser user = sysUserMapper.selectById(principal.getUserId());
        if (user == null) {
            throw new BusinessException(ErrorCode.USER_NOT_FOUND);
        }
        return buildUserVO(user);
    }

    /**
     * 修改当前用户密码（校验原密码）。
     *
     * @param request 修改密码请求
     */
    @Transactional
    public void changePassword(AuthDtos.ChangePasswordRequest request) {
        UserPrincipal principal = UserContext.requireUser();
        SysUser user = sysUserMapper.selectById(principal.getUserId());
        if (user == null) {
            throw new BusinessException(ErrorCode.USER_NOT_FOUND);
        }
        if (!passwordEncoder.matches(request.getOldPassword(), user.getPasswordHash())) {
            throw new BusinessException(ErrorCode.OLD_PASSWORD_WRONG);
        }
        String newHash = passwordEncoder.encode(request.getNewPassword());
        sysUserMapper.update(null, new LambdaUpdateWrapper<SysUser>()
                .eq(SysUser::getId, user.getId())
                .set(SysUser::getPasswordHash, newHash));
    }

    /**
     * 构造认证返回。
     *
     * @param user 用户实体
     * @return 认证信息
     */
    private AuthVO buildAuth(SysUser user) {
        AuthVO vo = new AuthVO();
        vo.setToken(jwtService.generateToken(user));
        vo.setTokenType("Bearer");
        vo.setExpiresInSeconds(jwtService.getExpiresInSeconds());
        vo.setUser(buildUserVO(user));
        return vo;
    }

    /**
     * 构造脱敏用户 VO（含商家档案信息，可空）。
     *
     * @param user 用户实体
     * @return 用户 VO
     */
    public UserVO buildUserVO(SysUser user) {
        UserVO vo = new UserVO();
        vo.setId(user.getId());
        vo.setUsername(user.getUsername());
        vo.setPhone(user.getPhone());
        vo.setMaskedPhone(maskPhone(user.getPhone()));
        vo.setNickname(user.getNickname());
        vo.setRole(user.getRole());
        vo.setRoleLabel(Role.labelOf(user.getRole()));
        Merchant merchant = merchantMapper.selectOne(new LambdaQueryWrapper<Merchant>()
                .eq(Merchant::getOwnerUserId, user.getId()).last("LIMIT 1"));
        if (merchant != null) {
            vo.setMerchantId(merchant.getId());
            vo.setMerchantStatus(merchant.getStatus());
            vo.setMerchantName(merchant.getShopName());
        }
        return vo;
    }

    /**
     * 手机号脱敏：保留前 3 位与后 4 位，中间 4 位星号（如 138****0001）。
     *
     * @param phone 原始手机号
     * @return 脱敏手机号
     */
    public static String maskPhone(String phone) {
        if (phone == null || phone.isBlank()) {
            return phone;
        }
        if (phone.length() == 11) {
            return phone.substring(0, 3) + "****" + phone.substring(7);
        }
        if (phone.length() > 4) {
            return phone.substring(0, 2) + "****" + phone.substring(phone.length() - 2);
        }
        return "****";
    }
}

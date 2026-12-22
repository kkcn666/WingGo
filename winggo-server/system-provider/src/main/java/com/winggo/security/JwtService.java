package com.winggo.security;

import java.nio.charset.StandardCharsets;
import java.util.Date;

import javax.crypto.SecretKey;

import org.springframework.stereotype.Service;

import com.winggo.common.BusinessException;
import com.winggo.common.ErrorCode;
import com.winggo.config.WinggoProperties;
import com.winggo.entity.SysUser;

import io.jsonwebtoken.Claims;
import io.jsonwebtoken.ExpiredJwtException;
import io.jsonwebtoken.JwtException;
import io.jsonwebtoken.Jwts;
import io.jsonwebtoken.security.Keys;
import jakarta.annotation.PostConstruct;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;

/**
 * JWT 生成与校验（HS256，jjwt 0.12.x）。
 *
 * <p>密钥只来自配置（环境变量 WINGGO_JWT_SECRET），缺失或不足 32 字节时应用启动失败。
 * claims 至少包含 sub=userId、role、username、exp。</p>
 */
@Slf4j
@Service
@RequiredArgsConstructor
public class JwtService {

    private final WinggoProperties properties;

    /** HS256 签名密钥。 */
    private SecretKey signingKey;

    /**
     * 启动时校验并初始化密钥。
     */
    @PostConstruct
    public void init() {
        String secret = properties.getJwt().getSecret();
        if (secret == null || secret.isBlank()) {
            throw new IllegalStateException("缺少 JWT 密钥：必须设置环境变量 WINGGO_JWT_SECRET（至少 32 字节随机值）；"
                    + "测试请使用 test profile 的独立密钥");
        }
        byte[] bytes = secret.getBytes(StandardCharsets.UTF_8);
        if (bytes.length < 32) {
            throw new IllegalStateException("WINGGO_JWT_SECRET 长度不足：HS256 至少需要 32 字节（当前 " + bytes.length + " 字节）");
        }
        this.signingKey = Keys.hmacShaKeyFor(bytes);
        log.info("JWT 签名密钥已加载（HS256，过期 {} 分钟）", properties.getJwt().getExpireMinutes());
    }

    /**
     * 为登录用户生成 Token。
     *
     * @param user 用户实体
     * @return JWT 字符串
     */
    public String generateToken(SysUser user) {
        long now = System.currentTimeMillis();
        long expireMillis = properties.getJwt().getExpireMinutes() * 60_000L;
        return Jwts.builder()
                .subject(String.valueOf(user.getId()))
                .claim("role", user.getRole())
                .claim("username", user.getUsername())
                .issuedAt(new Date(now))
                .expiration(new Date(now + expireMillis))
                .signWith(signingKey, Jwts.SIG.HS256)
                .compact();
    }

    /**
     * 过期时间（秒），用于 AuthVO.expiresInSeconds。
     *
     * @return 过期秒数
     */
    public long getExpiresInSeconds() {
        return properties.getJwt().getExpireMinutes() * 60L;
    }

    /**
     * 校验 Token 并返回用户 id。
     *
     * @param token JWT
     * @return 用户 id
     * @throws BusinessException 20001 无效 / 20002 过期
     */
    public Long parseUserId(String token) {
        try {
            Claims claims = Jwts.parser().verifyWith(signingKey).build()
                    .parseSignedClaims(token).getPayload();
            String subject = claims.getSubject();
            if (subject == null || subject.isBlank()) {
                throw new BusinessException(ErrorCode.TOKEN_INVALID);
            }
            return Long.parseLong(subject);
        } catch (ExpiredJwtException e) {
            throw new BusinessException(ErrorCode.TOKEN_EXPIRED);
        } catch (BusinessException e) {
            throw e;
        } catch (JwtException | IllegalArgumentException e) {
            throw new BusinessException(ErrorCode.TOKEN_INVALID);
        }
    }
}

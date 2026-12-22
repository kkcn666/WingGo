package com.winggo.config;

import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.security.crypto.bcrypt.BCryptPasswordEncoder;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.web.servlet.config.annotation.CorsRegistry;
import org.springframework.web.servlet.config.annotation.InterceptorRegistry;
import org.springframework.web.servlet.config.annotation.WebMvcConfigurer;

import com.winggo.security.AuthInterceptor;

import lombok.RequiredArgsConstructor;

/**
 * Web MVC 配置：JWT 认证拦截器、CORS 与 BCrypt 口令编码器。
 */
@Configuration
@RequiredArgsConstructor
public class WebConfig implements WebMvcConfigurer {

    private final AuthInterceptor authInterceptor;
    private final WinggoProperties properties;

    /**
     * 注册认证拦截器：仅作用于 {@code /v1/**}（context-path=/api 之外的部分）。
     *
     * @param registry 拦截器注册表
     */
    @Override
    public void addInterceptors(InterceptorRegistry registry) {
        registry.addInterceptor(authInterceptor).addPathPatterns("/v1/**").order(1);
    }

    /**
     * 配置跨域：前端开发代理或同源部署均可直接访问；接口基于 Bearer Token，不使用 Cookie。
     *
     * @param registry CORS 注册表
     */
    @Override
    public void addCorsMappings(CorsRegistry registry) {
        String patterns = properties.getCors().getAllowedOriginPatterns();
        String[] origins = patterns == null || patterns.isBlank() ? new String[]{"*"} : patterns.split(",");
        for (int i = 0; i < origins.length; i++) {
            origins[i] = origins[i].trim();
        }
        registry.addMapping("/v1/**")
                .allowedOriginPatterns(origins)
                .allowedMethods("GET", "POST", "PUT", "PATCH", "DELETE", "OPTIONS", "HEAD")
                .allowedHeaders("*")
                .exposedHeaders("Authorization")
                .allowCredentials(false)
                .maxAge(3600);
    }

    /**
     * BCrypt 口令编码器（仅使用 spring-security-crypto，不启用 Spring Security 过滤链）。
     *
     * @return BCrypt 编码器
     */
    @Bean
    public PasswordEncoder passwordEncoder() {
        return new BCryptPasswordEncoder();
    }
}

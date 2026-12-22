package com.winggo;

import java.util.TimeZone;

import org.springframework.boot.SpringApplication;
import org.springframework.boot.autoconfigure.SpringBootApplication;
import org.springframework.boot.context.properties.ConfigurationPropertiesScan;

/**
 * 翼递 WingGo 后端启动入口。
 *
 * <p>统一以 Asia/Shanghai 作为业务时区；通过 {@code server.servlet.context-path=/api} 与
 * Controller 的 {@code /v1} 前缀组合出完整的 {@code /api/v1} 接口前缀。</p>
 */
@SpringBootApplication
@ConfigurationPropertiesScan
public class WingGoApplication {

    /**
     * 应用入口：先将 JVM 默认时区固定为 Asia/Shanghai，再启动 Spring Boot。
     *
     * @param args 命令行参数
     */
    public static void main(String[] args) {
        TimeZone.setDefault(TimeZone.getTimeZone("Asia/Shanghai"));
        SpringApplication.run(WingGoApplication.class, args);
    }
}

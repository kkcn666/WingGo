package com.winggo.config;

import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.TimeZone;

import org.springframework.boot.autoconfigure.jackson.Jackson2ObjectMapperBuilderCustomizer;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

import com.fasterxml.jackson.databind.DeserializationFeature;
import com.fasterxml.jackson.databind.SerializationFeature;
import com.fasterxml.jackson.datatype.jsr310.deser.LocalDateDeserializer;
import com.fasterxml.jackson.datatype.jsr310.deser.LocalDateTimeDeserializer;
import com.fasterxml.jackson.datatype.jsr310.ser.LocalDateSerializer;
import com.fasterxml.jackson.datatype.jsr310.ser.LocalDateTimeSerializer;
import com.winggo.common.TimeUtil;

/**
 * Jackson 统一配置：时间格式 {@code yyyy-MM-dd HH:mm:ss} / 日期 {@code yyyy-MM-dd}，时区 Asia/Shanghai。
 */
@Configuration
public class JacksonConfig {

    /**
     * 注册 LocalDateTime / LocalDate 的序列化与反序列化格式，并忽略未知 JSON 字段。
     *
     * @return Jackson 定制器
     */
    @Bean
    public Jackson2ObjectMapperBuilderCustomizer winggoJacksonCustomizer() {
        return builder -> {
            builder.serializerByType(LocalDateTime.class, new LocalDateTimeSerializer(TimeUtil.DATE_TIME));
            builder.deserializerByType(LocalDateTime.class, new LocalDateTimeDeserializer(TimeUtil.DATE_TIME));
            builder.serializerByType(LocalDate.class, new LocalDateSerializer(TimeUtil.DATE));
            builder.deserializerByType(LocalDate.class, new LocalDateDeserializer(TimeUtil.DATE));
            builder.timeZone(TimeZone.getTimeZone(TimeUtil.ZONE));
            builder.featuresToDisable(SerializationFeature.WRITE_DATES_AS_TIMESTAMPS,
                    DeserializationFeature.FAIL_ON_UNKNOWN_PROPERTIES);
        };
    }
}

package com.whim.json.config;

import com.fasterxml.jackson.annotation.JsonFormat;
import com.whim.json.config.properties.DateTimeProperties;
import com.whim.json.deserializer.TrimStringDeserializer;
import com.whim.json.module.BigNumberJacksonModule;
import com.whim.json.utils.JsonUtils;
import org.springframework.boot.autoconfigure.AutoConfiguration;
import org.springframework.boot.autoconfigure.condition.ConditionalOnMissingBean;
import org.springframework.boot.jackson.autoconfigure.JacksonAutoConfiguration;
import org.springframework.boot.jackson.autoconfigure.JsonMapperBuilderCustomizer;
import org.springframework.boot.context.properties.EnableConfigurationProperties;
import org.springframework.context.annotation.Bean;
import tools.jackson.core.StreamWriteFeature;
import tools.jackson.databind.json.JsonMapper;
import tools.jackson.databind.module.SimpleModule;

import java.time.Instant;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.LocalTime;
import java.time.OffsetDateTime;
import java.time.ZonedDateTime;
import java.util.Date;
import java.util.TimeZone;

/**
 * @author Jince
 * @date 2026/03/27
 * @description Jackson 自动配置，统一日期、大数字与全局字符串处理。
 */
@AutoConfiguration(before = JacksonAutoConfiguration.class)
@EnableConfigurationProperties(DateTimeProperties.class)
public class JacksonConfig {
    /**
     * 配置 Jackson 全局日期时间格式与通用模块。
     *
     * @param props 日期时间配置
     * @return Jackson 构建器定制配置
     */
    @Bean
    public JsonMapperBuilderCustomizer serializationJsonMapperCustomizer(
            DateTimeProperties props) {
        TimeZone zone = TimeZone.getTimeZone(props.getZoneId());
        JsonFormat.Value dtFormat = JsonFormat.Value.forPattern(props.getDateTimePattern()).withTimeZone(zone);
        SimpleModule stringModule = new SimpleModule("stringModule")
                .addDeserializer(String.class, new TrimStringDeserializer());
        return builder -> builder
                .addModules(new BigNumberJacksonModule(), stringModule)
                .enable(StreamWriteFeature.WRITE_BIGDECIMAL_AS_PLAIN)
                .defaultTimeZone(zone)
                .withConfigOverride(LocalDateTime.class, o -> o.setFormat(JsonFormat.Value.forPattern(props.getDateTimePattern())))
                .withConfigOverride(LocalDate.class, o -> o.setFormat(JsonFormat.Value.forPattern(props.getDatePattern())))
                .withConfigOverride(LocalTime.class, o -> o.setFormat(JsonFormat.Value.forPattern(props.getTimePattern())))
                .withConfigOverride(Instant.class, o -> o.setFormat(dtFormat))
                .withConfigOverride(Date.class, o -> o.setFormat(dtFormat))
                .withConfigOverride(OffsetDateTime.class, o -> o.setFormat(dtFormat))
                .withConfigOverride(ZonedDateTime.class, o -> o.setFormat(dtFormat));
    }

    /**
     * 为未提供专用初始化器的容器绑定公共 JSON 映射器。
     *
     * @param jsonMapper Spring 管理的 JsonMapper
     * @return JsonUtils.Initializer
     */
    @Bean
    @ConditionalOnMissingBean(name = "jsonUtilsInitializer")
    public JsonUtils.Initializer jsonUtilsInitializer(JsonMapper jsonMapper) {
        return new JsonUtils.Initializer(jsonMapper);
    }
}

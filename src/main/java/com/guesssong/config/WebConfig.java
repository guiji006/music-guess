package com.guesssong.config;

import java.nio.file.Path;
import java.nio.file.Paths;

import org.springframework.context.annotation.Configuration;
import org.springframework.web.servlet.config.annotation.ResourceHandlerRegistry;
import org.springframework.web.servlet.config.annotation.WebMvcConfigurer;

@Configuration
public class WebConfig implements WebMvcConfigurer {

    private final AppProperties properties;

    public WebConfig(AppProperties properties) {
        this.properties = properties;
    }

    @Override
    public void addResourceHandlers(ResourceHandlerRegistry registry) {
        Path musicDir = Paths.get(properties.getMusicDir()).toAbsolutePath().normalize();
        String location = musicDir.toUri().toString();
        if (!location.endsWith("/")) {
            location = location + "/";
        }
        registry.addResourceHandler("/music/**")
                .addResourceLocations(location)
                // 直接读磁盘、不做长缓存；换歌后刷新即可
                .setCachePeriod(0)
                // 关闭 resource chain，避免音频文件被链式缓存吞掉 Range 请求
                .resourceChain(false);
    }
}

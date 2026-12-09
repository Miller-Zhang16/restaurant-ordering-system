package com.haomei.haomei;

import org.springframework.boot.SpringApplication;
import org.springframework.boot.autoconfigure.SpringBootApplication;
import org.springframework.scheduling.annotation.EnableScheduling;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.Paths;
import java.util.TimeZone;

@SpringBootApplication
@EnableScheduling
public class HaomeiApplication {
    public static void main(String[] args) throws IOException {
        // 统一时区，避免不同部署环境导致报表与日期筛选漂移
        TimeZone.setDefault(TimeZone.getTimeZone(
                System.getenv().getOrDefault("APP_TIMEZONE", "Asia/Shanghai")));
        // SQLite 与图片存储目录若不存在则创建，避免启动/上传时报错
        for (String dir : new String[] { "data", "uploads/dish-images" }) {
            Path p = Paths.get(dir);
            if (!Files.exists(p)) {
                Files.createDirectories(p);
            }
        }
        SpringApplication.run(HaomeiApplication.class, args);
    }
}


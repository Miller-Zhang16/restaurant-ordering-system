package com.haomei.haomei.service;

import com.haomei.haomei.dto.BackupFileResponse;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Service;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.Paths;
import java.sql.Connection;
import java.sql.DriverManager;
import java.sql.ResultSet;
import java.sql.Statement;
import java.time.Instant;
import java.time.LocalDateTime;
import java.time.format.DateTimeFormatter;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.stream.Stream;

/**
 * 数据库备份：每日凌晨 2 点用 VACUUM INTO 生成一致性快照，保留最近 7 份。
 */
@Service
public class BackupService {

    private static final Logger log = LoggerFactory.getLogger(BackupService.class);
    private static final int KEEP = 7;
    private static final DateTimeFormatter NAME_FORMAT = DateTimeFormatter.ofPattern("yyyyMMdd-HHmmss");

    private final JdbcTemplate jdbcTemplate;
    private final Path backupDir = Paths.get("data", "backups");

    public BackupService(JdbcTemplate jdbcTemplate) {
        this.jdbcTemplate = jdbcTemplate;
    }

    @Scheduled(cron = "0 0 2 * * *")
    public void scheduledBackup() {
        try {
            Path file = createBackup();
            log.info("每日数据库备份完成：{}", file.getFileName());
        } catch (Exception e) {
            log.error("每日数据库备份失败：{}", e.getMessage(), e);
        }
    }

    /** 生成一次备份并清理超出保留数量的旧文件 */
    public synchronized Path createBackup() throws IOException {
        Files.createDirectories(backupDir);
        String name = "haomei-" + NAME_FORMAT.format(LocalDateTime.now()) + ".db";
        Path target = backupDir.resolve(name);
        // VACUUM INTO 生成一致快照，不阻塞正常读写
        String sql = target.toAbsolutePath().toString().replace("'", "''");
        jdbcTemplate.execute("VACUUM INTO '" + sql + "'");
        prune();
        return target;
    }

    public List<BackupFileResponse> list() throws IOException {
        Files.createDirectories(backupDir);
        try (Stream<Path> stream = Files.list(backupDir)) {
            return stream
                    .filter(Files::isRegularFile)
                    .filter(p -> p.getFileName().toString().endsWith(".db"))
                    .sorted(Comparator.comparing((Path p) -> p.getFileName().toString()).reversed())
                    .map(this::toResponse)
                    .toList();
        }
    }

    /** 按文件名解析备份路径，禁止路径穿越 */
    public Path resolve(String name) {
        if (name == null || !name.matches("[A-Za-z0-9._-]+\\.db")) {
            throw new IllegalArgumentException("非法的备份文件名");
        }
        Path path = backupDir.resolve(name).normalize();
        if (!path.startsWith(backupDir.normalize())) {
            throw new IllegalArgumentException("非法的备份文件名");
        }
        return path;
    }

    public BackupFileResponse toResponse(Path file) {
        try {
            return new BackupFileResponse(
                    file.getFileName().toString(),
                    Files.size(file),
                    Instant.ofEpochMilli(Files.getLastModifiedTime(file).toMillis()));
        } catch (IOException e) {
            throw new IllegalArgumentException("读取备份信息失败：" + file.getFileName());
        }
    }

    /** 打开备份执行 SQLite integrity_check，验证文件可用性 */
    public Map<String, Object> verify(String name) {
        Path file = resolve(name);
        if (!Files.exists(file)) {
            throw new IllegalArgumentException("备份不存在：" + name);
        }
        try (Connection conn = DriverManager.getConnection("jdbc:sqlite:" + file.toAbsolutePath());
             Statement statement = conn.createStatement();
             ResultSet rs = statement.executeQuery("PRAGMA integrity_check")) {
            String result = rs.next() ? rs.getString(1) : "unknown";
            Map<String, Object> body = new LinkedHashMap<>();
            body.put("name", name);
            body.put("ok", "ok".equalsIgnoreCase(result));
            body.put("result", result);
            try {
                body.put("size", Files.size(file));
            } catch (IOException ignored) {
                body.put("size", 0L);
            }
            return body;
        } catch (Exception e) {
            throw new IllegalArgumentException("备份校验失败：" + e.getMessage());
        }
    }

    private void prune() throws IOException {
        List<Path> files;
        try (Stream<Path> stream = Files.list(backupDir)) {
            files = stream
                    .filter(Files::isRegularFile)
                    .filter(p -> p.getFileName().toString().endsWith(".db"))
                    .sorted(Comparator.comparing((Path p) -> p.getFileName().toString()).reversed())
                    .toList();
        }
        for (int i = KEEP; i < files.size(); i++) {
            Files.deleteIfExists(files.get(i));
        }
    }
}

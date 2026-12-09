package com.haomei.haomei.controller.admin;

import com.haomei.haomei.dto.BackupFileResponse;
import com.haomei.haomei.service.BackupService;
import jakarta.servlet.http.HttpServletResponse;
import org.springframework.http.HttpHeaders;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.*;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.LocalDateTime;
import java.time.format.DateTimeFormatter;
import java.util.List;

/**
 * 系统维护：数据库备份下载、备份列表与手动触发（仅店长）。
 */
@RestController
@RequestMapping("/api/admin/system")
@PreAuthorize("hasAuthority('ROLE_ADMIN')")
public class AdminSystemController {

    private final JdbcTemplate jdbcTemplate;
    private final BackupService backupService;

    public AdminSystemController(JdbcTemplate jdbcTemplate, BackupService backupService) {
        this.jdbcTemplate = jdbcTemplate;
        this.backupService = backupService;
    }

    @GetMapping("/backup")
    public void backup(HttpServletResponse response) throws IOException {
        Path tempFile = Files.createTempFile("haomei-backup-", ".db");
        Files.deleteIfExists(tempFile);
        String target = tempFile.toAbsolutePath().toString().replace("'", "''");
        try {
            // VACUUM INTO 生成一致的数据库快照，不阻塞正常写入
            jdbcTemplate.execute("VACUUM INTO '" + target + "'");
            byte[] content = Files.readAllBytes(tempFile);
            String filename = "haomei-backup-"
                    + DateTimeFormatter.ofPattern("yyyyMMdd-HHmmss").format(LocalDateTime.now())
                    + ".db";
            response.setHeader(HttpHeaders.CONTENT_DISPOSITION, "attachment; filename=\"" + filename + "\"");
            response.setContentType("application/octet-stream");
            response.setContentLength(content.length);
            response.getOutputStream().write(content);
            response.getOutputStream().flush();
        } finally {
            Files.deleteIfExists(tempFile);
        }
    }

    @GetMapping("/backups")
    public List<BackupFileResponse> backups() throws IOException {
        return backupService.list();
    }

    @PostMapping("/backups")
    public BackupFileResponse createBackup() throws IOException {
        return backupService.toResponse(backupService.createBackup());
    }

    @GetMapping("/backups/{name:.+}")
    public void downloadBackup(@PathVariable String name, HttpServletResponse response) throws IOException {
        Path file = backupService.resolve(name);
        if (!Files.exists(file)) {
            throw new IllegalArgumentException("备份不存在：" + name);
        }
        response.setHeader(HttpHeaders.CONTENT_DISPOSITION, "attachment; filename=\"" + name + "\"");
        response.setContentType("application/octet-stream");
        response.setContentLengthLong(Files.size(file));
        Files.copy(file, response.getOutputStream());
    }

    /** 校验备份文件完整性（SQLite integrity_check） */
    @GetMapping("/backups/{name:.+}/verify")
    public java.util.Map<String, Object> verifyBackup(@PathVariable String name) {
        return backupService.verify(name);
    }
}

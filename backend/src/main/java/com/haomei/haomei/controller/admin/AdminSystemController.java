package com.haomei.haomei.controller.admin;

import jakarta.servlet.http.HttpServletResponse;
import org.springframework.http.HttpHeaders;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.LocalDateTime;
import java.time.format.DateTimeFormatter;

/**
 * 系统维护：仅店长可下载数据库备份。
 */
@RestController
@RequestMapping("/api/admin/system")
@PreAuthorize("hasAuthority('ROLE_ADMIN')")
public class AdminSystemController {

    private final JdbcTemplate jdbcTemplate;

    public AdminSystemController(JdbcTemplate jdbcTemplate) {
        this.jdbcTemplate = jdbcTemplate;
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
}

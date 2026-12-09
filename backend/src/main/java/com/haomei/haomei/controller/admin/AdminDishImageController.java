package com.haomei.haomei.controller.admin;

import com.haomei.haomei.dto.DishResponse;
import com.haomei.haomei.entity.Dish;
import com.haomei.haomei.repository.DishRepository;
import com.haomei.haomei.service.websocket.MenuUpdateMessage;
import com.haomei.haomei.service.websocket.RealtimeNotificationService;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.MediaType;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.multipart.MultipartFile;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.time.Instant;

@RestController
@RequestMapping("/api/admin/dishes")
@PreAuthorize("hasAnyAuthority('ROLE_ADMIN', 'ROLE_CASHIER')")
public class AdminDishImageController {

    private static final long MAX_IMAGE_BYTES = 5L * 1024 * 1024;

    private final DishRepository dishRepository;
    private final RealtimeNotificationService realtimeNotificationService;
    private final Path storageDir;

    public AdminDishImageController(
            DishRepository dishRepository,
            RealtimeNotificationService realtimeNotificationService,
            @Value("${app.images.storageDir}") String storageDir
    ) {
        this.dishRepository = dishRepository;
        this.realtimeNotificationService = realtimeNotificationService;
        this.storageDir = Path.of(storageDir);
        try {
            Files.createDirectories(this.storageDir);
        } catch (IOException e) {
            throw new RuntimeException("Failed to create image storage directory", e);
        }
    }

    @PostMapping(value = "/{id}/image", consumes = MediaType.MULTIPART_FORM_DATA_VALUE)
    public DishResponse upload(@PathVariable Long id, @RequestPart("file") MultipartFile file) throws IOException {
        if (file == null || file.isEmpty()) {
            throw new IllegalArgumentException("请选择要上传的图片文件");
        }
        if (file.getSize() > MAX_IMAGE_BYTES) {
            throw new IllegalArgumentException("图片大小不能超过 5MB");
        }
        Dish dish = dishRepository.findById(id).orElseThrow(() -> new IllegalArgumentException("Dish not found: " + id));

        // 不信任原始扩展名，按文件头识别真实格式，避免上传 HTML/SVG 造成存储型 XSS
        String ext = detectImageExtension(file);
        String filename = "dish-" + id + "-upload-" + Instant.now().toEpochMilli() + "." + ext;
        Path target = storageDir.resolve(filename).normalize();
        Files.copy(file.getInputStream(), target, StandardCopyOption.REPLACE_EXISTING);

        dish.setImageFilename(filename);
        Dish saved = dishRepository.save(dish);

        DishResponse resp = new DishResponse(
                saved.getId(),
                saved.getName(),
                saved.getDescription(),
                saved.getPrice(),
                saved.getLargePrice(),
                saved.isAvailable(),
                saved.getCategory().name(),
                saved.getPortionOption() == null ? "BOTH" : saved.getPortionOption().name(),
                "/api/images/" + saved.getImageFilename(),
                saved.getCostPrice(),
                saved.getStock()
        );
        realtimeNotificationService.broadcastMenuUpdate(new MenuUpdateMessage("UPDATED", saved.getId(), saved.getName(), resp.imageUrl()));
        return resp;
    }

    private String detectImageExtension(MultipartFile file) throws IOException {
        byte[] header = new byte[12];
        int read;
        try (var in = file.getInputStream()) {
            read = in.read(header);
        }

        if (read >= 8
                && (header[0] & 0xFF) == 0x89 && header[1] == 'P' && header[2] == 'N' && header[3] == 'G'
                && (header[4] & 0xFF) == 0x0D && (header[5] & 0xFF) == 0x0A
                && (header[6] & 0xFF) == 0x1A && (header[7] & 0xFF) == 0x0A) {
            return "png";
        }
        if (read >= 3 && (header[0] & 0xFF) == 0xFF && (header[1] & 0xFF) == 0xD8 && (header[2] & 0xFF) == 0xFF) {
            return "jpg";
        }
        if (read >= 12
                && header[0] == 'R' && header[1] == 'I' && header[2] == 'F' && header[3] == 'F'
                && header[8] == 'W' && header[9] == 'E' && header[10] == 'B' && header[11] == 'P') {
            return "webp";
        }
        throw new IllegalArgumentException("仅支持 JPG/PNG/WEBP 格式的图片");
    }
}


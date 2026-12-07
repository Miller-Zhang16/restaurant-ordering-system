package com.haomei.haomei.service;

import com.haomei.haomei.dto.TableResolveResponse;
import com.haomei.haomei.dto.TableSessionResponse;
import com.haomei.haomei.entity.OrderStatus;
import com.haomei.haomei.entity.TableSession;
import com.haomei.haomei.repository.OrderRepository;
import com.haomei.haomei.repository.TableSessionRepository;
import com.google.zxing.BarcodeFormat;
import com.google.zxing.WriterException;
import com.google.zxing.client.j2se.MatrixToImageWriter;
import com.google.zxing.common.BitMatrix;
import com.google.zxing.qrcode.QRCodeWriter;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.io.ByteArrayOutputStream;
import java.util.Base64;
import java.util.Comparator;
import java.util.EnumSet;
import java.util.List;
import java.util.UUID;

@Service
public class TableSessionService {
    private final TableSessionRepository repo;
    private final OrderRepository orderRepository;
    private final String configuredBaseUrl;

    public TableSessionService(
            TableSessionRepository repo,
            OrderRepository orderRepository,
            @Value("${app.site.baseUrl:}") String configuredBaseUrl
    ) {
        this.repo = repo;
        this.orderRepository = orderRepository;
        this.configuredBaseUrl = configuredBaseUrl;
    }

    public TableResolveResponse resolve(String token) {
        TableSession t = repo.findByToken(token).orElseThrow(() -> new IllegalArgumentException("无效二维码/桌台token"));
        return new TableResolveResponse(t.getTableNo());
    }

    public List<TableSessionResponse> listAll(String frontendBaseUrl) {
        String effectiveBase = resolveBaseUrl(frontendBaseUrl);
        List<TableSession> tables = repo.findAll().stream()
                .sorted(Comparator.comparingInt(TableSession::getTableNo))
                .toList();

        // 二维码由地址实时生成，属于派生数据，不再写回数据库
        return tables.stream()
                .map(t -> toResponse(t, effectiveBase))
                .toList();
    }

    @Transactional
    public TableSessionResponse regenerateToken(Integer tableNo, String frontendBaseUrl) {
        TableSession table = repo.findByTableNo(tableNo)
                .orElseThrow(() -> new IllegalArgumentException("桌台不存在: " + tableNo));
        table.setToken(UUID.randomUUID().toString().replace("-", ""));
        TableSession saved = repo.save(table);
        return toResponse(saved, resolveBaseUrl(frontendBaseUrl));
    }

    private TableSessionResponse toResponse(TableSession t, String effectiveBase) {
        String url = effectiveBase + "/?t=" + t.getToken();
        long activeOrderCount = orderRepository.countByTableNoAndStatusIn(
                t.getTableNo(),
                EnumSet.of(OrderStatus.WAIT_PAY, OrderStatus.PENDING, OrderStatus.COOKING)
        );
        boolean inUse = activeOrderCount > 0;
        return new TableSessionResponse(
                t.getTableNo(),
                t.getToken(),
                url,
                generateQrDataUrl(url),
                inUse,
                activeOrderCount,
                inUse ? "正在用餐" : "空闲"
        );
    }

    private String resolveBaseUrl(String frontendBaseUrl) {
        if (configuredBaseUrl != null && !configuredBaseUrl.isBlank()) {
            return normalizeUrl(configuredBaseUrl);
        }
        if (frontendBaseUrl != null && !frontendBaseUrl.isBlank()) {
            return normalizeUrl(frontendBaseUrl);
        }
        return "http://localhost:5173";
    }

    private String normalizeUrl(String url) {
        String u = url.trim();
        if (u.endsWith("/")) u = u.substring(0, u.length() - 1);
        return u;
    }

    private String generateQrDataUrl(String text) {
        try {
            BitMatrix matrix = new QRCodeWriter().encode(text, BarcodeFormat.QR_CODE, 320, 320);
            ByteArrayOutputStream out = new ByteArrayOutputStream();
            MatrixToImageWriter.writeToStream(matrix, "PNG", out);
            return "data:image/png;base64," + Base64.getEncoder().encodeToString(out.toByteArray());
        } catch (WriterException | java.io.IOException e) {
            throw new IllegalStateException("生成二维码失败: " + text, e);
        }
    }
}

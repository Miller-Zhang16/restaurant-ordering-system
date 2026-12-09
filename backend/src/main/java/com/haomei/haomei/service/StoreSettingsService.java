package com.haomei.haomei.service;

import com.haomei.haomei.dto.StoreSettingsResponse;
import com.haomei.haomei.dto.StoreSettingsUpdateRequest;
import com.haomei.haomei.entity.StoreSettings;
import com.haomei.haomei.repository.StoreSettingsRepository;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.Instant;

@Service
public class StoreSettingsService {

    private static final String DEFAULT_STORE_NAME = "好美餐厅";
    private static final String DEFAULT_FOOTER = "谢谢惠顾，欢迎再次光临";

    private final StoreSettingsRepository repository;

    public StoreSettingsService(StoreSettingsRepository repository) {
        this.repository = repository;
    }

    @Transactional(readOnly = true)
    public StoreSettingsResponse get() {
        return repository.findById(StoreSettings.SINGLETON_ID)
                .map(this::toResponse)
                .orElseGet(this::defaults);
    }

    @Transactional
    public StoreSettingsResponse update(StoreSettingsUpdateRequest req) {
        StoreSettings settings = repository.findById(StoreSettings.SINGLETON_ID)
                .orElseGet(() -> {
                    StoreSettings created = new StoreSettings();
                    created.setId(StoreSettings.SINGLETON_ID);
                    return created;
                });
        settings.setStoreName(req.storeName().trim());
        settings.setAddress(trimToNull(req.address()));
        settings.setPhone(trimToNull(req.phone()));
        settings.setFooterText(trimToNull(req.footerText()));
        settings.setShowItems(req.showItems() == null || req.showItems());
        settings.setUpdatedAt(Instant.now());
        return toResponse(repository.save(settings));
    }

    private StoreSettingsResponse defaults() {
        return new StoreSettingsResponse(DEFAULT_STORE_NAME, null, null, DEFAULT_FOOTER, true, null);
    }

    private StoreSettingsResponse toResponse(StoreSettings settings) {
        return new StoreSettingsResponse(
                settings.getStoreName(),
                settings.getAddress(),
                settings.getPhone(),
                settings.getFooterText(),
                settings.isShowItems(),
                settings.getUpdatedAt()
        );
    }

    private String trimToNull(String value) {
        if (value == null) {
            return null;
        }
        String trimmed = value.trim();
        return trimmed.isEmpty() ? null : trimmed;
    }
}

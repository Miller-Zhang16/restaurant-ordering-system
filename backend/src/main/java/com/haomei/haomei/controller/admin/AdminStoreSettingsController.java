package com.haomei.haomei.controller.admin;

import com.haomei.haomei.dto.StoreSettingsResponse;
import com.haomei.haomei.dto.StoreSettingsUpdateRequest;
import com.haomei.haomei.service.StoreSettingsService;
import jakarta.validation.Valid;
import org.springframework.web.bind.annotation.*;

@RestController
@RequestMapping("/api/admin/settings")
public class AdminStoreSettingsController {

    private final StoreSettingsService storeSettingsService;

    public AdminStoreSettingsController(StoreSettingsService storeSettingsService) {
        this.storeSettingsService = storeSettingsService;
    }

    @GetMapping("/store")
    public StoreSettingsResponse getStoreSettings() {
        return storeSettingsService.get();
    }

    @PutMapping("/store")
    public StoreSettingsResponse updateStoreSettings(@Valid @RequestBody StoreSettingsUpdateRequest req) {
        return storeSettingsService.update(req);
    }
}

package ua.moki.modules.marketplaces.controllers;

import lombok.RequiredArgsConstructor;
import org.springframework.format.annotation.DateTimeFormat;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.*;
import ua.moki.modules.marketplaces.dtos.MarketplaceSyncResultDTO;
import ua.moki.modules.marketplaces.dtos.MarketplaceSyncStatusDTO;
import ua.moki.modules.marketplaces.services.MarketplaceSyncService;
import ua.moki.modules.orders.utils.enums.MarketplaceType;

import java.time.LocalDate;
import java.time.OffsetDateTime;
import java.time.ZoneId;
import java.util.List;

@RestController
@RequestMapping("/marketplaces")
@RequiredArgsConstructor
@PreAuthorize("hasAnyRole('ADMIN', 'MANAGER')")
public class MarketplaceSyncController {

    private final MarketplaceSyncService marketplaceSyncService;

    @GetMapping("/status")
    public ResponseEntity<List<MarketplaceSyncStatusDTO>> getStatuses() {
        return ResponseEntity.ok(marketplaceSyncService.getStatuses());
    }

    @PostMapping("/sync")
    public ResponseEntity<List<MarketplaceSyncResultDTO>> syncAll(
            @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate fromDate) {
        return ResponseEntity.ok(marketplaceSyncService.syncAll(toOffset(fromDate)));
    }

    @PostMapping("/{marketplaceType}/sync")
    public ResponseEntity<MarketplaceSyncResultDTO> sync(
            @PathVariable MarketplaceType marketplaceType,
            @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate fromDate) {
        return ResponseEntity.ok(marketplaceSyncService.sync(marketplaceType, toOffset(fromDate)));
    }

    private OffsetDateTime toOffset(LocalDate date) {
        return date == null ? null : date.atStartOfDay(ZoneId.of("Europe/Kyiv")).toOffsetDateTime();
    }
}

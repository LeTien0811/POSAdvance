package com.posadvance.platform.inventory.internal.inventory.controller;

import com.posadvance.platform.inventory.api.InventoryHoldApi;
import com.posadvance.platform.common.context.CurrentActorContextProvider;
import com.posadvance.platform.common.exception.BusinessException;
import lombok.RequiredArgsConstructor;
import org.springframework.web.bind.annotation.*;
import org.springframework.http.*;
import java.util.*;

@RestController @RequiredArgsConstructor @RequestMapping("/api/v1/catalog/inventory")
public class InventoryReservationReadController {
    private final InventoryHoldApi holds;
    private final CurrentActorContextProvider actors;
    @GetMapping("/availability")
    public ResponseEntity<List<InventoryHoldApi.Availability>> availability(@RequestParam String storeId,@RequestParam List<String> productIds){return ResponseEntity.ok().cacheControl(CacheControl.noStore()).body(holds.availability(merchant(),storeId,productIds));}
    @GetMapping("/lot-availability")
    public ResponseEntity<List<InventoryHoldApi.LotAvailability>> lots(@RequestParam String storeId,@RequestParam String productId,@RequestParam(defaultValue="0") int page,@RequestParam(defaultValue="20") int size){return ResponseEntity.ok().cacheControl(CacheControl.noStore()).body(holds.lotAvailability(merchant(),storeId,productId,page,size));}
    @GetMapping("/reservations/{id}")
    public ResponseEntity<InventoryHoldApi.Detail> reservation(@PathVariable UUID id){return ResponseEntity.ok().cacheControl(CacheControl.noStore()).body(holds.read(id));}
    private String merchant(){var a=actors.current();if(a==null || a.merchantId()==null)throw new BusinessException("RESERVATION_ACCESS_DENIED",HttpStatus.FORBIDDEN);return a.merchantId();}
}

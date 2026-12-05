package com.healthcare.bloodbank.controller;

import com.healthcare.bloodbank.dto.BloodBankResponse;
import com.healthcare.bloodbank.dto.InventoryUpdateRequest;
import com.healthcare.bloodbank.service.BloodBankService;
import com.healthcare.common.response.ApiResponse;
import com.healthcare.security.principal.Actor;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.web.bind.annotation.*;

import java.util.List;

@RestController
@RequestMapping("/api/v1/blood-banks")
@RequiredArgsConstructor
public class BloodBankController {

    private final BloodBankService service;

    @GetMapping
    public ApiResponse<List<BloodBankResponse>> search(@RequestParam(required = false) String bloodGroup,
                                                       @RequestParam(required = false) Boolean openOnly,
                                                       @RequestParam(required = false) String searchQuery,
                                                       @RequestParam(required = false) String search) {
        return ApiResponse.success(service.search(bloodGroup, openOnly, searchQuery != null ? searchQuery : search),
                "Blood banks fetched");
    }

    @GetMapping("/{id}")
    public ApiResponse<BloodBankResponse> get(@PathVariable String id) {
        return ApiResponse.success(service.get(id), "Blood bank fetched");
    }

    @PutMapping("/{id}/inventory")
    public ApiResponse<BloodBankResponse> updateInventory(Actor actor, @PathVariable String id,
                                                          @Valid @RequestBody InventoryUpdateRequest request) {
        return ApiResponse.success(service.updateInventory(actor, id, request), "Inventory updated");
    }
}

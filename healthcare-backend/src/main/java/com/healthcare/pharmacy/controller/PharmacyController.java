package com.healthcare.pharmacy.controller;

import com.healthcare.common.response.ApiResponse;
import com.healthcare.pharmacy.dto.*;
import com.healthcare.pharmacy.service.PharmacyService;
import com.healthcare.security.principal.Actor;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.*;

import java.util.List;

@RestController
@RequestMapping("/api/v1/pharmacy")
@RequiredArgsConstructor
public class PharmacyController {

    private final PharmacyService pharmacyService;

    @GetMapping("/medicines")
    public ApiResponse<List<MedicineResponse>> medicines(@RequestParam(required = false) String category,
                                                         @RequestParam(required = false) String query) {
        return ApiResponse.success(pharmacyService.medicines(category, query), "Medicines fetched");
    }

    @GetMapping("/medicines/{id}")
    public ApiResponse<MedicineResponse> medicine(@PathVariable String id) {
        return ApiResponse.success(pharmacyService.medicine(id), "Medicine fetched");
    }

    @GetMapping("/orders")
    public ApiResponse<List<OrderResponse>> orders(Actor actor) {
        return ApiResponse.success(pharmacyService.myOrders(actor), "Orders fetched");
    }

    @PostMapping("/orders")
    @ResponseStatus(HttpStatus.CREATED)
    public ApiResponse<OrderResponse> create(Actor actor, @Valid @RequestBody CreateOrderRequest request,
                                             @RequestHeader(value = "Idempotency-Key", required = false) String key) {
        return ApiResponse.success(pharmacyService.createOrder(actor, request, key),
                "Order placed. Payment is due on delivery; nothing was charged");
    }

    @PostMapping("/orders/{id}/cancel")
    public ApiResponse<OrderResponse> cancel(Actor actor, @PathVariable String id) {
        return ApiResponse.success(pharmacyService.cancelByPatient(actor, id), "Order cancelled");
    }

    // ---- verified pharmacy staff ----

    @GetMapping("/pharmacies/{pharmacyId}/orders")
    public ApiResponse<List<OrderResponse>> pharmacyOrders(Actor actor, @PathVariable String pharmacyId) {
        return ApiResponse.success(pharmacyService.pharmacyOrders(actor, pharmacyId), "Pharmacy orders fetched");
    }

    @PostMapping("/orders/{id}/prescription-review")
    public ApiResponse<OrderResponse> review(Actor actor, @PathVariable String id,
                                             @Valid @RequestBody PrescriptionReviewRequest request) {
        return ApiResponse.success(pharmacyService.review(actor, id, request), "Prescription review recorded");
    }

    @PostMapping("/orders/{id}/status")
    public ApiResponse<OrderResponse> advance(Actor actor, @PathVariable String id, @Valid @RequestBody OrderStatusRequest request) {
        return ApiResponse.success(pharmacyService.advance(actor, id, request), "Order updated");
    }

    @PatchMapping("/medicines/{id}/stock")
    public ApiResponse<MedicineResponse> stock(Actor actor, @PathVariable String id, @Valid @RequestBody StockUpdateRequest request) {
        return ApiResponse.success(pharmacyService.updateStock(actor, id, request), "Stock updated");
    }
}

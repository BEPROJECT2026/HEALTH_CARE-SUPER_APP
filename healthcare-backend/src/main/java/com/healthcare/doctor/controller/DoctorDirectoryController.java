package com.healthcare.doctor.controller;

import com.healthcare.common.response.ApiResponse;
import com.healthcare.doctor.dto.DoctorDirectoryResponse;
import com.healthcare.doctor.dto.DoctorSearchFilter;
import com.healthcare.doctor.service.DoctorDirectoryService;
import lombok.RequiredArgsConstructor;
import org.springframework.web.bind.annotation.*;

import java.math.BigDecimal;
import java.util.List;

/** Plural routes used by the web, Android and iOS clients. Any authenticated user may search. */
@RestController
@RequestMapping("/api/v1/doctors")
@RequiredArgsConstructor
public class DoctorDirectoryController {

    private final DoctorDirectoryService directoryService;

    @GetMapping
    public ApiResponse<List<DoctorDirectoryResponse>> search(
            @RequestParam(required = false) String specialization,
            @RequestParam(required = false) String location,
            @RequestParam(required = false) String consultationType,
            @RequestParam(required = false) BigDecimal minRating,
            @RequestParam(required = false) BigDecimal maxFee,
            @RequestParam(required = false) Integer experienceYears,
            @RequestParam(required = false) Boolean availableToday,
            @RequestParam(required = false) String searchQuery,
            @RequestParam(required = false) String search) {
        DoctorSearchFilter filter = new DoctorSearchFilter(specialization, location, consultationType, minRating, maxFee,
                experienceYears, availableToday, searchQuery != null ? searchQuery : search);
        return ApiResponse.success(directoryService.search(filter), "Doctors fetched");
    }

    @GetMapping("/{id}")
    public ApiResponse<DoctorDirectoryResponse> get(@PathVariable String id) {
        return ApiResponse.success(directoryService.get(id), "Doctor fetched");
    }
}

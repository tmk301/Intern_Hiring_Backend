package com.internhiring.backend.controller;

import com.internhiring.backend.dto.AddressCoordinateResponse;
import com.internhiring.backend.dto.CompanyResponse;
import com.internhiring.backend.service.RecruiterApplicationService;
import lombok.RequiredArgsConstructor;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import java.util.List;

@RestController
@RequestMapping("/api/companies")
@RequiredArgsConstructor
public class CompanyController {

    private final RecruiterApplicationService applicationService;

    @GetMapping
    public ResponseEntity<List<CompanyResponse>> getCompanies() {
        return ResponseEntity.ok(applicationService.getApprovedCompanyProfiles());
    }

    @GetMapping("/{id}")
    public ResponseEntity<CompanyResponse> getCompany(@PathVariable Long id) {
        return ResponseEntity.ok(applicationService.getCompanyProfileById(id));
    }
    
    @GetMapping("/search-by-location")
    public ResponseEntity<List<AddressCoordinateResponse>> searchByLocation(@RequestParam String keyword) {
        List<AddressCoordinateResponse> filteredCompanies = applicationService.searchCompanyAddressesByLocation(keyword);
        return ResponseEntity.ok(filteredCompanies);
    }

    @GetMapping("/recruiter/{recruiterId}")
    public ResponseEntity<CompanyResponse> getCompanyByRecruiter(@PathVariable Long recruiterId) {
        return ResponseEntity.ok(applicationService.getCompanyProfileByRecruiterId(recruiterId));
    }
}

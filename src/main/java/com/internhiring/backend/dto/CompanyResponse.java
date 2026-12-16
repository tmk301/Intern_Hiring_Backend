package com.internhiring.backend.dto;

import java.time.LocalDateTime;

public record CompanyResponse(
        Long id,
        Long recruiterId,
        String recruiterEmail,
        Long recruiterApplicationId,
        String logoUrl,
        String coverUrl,
        String companyFullName,
        String companyDisplayName,
        String taxCode,
        String billingAddress,
        String companySize,
        String companyPhone,
        String companyWebsite,
        String companyIntro,
        String addresses,
        String galleryUrls,
        String mapUrl,
        LocalDateTime createdAt,
        LocalDateTime updatedAt,
        SlaMetricsResponse slaMetrics,
        Boolean partnerActive) {
    public CompanyResponse(
            Long id,
            Long recruiterId,
            String recruiterEmail,
            Long recruiterApplicationId,
            String logoUrl,
            String coverUrl,
            String companyFullName,
            String companyDisplayName,
            String taxCode,
            String billingAddress,
            String companySize,
            String companyPhone,
            String companyWebsite,
            String companyIntro,
            String addresses,
            String galleryUrls,
            String mapUrl,
            LocalDateTime createdAt,
            LocalDateTime updatedAt,
            SlaMetricsResponse slaMetrics
    ) {
        this(id, recruiterId, recruiterEmail, recruiterApplicationId, logoUrl, coverUrl,
                companyFullName, companyDisplayName, taxCode, billingAddress, companySize,
                companyPhone, companyWebsite, companyIntro, addresses, galleryUrls, mapUrl,
                createdAt, updatedAt, slaMetrics, false);
    }

    public CompanyResponse(
            Long id,
            Long recruiterId,
            String recruiterEmail,
            Long recruiterApplicationId,
            String logoUrl,
            String coverUrl,
            String companyFullName,
            String companyDisplayName,
            String taxCode,
            String billingAddress,
            String companySize,
            String companyPhone,
            String companyWebsite,
            String companyIntro,
            String addresses,
            String galleryUrls,
            String mapUrl,
            LocalDateTime createdAt,
            LocalDateTime updatedAt
    ) {
        this(id, recruiterId, recruiterEmail, recruiterApplicationId, logoUrl, coverUrl,
                companyFullName, companyDisplayName, taxCode, billingAddress, companySize,
                companyPhone, companyWebsite, companyIntro, addresses, galleryUrls, mapUrl,
                createdAt, updatedAt, null, false);
    }
}

package com.internhiring.backend.dto;

public record AddressCoordinateResponse(
    Long companyId,
    String companyName,
    String fullAddress,
    double x,
    double y
) {
}
package com.internhiring.backend.dto;

public record AddressCoordinateResponse(
    String fullAddress,
    double x,
    double y
) {
}
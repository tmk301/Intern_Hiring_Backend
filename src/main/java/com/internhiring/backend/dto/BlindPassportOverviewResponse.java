package com.internhiring.backend.dto;

import java.util.List;

public record BlindPassportOverviewResponse(
        BlindCvResponse activeBlindCv,
        List<VivaSessionResponse> workProofs
) {
}

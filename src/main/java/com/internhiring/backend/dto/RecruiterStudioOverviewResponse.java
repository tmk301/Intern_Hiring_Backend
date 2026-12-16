package com.internhiring.backend.dto;

import java.util.List;

public record RecruiterStudioOverviewResponse(
        boolean partnerActive,
        long activeVisibleJobs,
        Integer maxActiveVisibleJobs,
        long aiDraftsUsed30d,
        Integer aiDraftsLimit30d,
        List<StudioTemplateResponse> templates
) {
}

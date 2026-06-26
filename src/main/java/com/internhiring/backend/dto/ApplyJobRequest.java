package com.internhiring.backend.dto;

import jakarta.validation.constraints.NotBlank;
import lombok.Data;

@Data
public class ApplyJobRequest {

    @NotBlank(message = "{cv.id.not_blank}")
    private String cvId;

}
package com.internhiring.backend.dto;

import jakarta.validation.constraints.NotBlank;
import lombok.Data;

@Data
public class UpdateJobStatusRequest {

    @NotBlank(message = "Status is required")
    private String status;

}
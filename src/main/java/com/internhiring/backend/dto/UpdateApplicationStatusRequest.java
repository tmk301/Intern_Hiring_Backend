package com.internhiring.backend.dto;

import jakarta.validation.constraints.Size;
import lombok.Data;

import java.util.List;

@Data
public class UpdateApplicationStatusRequest {
    private String status;
    private List<String> rejectionTags;
    @Size(max = 1000, message = "Rejection note must not exceed 1000 characters")
    private String rejectionNote;
}
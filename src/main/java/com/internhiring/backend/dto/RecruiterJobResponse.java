package com.internhiring.backend.dto;

import lombok.Data;

@Data
public class RecruiterJobResponse {
    private Long id;
    private String title;
    private String company;
    private String employer_name;
    private String employer_email;
    private String location;
    private String type;
    private String salary;
    private String description;
    private String status;
    private String created_at;
    private String updated_at;
    private String deleted_at;
}
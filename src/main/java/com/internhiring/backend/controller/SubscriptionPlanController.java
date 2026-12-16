package com.internhiring.backend.controller;

import com.internhiring.backend.dto.SubscriptionPlanResponse;
import com.internhiring.backend.entity.Role;
import com.internhiring.backend.service.SubscriptionPlanService;
import lombok.RequiredArgsConstructor;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import java.util.List;

@RestController
@RequestMapping("/api/subscription-plans")
@RequiredArgsConstructor
public class SubscriptionPlanController {

    private final SubscriptionPlanService subscriptionPlanService;

    @GetMapping
    public ResponseEntity<List<SubscriptionPlanResponse>> getActivePlans(
            @RequestParam(required = false) Role targetRole) {
        return ResponseEntity.ok(subscriptionPlanService.getActivePlans(targetRole));
    }
}

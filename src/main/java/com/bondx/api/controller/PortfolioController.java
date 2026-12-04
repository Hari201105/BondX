package com.bondx.api.controller;

import com.bondx.api.dto.HealthResponse;
import com.bondx.api.service.BondApiService;
import com.bondx.io.model.BatchEvaluationRequest;
import com.bondx.io.model.BatchEvaluationResult;
import org.springframework.boot.autoconfigure.condition.ConditionalOnWebApplication;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import java.time.Instant;
import java.util.Objects;

/**
 * REST endpoints for batch portfolio evaluation and service health checks.
 */
@RestController
@RequestMapping("/api/v1")
@ConditionalOnWebApplication(type = ConditionalOnWebApplication.Type.SERVLET)
public class PortfolioController {

    private final BondApiService bondApiService;

    public PortfolioController(BondApiService bondApiService) {
        this.bondApiService = Objects.requireNonNull(bondApiService, "bondApiService must not be null");
    }

    @GetMapping("/health")
    public HealthResponse health() {
        return new HealthResponse("UP", "bondx", Instant.now());
    }

    @PostMapping("/portfolio/evaluate")
    public BatchEvaluationResult evaluatePortfolio(
            @RequestBody BatchEvaluationRequest request,
            @RequestParam(defaultValue = "false") boolean parallel
    ) {
        return bondApiService.evaluatePortfolio(request, parallel);
    }
}

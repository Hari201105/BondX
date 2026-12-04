package com.bondx.api.controller;

import com.bondx.api.dto.BondPriceRequest;
import com.bondx.api.dto.BondRiskRequest;
import com.bondx.api.dto.BondYtmRequest;
import com.bondx.api.dto.ElasticityEvaluationRequest;
import com.bondx.api.dto.MarketValuationRequest;
import com.bondx.api.service.BondApiService;
import com.bondx.io.model.BondEvaluationRequest;
import com.bondx.io.model.BondEvaluationResult;
import com.bondx.io.model.ElasticityOutput;
import com.bondx.io.model.MarketValuationOutput;
import com.bondx.io.model.PricingOutput;
import com.bondx.io.model.RiskOutput;
import com.bondx.io.model.YtmOutput;
import jakarta.validation.Valid;
import org.springframework.boot.autoconfigure.condition.ConditionalOnWebApplication;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import java.util.Objects;

/**
 * REST endpoints for single-bond pricing, YTM solving, risk analytics, market valuation, and elasticity.
 */
@RestController
@RequestMapping("/api/v1/bonds")
@ConditionalOnWebApplication(type = ConditionalOnWebApplication.Type.SERVLET)
public class BondCalculationController {

    private final BondApiService bondApiService;

    public BondCalculationController(BondApiService bondApiService) {
        this.bondApiService = Objects.requireNonNull(bondApiService, "bondApiService must not be null");
    }

    @PostMapping("/evaluate")
    public BondEvaluationResult evaluate(@RequestBody BondEvaluationRequest request) {
        return bondApiService.evaluateBond(request);
    }

    @PostMapping("/price")
    public PricingOutput price(@Valid @RequestBody BondPriceRequest request) {
        return bondApiService.price(request);
    }

    @PostMapping("/ytm")
    public YtmOutput solveYtm(@Valid @RequestBody BondYtmRequest request) {
        return bondApiService.solveYtm(request);
    }

    @PostMapping("/risk")
    public RiskOutput calculateRisk(@Valid @RequestBody BondRiskRequest request) {
        return bondApiService.calculateRisk(request);
    }

    @PostMapping("/market-valuation")
    public MarketValuationOutput evaluateMarketValuation(@Valid @RequestBody MarketValuationRequest request) {
        return bondApiService.evaluateMarketValuation(request);
    }

    @PostMapping("/elasticity")
    public ElasticityOutput evaluateElasticity(@Valid @RequestBody ElasticityEvaluationRequest request) {
        return bondApiService.evaluateElasticity(request);
    }
}

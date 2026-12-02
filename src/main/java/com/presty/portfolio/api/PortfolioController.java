package com.presty.portfolio.api;

import com.presty.identity.AuthenticatedUser;
import com.presty.portfolio.PortfolioSummaryView;
import com.presty.portfolio.UpcomingDueInstallmentView;
import com.presty.portfolio.application.PortfolioService;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import java.util.List;

@RestController
@RequestMapping("/api/v1/portfolio")
@PreAuthorize("hasAnyRole('LENDER', 'ADMIN')")
@Tag(name = "Portfolio", description = "Read-only lender portfolio summary and upcoming due installment analytics")
public class PortfolioController {

    private final PortfolioService portfolioService;

    public PortfolioController(PortfolioService portfolioService) {
        this.portfolioService = portfolioService;
    }

    @GetMapping("/summary")
    @Operation(summary = "Retrieve authenticated lender's portfolio summary reconciled against the ledger")
    public PortfolioSummaryView getSummary(@AuthenticationPrincipal AuthenticatedUser actor) {
        return portfolioService.getSummary(actor);
    }

    @GetMapping("/upcoming-due")
    @Operation(summary = "List open overdue and upcoming installments due within the specified days window (default 7, max 90)")
    public List<UpcomingDueInstallmentView> getUpcomingDue(
            @AuthenticationPrincipal AuthenticatedUser actor,
            @RequestParam(defaultValue = "7") int days
    ) {
        return portfolioService.getUpcomingDue(actor, days);
    }
}

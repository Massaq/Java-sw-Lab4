package ua.kpi.comsys.vthreads;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.Timeout;

import java.math.BigDecimal;
import java.util.List;

import static org.junit.jupiter.api.Assertions.*;

class FinancialScoringEngineTest {

    private final CreditRequest validRequest = new CreditRequest(
            "1234567890",
            new BigDecimal("50000.00"),
            24
    );

    private static class DeterministicAgencyClient extends CreditAgencyClient {
        private final int fixedScore;
        private final boolean blacklisted;

        DeterministicAgencyClient(int fixedScore, boolean blacklisted) {
            super(10L, 20L, 0.0);
            this.fixedScore = fixedScore;
            this.blacklisted = blacklisted;
        }

        @Override
        public RiskScore generateScore(String agencyName) {
            return new RiskScore(agencyName, fixedScore, blacklisted);
        }
    }

    @Test
    @Timeout(3)
    void allThreeEngines_ShouldApproveHighScoreWithoutBlacklist() {
        var client = new DeterministicAgencyClient(750, false);

        try (var tp = new ThreadPoolScoringEngine(10, client)) {
            List<FinancialScoringEngine> engines = List.of(
                    tp,
                    new CompletableFutureScoringEngine(client),
                    new VirtualThreadScoringEngine(client)
            );

            for (FinancialScoringEngine engine : engines) {
                ScoringVerdict verdict = engine.evaluateRequest(validRequest);
                assertNotNull(verdict);
                assertTrue(verdict.traceId().startsWith("TRACE-FIN-"));
                assertEquals(validRequest, verdict.request());
                assertEquals(750, verdict.finalScore());
                assertTrue(verdict.approved());
            }
        }
    }

    @Test
    @Timeout(3)
    void allThreeEngines_ShouldRejectAndZeroScoreWhenBlacklisted() {
        var client = new DeterministicAgencyClient(800, true);

        try (var tp = new ThreadPoolScoringEngine(10, client)) {
            List<FinancialScoringEngine> engines = List.of(
                    tp,
                    new CompletableFutureScoringEngine(client),
                    new VirtualThreadScoringEngine(client)
            );

            for (FinancialScoringEngine engine : engines) {
                ScoringVerdict verdict = engine.evaluateRequest(validRequest);
                assertEquals(0, verdict.finalScore());
                assertFalse(verdict.approved());
            }
        }
    }

    @Test
    @Timeout(3)
    void allThreeEngines_ShouldRejectWhenScoreBelowThreshold() {
        var client = new DeterministicAgencyClient(649, false);

        try (var tp = new ThreadPoolScoringEngine(10, client)) {
            List<FinancialScoringEngine> engines = List.of(
                    tp,
                    new CompletableFutureScoringEngine(client),
                    new VirtualThreadScoringEngine(client)
            );

            for (FinancialScoringEngine engine : engines) {
                ScoringVerdict verdict = engine.evaluateRequest(validRequest);
                assertEquals(649, verdict.finalScore());
                assertFalse(verdict.approved());
            }
        }
    }

    @Test
    void validation_ShouldRejectInvalidCreditRequests() {
        var engine = new VirtualThreadScoringEngine(new DeterministicAgencyClient(700, false));

        assertThrows(IllegalArgumentException.class, () -> engine.evaluateRequest(null));
        assertThrows(IllegalArgumentException.class, () ->
                engine.evaluateRequest(new CreditRequest("12345", new BigDecimal("5000.00"), 12)));
        assertThrows(IllegalArgumentException.class, () ->
                engine.evaluateRequest(new CreditRequest("123456789A", new BigDecimal("5000.00"), 12)));
        assertThrows(IllegalArgumentException.class, () ->
                engine.evaluateRequest(new CreditRequest("1234567890", new BigDecimal("999.99"), 12)));
        assertThrows(IllegalArgumentException.class, () ->
                engine.evaluateRequest(new CreditRequest("1234567890", new BigDecimal("1000000.01"), 12)));
        assertThrows(IllegalArgumentException.class, () ->
                engine.evaluateRequest(new CreditRequest("1234567890", new BigDecimal("5000.00"), 0)));
        assertThrows(IllegalArgumentException.class, () ->
                engine.evaluateRequest(new CreditRequest("1234567890", new BigDecimal("5000.00"), 121)));
    }
}

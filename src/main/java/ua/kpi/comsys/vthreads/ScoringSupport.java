package ua.kpi.comsys.vthreads;

import java.math.BigDecimal;
import java.util.List;
import java.util.UUID;
import java.util.regex.Pattern;

public final class ScoringSupport {

    private static final Pattern TAX_ID_PATTERN = Pattern.compile("\\d{10}");
    private static final BigDecimal MIN_AMOUNT = new BigDecimal("1000.00");
    private static final BigDecimal MAX_AMOUNT = new BigDecimal("1000000.00");
    private static final int MIN_TERM_MONTHS = 1;
    private static final int MAX_TERM_MONTHS = 120;
    private static final int APPROVAL_THRESHOLD = 650;

    private ScoringSupport() {
    }

    public static void validate(CreditRequest request) {
        if (request == null) {
            throw new IllegalArgumentException("CreditRequest must not be null");
        }
        if (request.taxId() == null || !TAX_ID_PATTERN.matcher(request.taxId()).matches()) {
            throw new IllegalArgumentException("taxId must consist of exactly 10 digits");
        }
        if (request.requestedAmount() == null
                || request.requestedAmount().compareTo(MIN_AMOUNT) < 0
                || request.requestedAmount().compareTo(MAX_AMOUNT) > 0) {
            throw new IllegalArgumentException("requestedAmount must be within [1000.00, 1000000.00] UAH");
        }
        if (request.termMonths() < MIN_TERM_MONTHS || request.termMonths() > MAX_TERM_MONTHS) {
            throw new IllegalArgumentException("termMonths must be between 1 and 120");
        }
    }

    public static ScoringVerdict buildVerdict(CreditRequest request, List<RiskScore> scores, long startTimeNanos) {
        boolean anyBlacklisted = scores.stream().anyMatch(RiskScore::isBlacklisted);
        int finalScore;
        boolean approved;

        if (anyBlacklisted) {
            finalScore = 0;
            approved = false;
        } else {
            int sum = scores.stream().mapToInt(RiskScore::score).sum();
            finalScore = scores.isEmpty() ? 0 : sum / scores.size();
            approved = finalScore >= APPROVAL_THRESHOLD;
        }

        long elapsedMs = (System.nanoTime() - startTimeNanos) / 1_000_000L;
        String traceId = "TRACE-FIN-" + UUID.randomUUID();
        return new ScoringVerdict(traceId, request, finalScore, approved, elapsedMs);
    }
}

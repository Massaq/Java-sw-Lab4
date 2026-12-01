package ua.kpi.comsys.vthreads;

import java.util.List;
import java.util.concurrent.ThreadLocalRandom;

public class CreditAgencyClient {

    public static final List<String> AGENCIES = List.of(
            "BureauCreditHistory",
            "BankInternalScoring",
            "BlacklistRegistry"
    );

    private final long minDelayMs;
    private final long maxDelayMs;
    private final double blacklistProbability;

    public CreditAgencyClient() {
        this(300L, 700L, 0.05);
    }

    public CreditAgencyClient(long minDelayMs, long maxDelayMs, double blacklistProbability) {
        if (minDelayMs < 0 || maxDelayMs < minDelayMs) {
            throw new IllegalArgumentException("Invalid delay bounds");
        }
        if (blacklistProbability < 0.0 || blacklistProbability > 1.0) {
            throw new IllegalArgumentException("Blacklist probability must be in [0.0, 1.0]");
        }
        this.minDelayMs = minDelayMs;
        this.maxDelayMs = maxDelayMs;
        this.blacklistProbability = blacklistProbability;
    }

    public long nextDelayMs() {
        if (minDelayMs == maxDelayMs) {
            return minDelayMs;
        }
        return ThreadLocalRandom.current().nextLong(minDelayMs, maxDelayMs + 1);
    }

    /**
     * Simulates a blocking network I/O call to an external credit scoring agency.
     */
    public RiskScore fetchBlocking(String agencyName, CreditRequest request) {
        long delay = nextDelayMs();
        if (delay > 0) {
            try {
                Thread.sleep(delay);
            } catch (InterruptedException e) {
                Thread.currentThread().interrupt();
                throw new IllegalStateException("Interrupted while querying agency " + agencyName, e);
            }
        }
        return generateScore(agencyName);
    }

    /**
     * Generates a score payload without blocking (used with CompletableFuture.delayedExecutor).
     */
    public RiskScore generateScore(String agencyName) {
        ThreadLocalRandom random = ThreadLocalRandom.current();
        int score = random.nextInt(300, 851);
        boolean blacklisted = random.nextDouble() < blacklistProbability;
        return new RiskScore(agencyName, score, blacklisted);
    }
}

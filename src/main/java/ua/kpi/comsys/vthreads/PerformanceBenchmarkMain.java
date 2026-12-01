package ua.kpi.comsys.vthreads;

import java.lang.management.ManagementFactory;
import java.lang.management.ThreadMXBean;
import java.math.BigDecimal;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;

public class PerformanceBenchmarkMain {

    private static final int WARMUP_REQUESTS = 1_000;
    private static final int EXECUTION_REQUESTS = 10_000;

    private record BenchmarkResult(
            String name,
            long totalTimeMs,
            double throughputOpsSec,
            long p50Ms,
            long p95Ms,
            long p99Ms,
            int peakPlatformThreads,
            long heapUsedMb
    ) {}

    public static void main(String[] args) throws Exception {
        // Optional CLI args: [poolSize] [minDelayMs] [maxDelayMs]
        // Default: poolSize=250 (high-load platform pool), delay=300..700 ms per spec
        int poolSize = args.length >= 1 ? Integer.parseInt(args[0]) : 250;
        long minDelayMs = args.length >= 2 ? Long.parseLong(args[1]) : 300L;
        long maxDelayMs = args.length >= 3 ? Long.parseLong(args[2]) : 700L;

        System.out.println("=== Lab 4: Virtual Threads & Performance Benchmarking (Variant 2: Financial Scoring) ===");
        System.out.printf("Config: Warmup = %d, Execution = %d, Agency Delay = %d..%d ms, Platform Pool = %d%n%n",
                WARMUP_REQUESTS, EXECUTION_REQUESTS, minDelayMs, maxDelayMs, poolSize);

        CreditAgencyClient agencyClient = new CreditAgencyClient(minDelayMs, maxDelayMs, 0.05);
        List<BenchmarkResult> results = new ArrayList<>();

        // 1. Virtual Threads
        System.out.println("[1/3] Benchmarking Virtual Threads (Executors.newVirtualThreadPerTaskExecutor)...");
        var vtEngine = new VirtualThreadScoringEngine(agencyClient);
        results.add(runBlockingBenchmark("Virtual Threads", vtEngine));

        // 2. CompletableFuture (Non-blocking reactive)
        System.out.println("[2/3] Benchmarking CompletableFuture (Non-blocking supplyAsync + allOf)...");
        var cfEngine = new CompletableFutureScoringEngine(agencyClient);
        results.add(runCompletableFutureBenchmark("CompletableFuture", cfEngine));

        // 3. Classic ThreadPoolExecutor
        System.out.printf("[3/3] Benchmarking ThreadPoolExecutor (%d OS threads — may take ~1 min at 300-700ms delay)...%n", poolSize);
        try (var tpEngine = new ThreadPoolScoringEngine(poolSize, agencyClient)) {
            results.add(runBlockingBenchmark("ThreadPoolExecutor (" + poolSize + ")", tpEngine));
        }

        printReport(results);
    }

    private static CreditRequest sampleRequest(int index) {
        String taxId = String.format("%010d", 1000000000L + index);
        BigDecimal amount = BigDecimal.valueOf(5000 + (index % 50) * 1000L);
        int termMonths = 12 + (index % 48);
        return new CreditRequest(taxId, amount, termMonths);
    }

    private static BenchmarkResult runBlockingBenchmark(String name, FinancialScoringEngine engine) throws Exception {
        // Phase 1: Warm-up (1,000 requests)
        executeBlockingBatch(engine, WARMUP_REQUESTS);

        prepareMetricsEnvironment();
        ThreadMXBean threadMXBean = ManagementFactory.getThreadMXBean();
        threadMXBean.resetPeakThreadCount();

        // Phase 2: Execution (10,000 parallel requests)
        long startNanos = System.nanoTime();
        long[] latenciesMs = executeBlockingBatch(engine, EXECUTION_REQUESTS);
        long totalTimeMs = Math.max(1L, (System.nanoTime() - startNanos) / 1_000_000L);

        int peakThreads = threadMXBean.getPeakThreadCount();
        long heapUsedMb = usedHeapMb();

        return computeStats(name, totalTimeMs, latenciesMs, peakThreads, heapUsedMb);
    }

    private static long[] executeBlockingBatch(FinancialScoringEngine engine, int count) throws Exception {
        long[] latenciesMs = new long[count];
        try (ExecutorService clientSimulator = Executors.newVirtualThreadPerTaskExecutor()) {
            List<Future<Long>> futures = new ArrayList<>(count);
            for (int i = 0; i < count; i++) {
                CreditRequest req = sampleRequest(i);
                futures.add(clientSimulator.submit(() -> {
                    long reqStart = System.nanoTime();
                    engine.evaluateRequest(req);
                    return (System.nanoTime() - reqStart) / 1_000_000L;
                }));
            }
            for (int i = 0; i < count; i++) {
                latenciesMs[i] = futures.get(i).get();
            }
        }
        return latenciesMs;
    }

    private static BenchmarkResult runCompletableFutureBenchmark(String name, CompletableFutureScoringEngine engine) {
        // Phase 1: Warm-up (1,000 requests)
        executeAsyncBatch(engine, WARMUP_REQUESTS);

        prepareMetricsEnvironment();
        ThreadMXBean threadMXBean = ManagementFactory.getThreadMXBean();
        threadMXBean.resetPeakThreadCount();

        // Phase 2: Execution (10,000 parallel requests)
        long startNanos = System.nanoTime();
        long[] latenciesMs = executeAsyncBatch(engine, EXECUTION_REQUESTS);
        long totalTimeMs = Math.max(1L, (System.nanoTime() - startNanos) / 1_000_000L);

        int peakThreads = threadMXBean.getPeakThreadCount();
        long heapUsedMb = usedHeapMb();

        return computeStats(name, totalTimeMs, latenciesMs, peakThreads, heapUsedMb);
    }

    private static long[] executeAsyncBatch(CompletableFutureScoringEngine engine, int count) {
        long[] latenciesMs = new long[count];
        List<CompletableFuture<Void>> futures = new ArrayList<>(count);

        for (int i = 0; i < count; i++) {
            final int idx = i;
            CreditRequest req = sampleRequest(i);
            long reqStart = System.nanoTime();
            CompletableFuture<Void> cf = engine.evaluateRequestAsync(req)
                    .thenAccept(verdict -> latenciesMs[idx] = (System.nanoTime() - reqStart) / 1_000_000L);
            futures.add(cf);
        }

        CompletableFuture.allOf(futures.toArray(CompletableFuture[]::new)).join();
        return latenciesMs;
    }

    private static void prepareMetricsEnvironment() {
        System.gc();
        try {
            Thread.sleep(100);
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
        }
    }

    private static long usedHeapMb() {
        Runtime runtime = Runtime.getRuntime();
        return (runtime.totalMemory() - runtime.freeMemory()) / (1024 * 1024);
    }

    private static BenchmarkResult computeStats(
            String name,
            long totalTimeMs,
            long[] latenciesMs,
            int peakThreads,
            long heapUsedMb
    ) {
        Arrays.sort(latenciesMs);
        double throughput = (EXECUTION_REQUESTS * 1000.0) / totalTimeMs;
        long p50 = percentile(latenciesMs, 50);
        long p95 = percentile(latenciesMs, 95);
        long p99 = percentile(latenciesMs, 99);
        return new BenchmarkResult(name, totalTimeMs, throughput, p50, p95, p99, peakThreads, heapUsedMb);
    }

    private static long percentile(long[] sorted, int pct) {
        int index = (int) Math.ceil((pct / 100.0) * sorted.length) - 1;
        return sorted[Math.max(0, Math.min(index, sorted.length - 1))];
    }

    private static void printReport(List<BenchmarkResult> results) {
        System.out.println();
        System.out.println("==============================================================================================================");
        System.out.printf("%-26s | %10s | %12s | %8s | %8s | %8s | %12s | %9s%n",
                "Approach", "Total (ms)", "Throughput", "p50 (ms)", "p95 (ms)", "p99 (ms)", "Peak Threads", "Heap (MB)");
        System.out.println("--------------------------------------------------------------------------------------------------------------");
        for (BenchmarkResult r : results) {
            System.out.printf("%-26s | %10d | %8.1f/sec | %8d | %8d | %8d | %12d | %6d MB%n",
                    r.name(), r.totalTimeMs(), r.throughputOpsSec(),
                    r.p50Ms(), r.p95Ms(), r.p99Ms(),
                    r.peakPlatformThreads(), r.heapUsedMb());
        }
        System.out.println("==============================================================================================================");
    }
}

# Лабораторна робота №4 — Virtual Threads & Performance Benchmarking

**Дисципліна:** Технології розробки на платформі Java  
**Виконав:** студент групи ІА-42 Гнітій Максим Олександрович

## Розрахунок варіанта
* Порядковий номер у списку групи ($N$): **2**
* Формула розрахунку: $V = N \bmod 3 = 2 \bmod 3 = 2$
* **Варіант 2:** Фінансовий скоринг позичальників (`CreditRequest`, `RiskScore`, `ScoringVerdict`, `FinancialScoringEngine`)

## Опис проєкту
Сервіс фінансового скорингу в пакеті `ua.kpi.comsys.vthreads`, що виконує валідацію заявки та паралельно опитує 3 оціночні бюро (`BureauCreditHistory`, `BankInternalScoring`, `BlacklistRegistry`) із затримкою 300–700 мс. Реалізовано 3 підходи для порівняння продуктивності:
1. `ThreadPoolScoringEngine` — класичний фіксований пул платформних потоків (`ThreadPoolExecutor`).
2. `CompletableFutureScoringEngine` — неблокуючий асинхронний ланцюжок на `CompletableFuture.supplyAsync()` та `allOf()`.
3. `VirtualThreadScoringEngine` — сучасна реалізація на віртуальних потоках Java 25 (`Executors.newVirtualThreadPerTaskExecutor()`).

Клас `PerformanceBenchmarkMain` виконує розігрів (1 000 запитів) та навантажувальний замір (10 000 паралельних запитів) із розрахунком Throughput (ops/sec), перцентилів latency (p50, p95, p99), Peak OS Thread Count та Heap Usage.

## Запуск тестів та бенчмарку
Запуск модульних тестів JUnit 5:
```bash
./gradlew test
```

Запуск навантажувального бенчмарку (10 000 запитів, затримка 300–700 мс):
```bash
./gradlew run
```

Опціонально можна передати власні параметри `[poolSize] [minDelayMs] [maxDelayMs]`:
```bash
./gradlew run --args="100 300 700"
```

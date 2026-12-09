# featuresconcept

Four approaches to deterministic chunk `FEATURES` decoration in Minecraft 1.16.1 (Fabric).

| Variant | Method | Extra terrain (RD 10) | Dist-2 ordered | Plain RD-10 (OW / NE) | Optimized RD-10 (OW / NE) | Travel p95 (OW / NE) | Collisions |
| --- | --- | --- | --- | --- | --- | --- | --- |
| `vanilla` | Unordered baseline | 0% | — | 4114 / 2517 ms | 2002 / 2090 ms | 103 / 117 ms | Vanilla |
| [`3x3-snapshot-merge`](3x3-snapshot-merge) | Isolated 3x3 overlay + pre-light merge | **0%** | **100%** | **+0.2% / +5.2%** | **+1.0% / +1.7%** | **98 / 122 ms** | Merged by priority |
| [`2x2`](2x2) | 4-wave Gray code (reach 2) | +15% | 12% | +3.7% / +12.6% | +6.0% / +6.1% | 194 / 232 ms | Vanilla |
| [`3x3`](3x3) | 9-wave grid (reach 3) | +23% | 51% | +9.3% / +26.5% | +19.9% / +24.0% | 268 / 325 ms | Vanilla |
| [`4x4`](4x4) | 16-wave grid, Tandem-style (reach 5) | +40% | **100%** | +12.3% / +41.1% | +38.9% / +38.4% | 344 / 422 ms | Vanilla |

Shared 1.16.1 leak fixes live in [`common`](common) and compile into each variant jar.

## Benchmark

Measured on a dedicated 1.16.1 server across seeds `314159`, `123456789`, and `777` via [`bench`](bench):

- **RD-10 load:** median over 12 cold RD-10 areas per dimension (4 per seed), reported as delta vs vanilla.
- **Travel p95:** 95th-percentile chunk-step latency over 96 single-chunk moves at RD 10 (32 per seed) with the optimized stack.
- **Optimized stack:** Starlight, Lithium, LazyDFU, Voyager, Antigone.

```sh
gradle build
python bench/run.py perf
python bench/run.py stream --extra-mods starlight.jar,lithium.jar,...
python bench/run.py det
```

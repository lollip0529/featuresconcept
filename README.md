# featuresconcept

Four approaches to deterministic chunk `FEATURES` decoration in Minecraft 1.16.1 (Fabric).

| Variant | Method | Extra terrain (RD 10) | Dist-2 ordered | OW / Nether load vs vanilla | Collisions |
| --- | --- | --- | --- | --- | --- |
| [`3x3-snapshot-merge`](3x3-snapshot-merge) | Isolated 3x3 overlay + pre-light merge | **0%** | **100%** | **-0.8% / +0.9%** | Merged by priority |
| [`2x2`](2x2) | 4-wave Gray code (reach 2) | +15% | 12% | +1.7% / +6.9% | Vanilla |
| [`3x3`](3x3) | 9-wave grid (reach 3) | +23% | 51% | +2.0% / +18.3% | Vanilla |
| [`4x4`](4x4) | 16-wave grid, Tandem-style (reach 5) | +40% | **100%** | +9.4% / +30.6% | Vanilla |

Shared 1.16.1 leak fixes live in [`common`](common) and compile into each jar.

```sh
gradle build
```

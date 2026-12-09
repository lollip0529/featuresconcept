#!/usr/bin/env python3
"""Benchmark and determinism runner for featuresconcept (1.16.1 Fabric)."""

import argparse, glob, os, re, shutil, struct, subprocess, sys, tempfile
from pathlib import Path
from statistics import median

ROOT = Path(__file__).resolve().parent.parent
VARIANTS = ["vanilla", "2x2", "3x3", "4x4", "3x3-snapshot-merge"]
JARS = [
    "fabric-loader-0.18.4.jar", "intermediary-1.16.1-v2.jar", "sponge-mixin-*.jar",
    "asm-9.*.jar", "asm-analysis-9.*.jar", "asm-commons-9.*.jar", "asm-tree-9.*.jar", "asm-util-9.*.jar",
]

def classpath():
    gh = Path(os.environ.get("GRADLE_USER_HOME", Path.home() / ".gradle"))
    mc = gh / "caches/fabric-loom/1.16.1/minecraft-server.jar"
    if not mc.exists():
        sys.exit(f"Missing {mc}; run `gradle build` first.")
    mods = gh / "caches/modules-2/files-2.1"
    cp = [str(mc)]
    for pat in JARS:
        hits = [h for h in sorted(glob.glob(str(mods / "**" / pat), recursive=True)) if not h.endswith(("-sources.jar", "-javadoc.jar"))]
        if not hits:
            sys.exit(f"Missing cached jar matching {pat}")
        cp.append(hits[-1])
    return str(mc), os.pathsep.join(cp)

def run_server(java, mc, cp, bench_jar, variant_jar, extra, seed, mode, rdir, out_bin):
    mods = rdir / "mods"
    mods.mkdir(parents=True, exist_ok=True)
    shutil.copy2(bench_jar, mods / "bench.jar")
    if variant_jar:
        shutil.copy2(variant_jar, mods / "variant.jar")
    for i, m in enumerate(extra):
        shutil.copy2(m, mods / f"extra_{i}_{Path(m).name}")
    (rdir / "eula.txt").write_text("eula=true\n", encoding="utf-8")
    (rdir / "server.properties").write_text(f"level-seed={seed}\nonline-mode=false\nserver-port=0\nview-distance=6\nmax-tick-time=-1\n", encoding="utf-8")
    cmd = [java, "-Xmx4G", f"-Dbench.mode={mode}", f"-Dbench.out={out_bin}", f"-Dfabric.gameJarPath={mc}", "-cp", cp, "net.fabricmc.loader.impl.launch.knot.KnotServer", "--nogui"]
    res = subprocess.run(cmd, cwd=rdir, stdout=subprocess.PIPE, stderr=subprocess.STDOUT, text=True)
    if res.returncode != 0 or "BENCH_DONE" not in res.stdout:
        sys.exit(f"Server failed ({mode}, exit={res.returncode}):\n{res.stdout[-1500:]}")
    return res.stdout

def diff_dumps(a_path, b_path):
    a, b = a_path.read_bytes(), b_path.read_bytes()
    out = []
    for dim in range(2):
        chunks = blocks = 0
        for k in range(1024):
            o = (dim * 1024 + k) * 131072
            sa, sb = a[o:o + 131072], b[o:o + 131072]
            if sa != sb:
                chunks += 1
                blocks += sum(x != y for x, y in zip(struct.unpack(">65536H", sa), struct.unpack(">65536H", sb)))
        out.append((chunks, blocks))
    return out

def variant_jar(v):
    if v == "vanilla":
        return None
    p = ROOT / v / "build/libs" / f"featuresconcept-{v}-1.0.0.jar"
    if not p.exists():
        sys.exit(f"Missing {p}; run `gradle build` first.")
    return p

def main():
    ap = argparse.ArgumentParser()
    ap.add_argument("cmd", choices=["perf", "stream", "det"])
    ap.add_argument("--seeds", default="314159,123456789,777")
    ap.add_argument("--variants", default=",".join(VARIANTS))
    ap.add_argument("--modes", default="w2e,e2w,reload")
    ap.add_argument("--extra-mods", default="")
    ap.add_argument("--java", default="java")
    args = ap.parse_args()

    bench_jar = ROOT / "bench/build/libs/featuresconcept-bench-1.0.0.jar"
    if not bench_jar.exists():
        sys.exit(f"Missing {bench_jar}; run `gradle build` first.")
    mc, cp = classpath()
    seeds = [s.strip() for s in args.seeds.split(",") if s.strip()]
    variants = [v.strip() for v in args.variants.split(",") if v.strip()]
    extra = [p.strip() for p in args.extra_mods.split(",") if p.strip()]

    with tempfile.TemporaryDirectory(prefix="fc-bench-") as tmp:
        tmp = Path(tmp)
        if args.cmd in ("perf", "stream"):
            tag = "BENCH_PERF" if args.cmd == "perf" else "BENCH_STREAM"
            rows = {}
            for v in variants:
                ow, ne = [], []
                for seed in seeds:
                    rdir = tmp / f"{v}-{seed}"
                    log = run_server(args.java, mc, cp, bench_jar, variant_jar(v), extra, seed, args.cmd, rdir, tmp / "x.bin")
                    ow += [int(x) for x in re.findall(rf"{tag} overworld ms=(\d+)", log)]
                    ne += [int(x) for x in re.findall(rf"{tag} the_nether ms=(\d+)", log)]
                    shutil.rmtree(rdir / "world", ignore_errors=True)
                rows[v] = (ow, ne)
                if args.cmd == "perf":
                    print(f"{v:20s} OW={median(ow):6.1f}ms  NE={median(ne):6.1f}ms", flush=True)
                else:
                    p95 = lambda xs: sorted(xs)[int(0.95 * (len(xs) - 1))]
                    print(f"{v:20s} OW={sum(ow):5d}ms (p95={p95(ow):3d})  NE={sum(ne):5d}ms (p95={p95(ne):3d})", flush=True)
            if "vanilla" in rows:
                agg = median if args.cmd == "perf" else sum
                vo, vn = agg(rows["vanilla"][0]), agg(rows["vanilla"][1])
                for v in variants:
                    print(f"{v:20s} vs vanilla: OW={agg(rows[v][0])/vo - 1:+5.1%}  NE={agg(rows[v][1])/vn - 1:+5.1%}")
        else:
            modes = [m.strip() for m in args.modes.split(",") if m.strip()]
            for v in variants:
                for seed in seeds:
                    for m in modes:
                        rdir, out = tmp / f"{v}-{seed}-{m}", tmp / f"{v}-{seed}-{m}.bin"
                        for ph in (["half", "w2e"] if m == "reload" else [m]):
                            run_server(args.java, mc, cp, bench_jar, variant_jar(v), extra, seed, ph, rdir, out)
                        shutil.rmtree(rdir / "world", ignore_errors=True)
                    base = tmp / f"{v}-{seed}-{modes[0]}.bin"
                    for m in modes[1:]:
                        (oc, ob), (nc, nb) = diff_dumps(base, tmp / f"{v}-{seed}-{m}.bin")
                        print(f"{v} seed={seed} ({modes[0]}:{m}) OW={oc}/1024 ({ob} blk)  NE={nc}/1024 ({nb} blk)", flush=True)

if __name__ == "__main__":
    main()

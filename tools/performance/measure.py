"""Read-only Android measurements. Run once per scenario, with UI playback separately."""
import argparse
import csv
import json
from pathlib import Path
import re
import statistics
import subprocess
import time


def number(s):
    try:
        return int(s)
    except ValueError:
        return None


def parse(raw, zones, unit, sign, voltage_factor=1):
    rows, snapshots, groups = [], {"start": {}, "end": {}}, {}
    keys = ("status current voltage_uV charge_uAh temp_dC capacity usb gpu_Hz busy total "
            "gpu_load gpu_bytes gpu_suspend").split() + zones
    for line in raw.splitlines():
        bits = line.split()
        if not bits:
            continue
        kind, *v = bits
        if kind == "meta":
            pid, hz, page_size = map(int, v[:3])
        elif kind == "point":
            row = {"uptime_s": float(v[0]), "status": v[1]}
            row.update(zip(keys[1:], map(number, v[2:]), strict=True))
            row["power_W"] = None
            if (unit and sign and row["status"] == "Discharging" and row["usb"] != 1
                    and row["current"] is not None and row["current"] * sign > 0
                    and row["voltage_uV"] and 2e6 <= row["voltage_uV"] <= 1e7):
                row["power_W"] = (abs(row["current"] * row["voltage_uV"]) * voltage_factor
                                  / (1e9 if unit == "mA" else 1e12))
            if row["total"] and row["busy"] is not None and 0 <= row["busy"] <= row["total"]:
                row["gpu_busy_pct"] = 100 * row["busy"] / row["total"]
            rows.append(row)
        elif kind == "policy":
            groups[v[1]] = v[2:]
        elif kind in ("res", "idle", "gpuRes", "switch"):
            name = " ".join(x for x in v[1:-1] if x != "*")
            snapshots[v[0]].setdefault(kind, {})[name] = int(v[-1])
        elif kind == "task":
            snapshots[v[0]].setdefault(kind, {})[v[1]] = dict(
                name=" ".join(v[5:]), run_ns=int(v[2]), wait_ns=int(v[3]), slices=int(v[4]))
        elif kind == "freq":
            row[v[0] + "_kHz"] = int(v[1])
        elif kind == "load":
            key = v[0]
            row[key + "_busy"] = int(v[1])
            row[key + "_ticks"] = int(v[1]) + int(v[2])
            if len(rows) > 1:
                ticks = row[key + "_ticks"] - rows[-2][key + "_ticks"]
                if ticks > 0:
                    row[key + "_pct"] = 100 * (int(v[1]) - rows[-2][key + "_busy"]) / ticks
        elif kind == "irq":
            row["interrupts"] = int(v[0])
        elif kind == "proc":
            key = v[4] if len(v) > 4 else ("app" if v[0] == str(pid) else
                                         ("sf" if "sf_ticks" not in row else "sampler"))
            row[key + "_ticks"] = int(v[1])
            row[key + "_rss_MiB"] = int(v[2]) * page_size / (1024 ** 2)
            row[key + "_last_core"] = int(v[3])
            if len(rows) > 1 and key + "_ticks" in rows[-2]:
                dt = row["uptime_s"] - rows[-2]["uptime_s"]
                row[key + "_pct"] = 100 * (int(v[1]) - rows[-2][key + "_ticks"]) / hz / dt
    if len(rows) < 2:
        raise ValueError("Missing samples. Verify pid, permissions and adb connection.")
    start, end = snapshots.values()
    delta = {}
    for kind in ("res", "idle", "gpuRes", "switch"):
        delta[kind] = {key: end[kind][key] - val for key, val in start.get(kind, {}).items()
                       if key in end.get(kind, {})}
    threads = []
    for tid, old in start.get("task", {}).items():
        new = end.get("task", {}).get(tid)
        if new and new["name"] == old["name"]:
            threads.append(dict(tid=tid, name=old["name"], **{
                k: new[k] - old[k] for k in ("run_ns", "wait_ns", "slices")
            }))
    duration = rows[-1]["uptime_s"] - rows[0]["uptime_s"]
    metrics = dict(pid=pid, duration_s=duration, cpu_groups=groups, delta=delta,
                   threads=sorted(threads, key=lambda t: -t["run_ns"]), valid_power=False,
                   unit=unit, discharge_sign=sign, ticks_per_s=hz, voltage_factor=voltage_factor)
    for key in ("app", "sf", "sampler"):
        if all(key + "_ticks" in r for r in rows):
            metrics[key + "_pct"] = (rows[-1][key + "_ticks"] - rows[0][key + "_ticks"]) * 100 / hz / duration
    for key in ("gpu_busy_pct", "gpu_Hz", "gpu_bytes", "app_rss_MiB", "cpu_pct", "temp_dC"):
        values = [r[key] for r in rows if r.get(key) is not None]
        if key == "gpu_busy_pct":
            # A sleeping KGSL device can emit 0/0 for most of the interval. Do
            # not present the few valid (active-only) values as a full-run mean.
            metrics["gpu_coverage"] = len(values) / len(rows)
            if metrics["gpu_coverage"] < .8:
                continue
        if values:
            metrics[key] = statistics.mean(values)
    if all(r["power_W"] is not None for r in rows):
        joules = sum((a["power_W"] + b["power_W"]) * .5 * (b["uptime_s"] - a["uptime_s"])
                     for a, b in zip(rows, rows[1:]))
        metrics.update(valid_power=True, energy_J=joules, avg_W=joules/duration,
                       peak_W=max(r["power_W"] for r in rows))
    if rows[0]["charge_uAh"] and rows[-1]["charge_uAh"]:
        metrics["counter_delta_uAh"] = rows[0]["charge_uAh"] - rows[-1]["charge_uAh"]
    return rows, metrics


def graphics(report):
    result = {}
    for key, pattern in (("total", "Total frames rendered"), ("janky", "Janky frames"),
                         ("slow_ui", "Number Slow UI thread"), ("missed", "Number Missed Vsync")):
        match = re.search(r"^" + pattern + r": (\d+)", report, re.M)
        if match:
            result[key] = int(match[1])
    for kind in ("HISTOGRAM", "GPU HISTOGRAM"):
        found = re.search("^" + kind + ": (.+)", report, re.M)
        if found:
            result[kind] = {int(k): int(v) for k, v in re.findall(r"(\d+)ms=(\d+)", found[1])}
    return result


def frame_delta(before, after):
    result = {}
    for key in before.keys() & after.keys():
        if isinstance(before[key], int):
            result[key] = after[key] - before[key]
        else:
            bins = {ms: count - before[key].get(ms, 0) for ms, count in after[key].items()}
            result[key] = bins
            if min(bins.values(), default=0) < 0:
                return {}
            count = sum(bins.values())
            if count:
                prefix = "gpu_" if key.startswith("GPU") else ""
                result[prefix + "mean_ms"] = sum(ms * n for ms, n in bins.items()) / count
                for q in (50, 95, 99):
                    remain = count * q / 100
                    for ms, n in sorted(bins.items()):
                        remain -= n
                        if remain <= 0:
                            result[prefix + "p%d_ms" % q] = ms
                            break
    return result if result.get("total", 0) >= 0 else {}


def measure(adb, package, duration, period, out, label, unit=None, sign=None, use_root=True,
            voltage_factor=1):
    def shell(command, timeout=15):
        return subprocess.check_output([*adb, "shell", command], timeout=timeout).decode(errors="replace").strip()

    if not re.fullmatch(r"[a-zA-Z0-9_.]+", package) or not re.fullmatch(r"[a-zA-Z0-9_-]+", label):
        raise ValueError("Unexpected package or label")
    if not (1 <= duration <= 1800 and .12 <= period <= 5):
        raise ValueError("Expected 1..1800 s duration and 0.12..5 s interval")
    out = Path(out)
    out.mkdir(exist_ok=True, parents=True)
    started = time.time()
    root = use_root and subprocess.run([*adb, "shell", "su -c id"], capture_output=True,
                                       timeout=12).stdout.startswith(b"uid=0")
    zones = {}
    if root:
        result = shell("""su -c 'for f in /sys/class/thermal/thermal_zone*/type; do
            read name <"$f" || continue; p=${f%/*}; echo "${p##*/} $name"; done'""")
        for line in result.splitlines():
            if re.fullmatch(r"thermal_zone\d+ (cpuss-\d-0|gpuss-0|socd|skin)", line):
                zone, name = line.split()
                zones[zone] = name
    env = shell("""getprop ro.product.model; getprop ro.build.version.release; getprop ro.soc.model
        settings get system screen_brightness; settings get system screen_brightness_mode
        ip route get 1.1.1.1 | grep -Eo "dev [^ ]+"; dumpsys display | grep mActiveSfDisplayMode= | head -n1""")
    script = Path(__file__).with_name("sample.sh").read_text(encoding="utf-8")
    prefix = f"zones='{' '.join(zones)}'\nset -- {package} {int(duration)} {float(period)}\n"
    before = graphics(shell("dumpsys gfxinfo " + package))
    result = subprocess.run([*adb, "shell", "su -c sh" if root else "sh"],
                            input=(prefix + script + "\n").encode(), capture_output=True, timeout=duration + 20)
    raw = result.stdout.decode(errors="replace")
    (out / (label + ".txt")).write_text(raw, encoding="utf-8")
    result.check_returncode()
    after = shell("dumpsys gfxinfo " + package + " framestats")
    rows, m = parse(raw, list(zones), unit, sign, voltage_factor)
    m.update(environment=env.splitlines(), root=root, label=label, epoch=started, thermal_zones=zones,
             frames=frame_delta(before, graphics(after)))
    if m["duration_s"] < duration - .1 or shell("pidof -s " + package) != str(m["pid"]):
        raise RuntimeError("Incomplete run or process restarted")
    # framestats is a short rolling window, not the histogram for the entire run.
    lines = [line for line in after.splitlines() if line.startswith("Flags,") or re.match(r"^\d+,", line)]
    (out / (label + ".frames.csv")).write_text("\n".join(lines), encoding="utf-8")
    with (out / (label + ".csv")).open("w", newline="", encoding="utf-8") as f:
        writer = csv.DictWriter(f, fieldnames=list(dict.fromkeys(k for r in rows for k in r)))
        writer.writeheader()
        writer.writerows(rows)
    (out / (label + ".json")).write_text(json.dumps(m, indent=2, ensure_ascii=False), encoding="utf-8")
    print(label, "frames", m["frames"].get("total"), "W", m.get("avg_W"), "app%", m.get("app_pct"),
          "GPU%", m.get("gpu_busy_pct"), "charge drop (uAh)", m.get("counter_delta_uAh"), flush=True)
    return m


if __name__ == "__main__":
    p = argparse.ArgumentParser(description=__doc__)
    p.add_argument("label")
    p.add_argument("--serial")
    p.add_argument("--package", default="com.slu.campus")
    p.add_argument("--seconds", type=int, default=60)
    p.add_argument("--interval", type=float, default=.5)
    p.add_argument("--out", type=Path, required=True)
    p.add_argument("--unit", choices=("mA", "uA"), help="Only after verifying the vendor's current_now unit")
    p.add_argument("--discharge-sign", type=int, choices=(-1, 1))
    p.add_argument("--voltage-factor", type=int, choices=(1, 2), default=1,
                   help="Use 2 only for verified single-cell voltage and series-pack current")
    p.add_argument("--no-root", action="store_true")
    a = p.parse_args()
    measure(["adb"] + (["-s", a.serial] if a.serial else []), a.package, a.seconds, a.interval,
            a.out, a.label, a.unit, a.discharge_sign, not a.no_root, a.voltage_factor)

"""Collect a short Perfetto trace separately from energy sampling. No system setting changes."""
import argparse
from collections import Counter
import csv
import json
from pathlib import Path
import subprocess


CONFIG = """
buffers { size_kb: 65536 fill_policy: RING_BUFFER }
duration_ms: DURATION
data_sources { config { name: "android.surfaceflinger.frametimeline" } }
data_sources { config { name: "linux.ftrace"
  ftrace_config {
    compact_sched { enabled: false }
    ftrace_events: "sched/sched_switch"
    ftrace_events: "sched/sched_waking"
    ftrace_events: "power/cpu_frequency"
    ftrace_events: "power/cpu_idle"
    ftrace_events: "power/wakeup_source_activate"
    ftrace_events: "kgsl/kgsl_gpu_frequency"
    ftrace_events: "binder/binder_transaction"
    ftrace_events: "timer/hrtimer_expire_entry"
  }
} }
"""


def varint(data, pos):
    value = 0
    for shift in range(0, 70, 7):
        byte = data[pos]
        pos += 1
        value |= (byte & 127) << shift
        if byte < 128:
            return value, pos
    raise ValueError("Invalid protobuf integer")


def fields(data):
    # Only parse the uncompressed wire fields used below (Perfetto v54 trace protos).
    pos = 0
    while pos < len(data):
        tag, pos = varint(data, pos)
        wire = tag & 7
        if wire == 0:
            value, pos = varint(data, pos)
        elif wire in (1, 2, 5):
            if wire == 2:
                size, pos = varint(data, pos)
            else:
                size = 8 if wire == 1 else 4
            value = data[pos:pos + size]
            pos += size
        else:
            raise ValueError("Unsupported wire type. Inspect the original trace in Perfetto.")
        yield tag >> 3, value


def analyze(data, pid, tids, out):
    begins, ends, current = {}, {}, {}
    runs, waking, totals = Counter(), Counter(), Counter()
    cmd = {50: "binder", 404: "wakeup_source", 553: "timer"}
    for field, packet in fields(memoryview(data)):
        if field != 1:
            continue
        p = dict(fields(packet))
        if 76 in p:  # Android FrameTimelineEvent, token matching is internal to SurfaceFlinger
            for kind, event in fields(p[76]):
                if kind not in (4, 5):
                    continue
                frame = dict(fields(event))
                if kind == 4 and frame.get(4) == pid:
                    begins[frame[1]] = (p[8], frame[2], frame.get(6), frame.get(9))
                elif kind == 5:
                    ends[frame[1]] = p[8]
        if 1 not in p:
            continue
        core = None
        for kind, payload in fields(p[1]):
            if kind == 1:
                core = payload
            if kind == 3:
                totals["bundles_lost_events"] += payload
            if kind != 2:
                continue
            ev = dict(fields(payload))
            if 4 in ev:
                sw = dict(fields(ev[4]))
                old = current.pop(core, None)
                if old and old[0] == sw[2] and ev[1] >= old[1]:
                    runs[(old[0], core)] += ev[1] - old[1]
                if sw[6] in tids:
                    current[core] = (sw[6], ev[1])
            if 20 in ev:
                target = dict(fields(ev[20])).get(2)
                if target in tids:
                    waking[target] += 1
            for key in cmd.keys() & ev.keys():
                totals["system_" + cmd[key]] += 1
                if ev.get(2) in tids:
                    totals["app_" + cmd[key]] += 1
    frames = sorted((t / 1e9, token, (ends[cookie] - t) / 1e6, present, jank)
                    for cookie, (t, token, present, jank) in begins.items() if cookie in ends)
    with out.with_suffix(".frames.csv").open("w", newline="") as f:
        writer = csv.writer(f)
        writer.writerow(("start_s", "vsync_id", "actual_surface_ms", "present_type", "jank_mask"))
        writer.writerows(frames)
    thread_stats = [dict(tid=tid, name=name, waking=waking[tid],
                         run_ms_by_core={c: round(ns / 1e6, 3) for (t, c), ns in runs.items() if t == tid})
                    for tid, name in tids.items()]
    stats = dict(pid=pid, totals=totals, frames=len(frames),
                 missed_app=sum(bool((f[-1] or 0) & 64) for f in frames),
                 dropped=sum(f[-2] == 4 for f in frames), threads=thread_stats)
    out.with_suffix(".summary.json").write_text(json.dumps(stats, indent=2), encoding="utf-8")
    print("FrameTimeline", len(frames), "app misses", stats["missed_app"], "events", totals)


def capture(adb, out, seconds):
    def shell(command):
        return subprocess.check_output([*adb, "shell", command], timeout=10).decode(errors="replace").strip()

    pid = int(shell("pidof -s com.slu.campus"))
    def threads():
        output = shell("su -c 'for t in /proc/%d/task/*; do read name < $t/comm && echo ${t##*/} $name; done'" % pid)
        return {int(s.split()[0]): s.split(maxsplit=1)[1] for s in output.splitlines()
                if len(s.split()) >= 2 and s.split()[0].isdigit()}

    tids = threads()
    config = CONFIG.replace("DURATION", str(seconds * 1000))
    out.parent.mkdir(parents=True, exist_ok=True)
    data = subprocess.check_output([*adb, "shell", "-T", "perfetto --txt -c - -o -"],
                                   input=config.encode(), timeout=seconds + 30)
    # Some older Windows adb servers expand every LF to CRLF, even with -T.
    # A Trace starts with field 1 (wire type 2), i.e. a single LF.
    if data.startswith(b"\r\n"):
        data = data.replace(b"\r\n", b"\n")
    out.with_suffix(".perfetto-trace").write_bytes(data)
    if shell("pidof -s com.slu.campus") != str(pid):
        raise RuntimeError("PID changed during collection")
    tids.update(threads())
    out.with_suffix(".threads.json").write_text(json.dumps(tids))
    analyze(data, pid, tids, out)


if __name__ == "__main__":
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("--serial")
    parser.add_argument("--seconds", type=int, default=8, choices=range(2, 16))
    parser.add_argument("--out", type=Path, required=True)
    opts = parser.parse_args()
    capture(["adb"] + (["-s", opts.serial] if opts.serial else []), opts.out, opts.seconds)

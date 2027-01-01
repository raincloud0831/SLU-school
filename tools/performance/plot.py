"""Plot one or more *.json and *.csv pairs written by measure.py, without network access."""
import argparse
import csv
import json
from pathlib import Path

import matplotlib
matplotlib.use("Agg")
import matplotlib.pyplot as plt


def plot(files, out):
    fig, axes = plt.subplots(5, 1, figsize=(12, 12), constrained_layout=True)
    colors = ["#1767b3", "#dd5926", "#078368", "#8256ba", "#b21a50"]
    for i, path in enumerate(files):
        stats = json.loads(path.read_text(encoding="utf-8"))
        with path.with_suffix(".csv").open(encoding="utf-8") as f:
            rows = list(csv.DictReader(f))
        def values(key, scale=1):
            return [float(r.get(key) or "nan") / scale for r in rows]
        t = [float(r["uptime_s"]) - float(rows[0]["uptime_s"]) for r in rows]
        color = colors[i % len(colors)]
        title = path.parent.name + " / " + stats["label"]
        for j, policy in enumerate(stats["cpu_groups"]):
            axes[0].plot(t, values(policy + "_kHz", 1000), color=color, ls=["-", "--", ":"][j % 3],
                         label=title + " " + policy, lw=1.25)
        axes[1].plot(t, values("app_pct"), color=color, label=title + " app")
        axes[1].plot(t, values("cpu_pct"), color=color, ls=":", label=title + " system")
        axes[2].plot(t, values("gpu_Hz", 1e6), color=color, label=title)
        axes[3].plot(t, values("gpu_busy_pct"), color=color, label=title)
        if stats["valid_power"]:
            axes[4].plot(t, values("power_W"), color=color, label=title)
    if not axes[4].lines:
        axes[4].text(.5, .5, "Battery power unavailable", ha="center", transform=axes[4].transAxes)
    labels = ("CPU frequency (MHz)", "CPU (%)  app per core, system across cores",
              "GPU frequency (MHz)", "KGSL busy (%)", "Battery output (W)  whole device")
    for ax, label in zip(axes, labels):
        ax.set_title(label, loc="left", fontsize=11)
        ax.set_ylim(bottom=0)
        ax.grid(alpha=.18)
        ax.spines[["right", "top"]].set_visible(False)
        if ax.lines:
            ax.legend(loc="upper right", ncol=2, fontsize=8)
    axes[-1].set_xlabel("Time since first sample (s)")
    fig.savefig(out, dpi=145)
    plt.close(fig)


if __name__ == "__main__":
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("files", type=Path, nargs="+")
    parser.add_argument("--out", type=Path, required=True)
    args = parser.parse_args()
    plot(args.files, args.out)

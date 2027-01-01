# Android sh, streamed over adb. No files, service changes or writes on the phone.
# Arguments are validated and supplied by measure.py. Keep the loop finite even on disconnect.
pkg=$1
duration=$2
period=$3
pid=$(pidof -s "$pkg")
[ -n "$pid" ] || { echo "No target process" >&2; exit 2; }
proc=/proc/$pid
cpu=/sys/devices/system/cpu
bat=/sys/class/power_supply/battery
gpu=/sys/class/kgsl/kgsl-3d0
sf=$(pidof -s surfaceflinger)
read boot rest </proc/uptime
echo "meta $pid $(getconf CLK_TCK) $(getconf PAGESIZE) $boot"

readval() {
    value=NA
    if [ -r "$1" ]; then
        read -r value <"$1" 2>/dev/null || value=NA
    fi
    row="$row ${value:-NA}"
}

threads() {
    for task in "$proc"/task/[0-9]*; do
        [ -r "$task/schedstat" ] || continue
        read -r name <"$task/comm" || continue
        read -r ran queued slices <"$task/schedstat" || continue
        echo "task $1 ${task##*/} $ran $queued $slices $name"
    done
}

residency() {
    for policy in "$cpu"/cpufreq/policy*; do
        [ -r "$policy/related_cpus" ] || continue
        read -r cores <"$policy/related_cpus"
        echo "policy $1 ${policy##*/} $cores"
        [ -r "$policy/stats/time_in_state" ] || continue
        while read -r freq ticks; do
            echo "res $1 ${policy##*/} $freq $ticks"
        done <"$policy/stats/time_in_state"
    done
    for state in "$cpu"/cpu[0-9]*/cpuidle/state*; do
        [ -r "$state/time" ] || continue
        read -r usec <"$state/time"
        echo "idle $1 ${state#"$cpu"/} $usec"
    done
    if [ -r "$gpu/devfreq/trans_stat" ]; then
        while read -r line; do
            case "$line" in
                *[0-9]:*) echo "gpuRes $1 ${line%%:*} ${line##* }";;
            esac
        done <"$gpu/devfreq/trans_stat"
    fi
    if [ -r "$proc/status" ]; then
        while read -r key count rest; do
            case $key in *ctxt_switches:) echo "switch $1 $key $count";; esac
        done <"$proc/status"
    fi
    threads "$1"
}

residency start
read start rest </proc/uptime
n=0
while [ "$n" -le $((duration * 10 + 2)) ]; do
    read now rest </proc/uptime
    [ -d "$proc" ] || { echo "Target exited" >&2; exit 3; }
    row="point $now"
    for field in status current_now voltage_now charge_counter temp capacity; do
        readval "$bat/$field"
    done
    readval /sys/class/power_supply/usb/online
    readval "$gpu/gpuclk"
    busy=NA; total=NA
    if [ -r "$gpu/gpubusy" ]; then read busy total <"$gpu/gpubusy"; fi
    row="$row ${busy:-NA} ${total:-NA}"
    readval "$gpu/devfreq/gpu_load"
    readval "/sys/class/kgsl/kgsl/proc/$pid/gpumem_mapped"
    readval "$gpu/devfreq/suspend_time"
    for zone in $zones; do readval "/sys/class/thermal/$zone/temp"; done
    echo "$row"
    for policy in "$cpu"/cpufreq/policy*; do
        [ -r "$policy/scaling_cur_freq" ] || continue
        read freq <"$policy/scaling_cur_freq"
        echo "freq ${policy##*/} $freq"
    done
    while read -r core user nice sys idle wait irq soft steal rest; do
        case $core in
            cpu*) echo "load $core $((user+nice+sys+irq+soft+steal)) $((idle+wait))";;
            intr) echo "irq $user"; break;;
        esac
    done </proc/stat
    for who in "$pid" "$sf" $$; do
        [ -n "$who" ] || continue
        [ -r "/proc/$who/stat" ] || continue
        read -r line <"/proc/$who/stat" || continue
        set -- ${line##*) }
        case $who in
            "$pid") role=app;;
            "$sf") role=sf;;
            *) role=sampler;;
        esac
        echo "proc $who $((${12}+${13})) ${22} ${37} $role"
    done
    n=$((n+1))
    # /proc/uptime has two decimals. Force decimal conversion on Android mksh.
    elapsed=$((10#${now%.*} * 100 + 10#${now#*.} - 10#${start%.*} * 100 - 10#${start#*.}))
    [ "$elapsed" -lt $((duration * 100)) ] || break
    sleep "$period"
done
residency end

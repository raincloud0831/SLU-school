# 校园通真机回归

在仓库根目录使用 Python 3.10+ 和 Android SDK 的 adb。测量和单元测试只使用 Python 标准库，绘图另需本机已有的 matplotlib。将数据存到仓库外，保留设备上的应用数据和设置。以下命令使用 PowerShell，只有一台设备时可省略 `--serial`。

```powershell
adb devices -l
python -B tools/performance/test_measure.py
python -B tools/performance/measure.py home --seconds 60 --out F:\slu-measurements\before
python -B tools/performance/plot.py F:\slu-measurements\before\home.json --out F:\slu-measurements\home.png
python -B tools/performance/timeline.py --seconds 8 --out F:\slu-measurements\before\navigation
```

## 输入与复测

1. 先确认所选设备、同一 Release、主题、页面内容、亮度、网络、温度和电池状态。用已配对的无线 ADB 连接，拔掉电源，确认真实放电。采样脚本不解锁手机、不发手势、不更改刷新率。保持目标页面可见，或在动态测试中按预定的同一轨迹操作。桌面和后台测试需让校园通进程仍在。
2. `measure.py` 通过 `pidof` 选择主进程。经设备主人授权后，默认检查 `su -c id` 并用 ROOT 读性能节点。用 `--no-root` 可直接以普通 shell 采集可读项。单次将有限时长的脚本送给 Android sh，结束时自动退出。采样间隔用 `--interval` 设置，实际间隔见 CSV 的 `uptime_s`。按设备的传感器更新周期选择间隔，重复样本不能当成独立测量。PID 变化时丢弃该轮。
3. 默认只记录原始电流、电压。仅在通过厂商字段、电量计差分和实际放电方向校验后设置 `--unit mA` 或 `--unit uA` 和 `--discharge-sign 1` 或 `--discharge-sign -1`。电压要求为 µV。只有确认电压报单节而电流报串联电池组电流时才用 `--voltage-factor 2`，默认 1。任一样本在充电、方向不符或数据缺失时，整段功率与能耗留空。整机功率以相邻点梯形积分，不能直接归给应用。
4. 在前后台静置、滑动、切页和停手后各测一段，主要场景建议 60 至 120 秒，交错重复运行。屏幕录制和 Perfetto 分开跑。复测后把相同场景的两个 JSON 同时传给 `plot.py`，例如 `python -B tools/performance/plot.py F:\slu-measurements\before\home.json F:\slu-measurements\after\home.json --out F:\slu-measurements\home.png`。

## 读数范围

- CSV 的当前频率为快照。JSON 的 `delta.res`、`delta.idle` 和 `delta.gpuRes` 分别为驱动提供的 CPU 频率驻留计数、CPU 空闲时间和 GPU 频率驻留差分。具体单位由设备决定。线程表使用采样首尾都存在且名称相同的线程，短命线程可能缺席。进程 CPU 以单核为 100%，系统 CPU 按全机归一化。RSS 含共享页。
- KGSL 忙碌率要求 `gpubusy` 提供同一窗口内的忙时间与总时间，属于整机 GPU。其他格式应先适配。只读统计也会产生负载，`sampler_pct` 仅覆盖采样 shell 本身。
- 帧数和卡顿数使用 `dumpsys gfxinfo` 累计值差分。均值和分位数由直方图的毫秒桶估算，`*.frames.csv` 仅为末尾滚动窗口。应用退到后台可能无可用窗口。不要把缺失统计记为零。
- `timeline.py` 是独立短时诊断，要求已授权 ROOT 只读目标线程名。Perfetto 会话用普通 shell 启动，按时自动停止。保存系统时序原文件和目标进程摘要。解析器按 Perfetto v54 未压缩格式提取 FrameTimeline、调度切换、唤醒及 Binder 等事件。未暴露或无记录的事件不能据此断言为零。查看丢事件计数，时序中系统事件无法精确归因到某个控件。原始跟踪可能包含系统进程名，应仅在本地使用。

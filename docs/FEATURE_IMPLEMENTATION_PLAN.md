# SLU 校园通 功能扩展实现交接报告

> 本文档面向接手开发本项目的后续 Agent，基于 `f:\SLU-school` 当前代码库（v2.9.1，Kotlin + Jetpack Compose BOM `2026.08.00`，`minSdk = 26`，`targetSdk = 36`，`compileSdk = 37`）编写，覆盖 6 项新增功能的完整架构设计、数据结构、文件改动清单、兼容性方案与测试验收标准。

---

## 0. 全局约束与工程红线（必读）

1. **绝不破坏已验证的真实协议与安全隔离**：
   - 趣智校园项目钱包（`/account/wallet`）与智慧校园一卡通（`ykt.slu.edu.cn`）完全独立，不做假转账、不本地虚增余额、不自动重复下单。
   - 不改动 `YktPaymentWebScreen` 的支付重定向、支付宝直开、云缴费看门狗与高度修复、微信扫一扫及截屏保存逻辑。
   - 严禁将账号密码以明文存入 `SharedPreferences`；新增加的纯 UI 偏好/别名/配置统一存放在 `slu_online_prefs` 或独立 `slu_appearance_prefs` 中，不污染 `CredentialVault` 加密块结构。
2. **Compose 动效与测试红线**：
   - 严禁在常驻页面使用永不停止的 `rememberInfiniteTransition` 或无限循环协程动效，否则 Robolectric Compose UI 测试中的 `composeRule.waitForIdle()` 会永久阻塞超时。
   - 所有新增个性化配置的默认值必须**100% 保持当前默认外观**，不得破坏 [MainActivitySmokeTest.kt](../app/src/test/java/com/slu/campus/MainActivitySmokeTest.kt)、[CampusViewModelTest.kt](../app/src/test/java/com/slu/campus/CampusViewModelTest.kt) 与 [CampusAppScreenshotTest.kt](../app/src/test/java/com/slu/campus/CampusAppScreenshotTest.kt) 的既有断言。
3. **Windows PowerShell 5.1 构建命令**：
   每次执行 Gradle 命令必须显式注入环境变量（禁止使用 `&&`）：
   ```powershell
   $env:JAVA_HOME = "C:\Program Files\Java\jdk-21"; $env:ANDROID_HOME = "$env:LOCALAPPDATA\Android\Sdk"; .\gradlew.bat :app:testDebugUnitTest :app:assembleDebug --console=plain
   ```
4. **复用现有动效与组件体系**：
   - 动效统一复用 [Motion.kt](../app/src/main/java/com/slu/campus/ui/components/Motion.kt) 中的 `CampusMotion`（`EaseOut = CubicBezierEasing(0.22f, 1f, 0.36f, 1f)`，160–250ms）与 `Modifier.pressScale`。
   - 数字金额、倒计时与日期统一使用 `fontFeatureSettings = "tnum"`。

---

## 1. 功能拆解与推荐实施顺序

建议按依赖关系分 **6 个独立可测试的阶段** 推进（每个阶段结束均可独立编译并通过单测）：

| 阶段 | 功能模块 | 核心依赖 | 预估改动范围 |
| :--- | :--- | :--- | :--- |
| P1 | **明日早课预告** | 现有 `XqeUiState` + `HomeScreen` | 小（纯逻辑 + 首页卡片扩展） |
| P2 | **设备自定义备注名** | `OnlineStore` + `QzxyDeviceInfo` + `CampusViewModel` | 小（持久化 + 展示层优先取别名） |
| P3 | **消费统计看板** | 现有趣智 `projectBills` + 一卡通 `ykt.trades` | 中（纯领域聚合器 + Canvas 图表页面） |
| P4 | **个性化主题色（含 Material You）** | `Theme.kt` + `Color.kt` + `OnlineStore` | 中（色板系统 + 动态取色 + 渐变联动） |
| P5 | **更自由的个性化配置（背景照片 / 遮罩 / 液态玻璃）** | `AppearanceConfig` + `CampusCard` / `CampusBottomBar` / `CampusApp` | 大（核心视觉基础设施，先打通再赋能课表） |
| P6 | **课表外观自定义** | 复用 P5 的背景/遮罩/玻璃基础设施 + `TimetableScreen` | 中（专属课表背景、透明度、圆角、格子高度、列表/网格切换等） |

---

## 2. 模块一：明日早课预告

### 2.1 目标与场景
当今日课程已全部结束（或今天原本没课、且到了下午/傍晚），用户在首页 Hero 卡片和「今日课表」区域无需切进课表页，即可直接看到**明日最早一节课的时间、课程名与教室**，并支持跨周边界（周日晚上查看下一周周一）。

### 2.2 数据与边界逻辑
在新建纯函数工具类 `app/src/main/java/com/slu/campus/domain/TimetablePreview.kt` 中实现（无 Android 依赖，便于单元测试）：

```kotlin
data class TomorrowPreview(
    val date: LocalDate,
    val weekday: Int,
    val targetWeek: Int,
    val courses: List<XqeCourse>,
    val earliestCourse: XqeCourse?,
    val isNextWeekNotLoaded: Boolean,
)
```

核心规则：
1. **触发展示条件**：
   - 已绑定喜鹊儿且当前周课表已加载（`currentWeekLoaded == true`）；
   - 今日无课（`todayCourses.isEmpty()`），或今日所有课程均已过结束时间（`allEnded`）；
   - 时间阈值：当 `todayCourses.isEmpty()` 且 `now >= LocalTime.of(12, 0)`，或今日课程全部结束后立即触发。
2. **数据来源**：
   - 若 `todayWeekday in 1..6`：直接读取已加载的 `xqe.week.coursesFor(todayWeekday + 1)`，零网络开销。
   - 若 `todayWeekday == 7`（周日）：需要下一周 `xqe.currentWeek + 1`（前提 `currentWeek < maxWeek`）。可在 `XqeUiState` 中新增轻缓存字段 `val nextWeekCache: XqeWeek? = null`，在 [CampusViewModel.kt](../app/src/main/java/com/slu/campus/ui/CampusViewModel.kt) 的 `refreshXqeTimetable()` 成功后，若今天是周日且 `currentWeek < maxWeek`，静默后台预取 `currentWeek + 1`（失败忽略，不弹报错），供首页展示；未加载时标记 `isNextWeekNotLoaded = true`。
3. **最早课程选择**：按 `startSection` 升序、`startTime` 升序取第一门课程，展示如：`明日早课 08:00 · 高等数学 A2 · 博学楼 B203`。若明日共多节课，副标题显示 `明天共 N 节课 · 首节 08:00`，点击直达课表页并自动选中 `tomorrowWeekday`（若跨周则自动切换到 `currentWeek + 1`）。

### 2.3 UI 改动
- [HomeScreen.kt](../app/src/main/java/com/slu/campus/ui/screens/HomeScreen.kt)：
  - `TodayHero`：今日课全部结束时，标题保留「今日 N 节课已结束」或「今日无课」，下方附带一层半透明玻璃胶囊预览条展示明日最早一节课（例如 `明日首节 08:00 · 高等数学 A2 @博学楼 B203`），点击直接切至课表页并定位明天。
  - 「今日课表」区块：当今日无课或已全部结束且明日有课时，在卡片下方附带一个折叠/紧凑的「明日早课预告」分组（最多显示明日首 2 节课 +「查看完整课表」）。

---

## 3. 模块二：设备自定义备注名（与置顶排序）

### 3.1 目标与场景
趣智校园下发的设备名通常较长（如 `安徽三联学院东区3号楼5层512`、`洗衣房2号机`），允许用户为任意已绑定设备设置简短好记的自定义备注（如 `我寝室热水器`、`楼下快洗2号`）并支持恢复默认名称，以及将最常用设备置顶。

### 3.2 数据模型与持久化
- **数据键**：按设备规范化 MAC（`device.macAddress.uppercase()`）映射，跨项目重绑也能保留别名。
- [OnlineStore.kt](../app/src/main/java/com/slu/campus/online/OnlineStore.kt)：
  - 新增方法 `loadDeviceAliases(): Map<String, String>` 与 `saveDeviceAliases(aliases: Map<String, String>)`（以 JSON 对象存于 `slu_online_prefs` 的 `KEY_DEVICE_ALIASES = "device_aliases_json"`）；
  - 可选新增 `loadPinnedDeviceMacs(): Set<String>` / `savePinnedDeviceMacs(macs: Set<String>)`（`KEY_PINNED_DEVICES`），用于多台同类设备时的置顶排序。
- [CampusUiState.kt](../app/src/main/java/com/slu/campus/ui/CampusUiState.kt)：
  - 在 `QzxyUiState` 新增：
    ```kotlin
    val deviceAliases: Map<String, String> = emptyMap(),
    val pinnedDeviceMacs: Set<String> = emptySet(),
    ```
  - 新增辅助扩展函数（放在 `CampusUiState.kt` 或 `QzxyUiState` 内）：
    ```kotlin
    fun deviceLabel(device: QzxyDeviceInfo): String =
        deviceAliases[device.macAddress.uppercase()]?.takeIf { it.isNotBlank() } ?: device.displayName

    fun orderedDevicesFor(category: LifeCategory): List<QzxyDeviceInfo> =
        devicesFor(category).sortedByDescending { it.macAddress.uppercase() in pinnedDeviceMacs }
    ```
- [CampusViewModel.kt](../app/src/main/java/com/slu/campus/ui/CampusViewModel.kt)：
  - `init` 读取 `store.loadDeviceAliases()` 与 `store.loadPinnedDeviceMacs()` 注入初始状态；
  - 新增 `renameDevice(device: QzxyDeviceInfo, alias: String)`：裁剪空白并限制最大长度（如 18 字）；传入空白视为恢复默认名称（从 map 中删除该 key），持久化并 `notify("已更新设备备注")`；
  - 新增 `togglePinDevice(device: QzxyDeviceInfo)`：切换置顶状态并持久化；
  - **注意**：解绑设备或退出登录时，**不需要强行清空别名**（也可按需仅保留，避免用户重新扫码后白写一遍；或在 `logoutQzxy()` 中可选择保留/清除，建议在注释中写明策略）。

### 3.3 UI 交互入口
1. [LifeScreen.kt](../app/src/main/java/com/slu/campus/ui/screens/LifeScreen.kt)：
   - `BoundDeviceRow`：优先显示 `qzxy.deviceLabel(device)`，若有自定义备注，副标题可附带原名；在「解绑」旁增加小巧的编辑图标按钮 `Icons.Rounded.Edit` 弹出重命名弹窗（含输入框、原名参考、「恢复默认」与「保存」）。
   - `LifeServiceCard` 使用 `qzxy.deviceLabel(device)`。
2. [HomeScreen.kt](../app/src/main/java/com/slu/campus/ui/screens/HomeScreen.kt)：
   - `QuickLifeCard` 副标题使用 `qzxy.deviceLabel(device)`。
3. [LifeDeviceScreen.kt](../app/src/main/java/com/slu/campus/ui/screens/LifeDeviceScreen.kt)、[WasherScreen.kt](../app/src/main/java/com/slu/campus/ui/screens/WasherScreen.kt)、[HairdryerScreen.kt](../app/src/main/java/com/slu/campus/ui/screens/HairdryerScreen.kt)：
   - 顶部设备切换 `ChoicePill`（按 `orderedDevicesFor` 排序）、Hero 卡片标题以及弹窗提示均改用 `qzxy.deviceLabel(device)`；Hero 卡片右上角或设备名称旁提供一个轻量的编辑图标入口，支持就地改名与置顶。

---

## 4. 模块三：消费统计看板（Spending Analytics Dashboard）

### 4.1 目标与数据来源
聚合**当前已真实获取的两类账单**（不伪造数据，仍明确区分来源）：
1. **趣智校园消费**：`qzxy.projectBills`（近三个月全部项目：洗澡 / 喝水 / 洗衣 / 吹风 / 其他）。
2. **校园一卡通交易**：`ykt.trades`（支出与充值记录，消费场景含食堂、超市、扫码等）。

> **合规提醒**：看板必须清晰标注「数据统计自已同步的趣智校园与一卡通记录；两大钱包余额相互独立」，且当仅登录其中一个系统时，自动只展示已登录系统的统计，未登录侧给出轻引导卡。

### 4.2 领域聚合层设计（纯 Kotlin，可单测）
新建 `app/src/main/java/com/slu/campus/domain/SpendingAnalytics.kt`：

```kotlin
enum class SpendingSourceFilter(val label: String) {
    ALL("全部"),
    YKT("一卡通"),
    QZXY("趣智生活"),
}

enum class SpendingPeriod(val label: String, val days: Int) {
    WEEK("近 7 天", 7),
    MONTH("近 30 天", 30),
    QUARTER("近 90 天", 90),
}

data class SpendingCategorySlice(
    val id: String,
    val label: String,
    val amountCents: Long,
    val count: Int,
    val ratio: Float,
    val accent: Accent,
)

data class DailySpendingPoint(
    val date: LocalDate,
    val label: String,       // "12/14" 或 "周一"
    val expenseCents: Long,
    val incomeCents: Long,
)

data class SpendingSummary(
    val totalExpenseCents: Long,
    val totalIncomeCents: Long,
    val avgDailyExpenseCents: Long,
    val transactionCount: Int,
    val maxSingleExpenseCents: Long,
    val categories: List<SpendingCategorySlice>,
    val dailyPoints: List<DailySpendingPoint>,
    val topMerchantsOrDevices: List<Pair<String, Long>>,
)
```

- **分类规则**：
  - 趣智账单按 `QzxyBill.category` 归类为：洗澡、喝水、洗衣、吹风、其他生活。
  - 一卡通支出（`amountCents < 0`）按 `devName` / `desc` 关键字智能归类：食堂餐饮（含「食堂/餐/饭/饮/面/粉/烧烤/咖啡」）、校园超市（含「超市/商店/便利/百货/水吧」）、其他一卡通消费；正数为充值/补助收入（不计入总支出，单独统计为 `totalIncomeCents`）。
- **月度预算（本地存储）**：
  - 在 `OnlineStore` 增加 `loadMonthlyBudgetYuan(): Int?` / `saveMonthlyBudgetYuan(yuan: Int?)`（默认 `null` 表示未设置），在看板页显示「本月已用 / 预算进度条」与剩余日均可用额度。

### 4.3 路由与可视化界面（原生 Compose Canvas，零图表库依赖）
1. [CampusUiState.kt](../app/src/main/java/com/slu/campus/ui/CampusUiState.kt)：新增 `DetailRoute.SpendingStats`。
2. [CampusApp.kt](../app/src/main/java/com/slu/campus/ui/CampusApp.kt)：注册 `DetailRoute.SpendingStats -> SpendingStatsScreen(state, viewModel)`。
3. 入口位置：
   - [BillsScreen.kt](../app/src/main/java/com/slu/campus/ui/screens/BillsScreen.kt) 顶部 `actions` 增加统计图标 `Icons.Rounded.BarChart`；
   - [LifeScreen.kt](../app/src/main/java/com/slu/campus/ui/screens/LifeScreen.kt) / [ProfileScreen.kt](../app/src/main/java/com/slu/campus/ui/screens/ProfileScreen.kt) 增加「消费统计」入口。
4. 新建 `app/src/main/java/com/slu/campus/ui/screens/SpendingStatsScreen.kt`：
   - **顶部筛选**：`SpendingPeriod`（近 7 天 / 近 30 天 / 近 90 天）+ `SpendingSourceFilter`（全部 / 一卡通 / 趣智生活）。
   - **汇总 Hero 卡**：使用 `HeroCardContainer`，展示总支出、日均支出、交易笔数，以及可选的预算进度条（`animateFloatAsState` 平滑过渡，有限动画）。
   - **支出趋势柱状图（Compose `Canvas`）**：绘制近 7 天（逐日）或近 30/90 天（按周/按月聚合）圆角柱状图，点击/选中某根柱子弹出气泡显示精确日期与金额，柱高切换用 `animateFloatAsState(tween(240, easing = CampusMotion.EaseOut))`。
   - **分类占比圆环图（Compose `Canvas`）**：使用 `drawArc` 绘制分段圆环（带 2° 间隙），中心展示当前选中分类或总支出，下方配图例列表与金额/百分比（等宽 `tnum`）。
   - **高频去处 Top 5**：列出消费最多的食堂窗口或生活设备排行。

---

## 5. 模块四：个性化主题色（含 Material You 动态取色）

### 5.1 数据模型
在 `app/src/main/java/com/slu/campus/data/AppearanceModels.kt`（新建文件，统一承载模块四、五、六全部配置）中定义：

```kotlin
enum class ThemePalette(val label: String, val seedColorHex: Long) {
    COBALT("校园钴蓝", 0xFF1F54D8),   // 当前默认，保证零回归
    DYNAMIC("壁纸取色", 0xFF1F54D8),  // Android 12+ dynamicLightColorScheme / dynamicDarkColorScheme
    EMERALD("松石青绿", 0xFF0B836A),
    CORAL("霞光暖橙", 0xFFD9641E),
    IRIS("暮光靛紫", 0xFF5A3DD4),
    ROSE("樱绯玫红", 0xFFC43B5C),
    SLATE("极简石墨", 0xFF334155),
}
```

### 5.2 色板与渐变联动
1. [Theme.kt](../app/src/main/java/com/slu/campus/ui/theme/Theme.kt)：
   - `SLUCampusTheme` 签名扩展（保留默认参数兼容所有既有调用与测试）：
     ```kotlin
     @Composable
     fun SLUCampusTheme(
         darkTheme: Boolean,
         appearance: AppearanceConfig = AppearanceConfig(),
         content: @Composable () -> Unit,
     )
     ```
   - 当 `appearance.palette == ThemePalette.DYNAMIC && Build.VERSION.SDK_INT >= Build.VERSION_CODES.S` 时，使用 `dynamicDarkColorScheme(context)` / `dynamicLightColorScheme(context)`；API < 31 自动回落到 `COBALT` 并在 UI 上提示“壁纸取色需要 Android 12 及以上系统”。
   - 为每套预设 `ThemePalette` 编写手工精调的浅色/深色 `ColorScheme`（仅覆盖 `primary` / `primaryContainer` / `onPrimaryContainer` / `secondary` / `surfaceTint` 等核心 token，并微调中性背景色温，确保 WCAG AA 对比度 ≥ 4.5:1）。
   - 提供 `LocalAppearanceConfig = staticCompositionLocalOf { AppearanceConfig() }`，在 `SLUCampusTheme` 内通过 `CompositionLocalProvider(LocalAppearanceConfig provides appearance)` 下发给全应用。
2. [Color.kt](../app/src/main/java/com/slu/campus/ui/theme/Color.kt)：
   - `heroBlueGradient()` 与 `heroProfileGradient()` 读取 `LocalAppearanceConfig.current.palette` 或 `MaterialTheme.colorScheme.primary` 动态派生协调的三段渐变色（默认 `COBALT` 返回当前精确色值不变），使首页 Hero、我的页 Hero 与主题色高度统一；而喝水/洗衣/吹风等业务专属功能色保留语义色或轻度融合主题色。

---

## 6. 模块五：更自由的个性化配置（自定义背景照片 / 遮罩强度 / 液态玻璃效果）

这是用户最期待的视觉亮点，必须兼顾**高颜值、高可读性、全版本兼容（API 26–37）、高帧率与测试稳定性**。

### 6.1 统一配置数据模型（`AppearanceModels.kt`）

```kotlin
enum class GlassStyle(val label: String, val description: String) {
    SOLID("纯净实体", "经典不透明卡片与轻微阴影，最省电清晰"),
    FROSTED("柔雾磨砂", "柔和半透明表面，隐约透出底层背景色"),
    LIQUID_GLASS("液态玻璃", "高透折射质感 + 顶部镜面高光描边 + 背景柔焦"),
}

data class AppearanceConfig(
    val palette: ThemePalette = ThemePalette.COBALT,
    val glassStyle: GlassStyle = GlassStyle.SOLID,

    // 全局背景配置
    val globalBgImagePath: String? = null,      // 应用私有目录绝对路径（非 content:// URI）
    val globalScrimAlpha: Float = 0.28f,        // 遮罩强度 0.0f..0.85f（浅色模式叠白/深色模式叠黑）
    val globalBgBlurDp: Float = 0f,             // 背景照片模糊半径 0f..24f（开启液态玻璃时推荐 12f..18f）

    // 液态玻璃与卡片表面参数
    val cardOpacity: Float = 1.0f,              // 卡片底色不透明度 0.35f..1.0f（SOLID 忽略，始终 1.0）
    val glassSpecularStrength: Float = 0.7f,    // 镜面高光与折射边强度 0.0f..1.0f
    val cardCornerRadiusDp: Int = 22,           // 卡片圆角 14..28dp
    val bottomBarGlassEnabled: Boolean = true,  // 底部导航栏是否同步应用液态玻璃

    // 课表专属外观配置（供模块六使用）
    val timetable: TimetableAppearance = TimetableAppearance(),
)
```

> **默认值铁律**：`AppearanceConfig()` 的默认值为 `COBALT + SOLID + globalBgImagePath = null + cardOpacity = 1.0f + cardCornerRadiusDp = 22`，确保默认状态下与现有截图和单测完全一致。

### 6.2 背景照片导入与安全存储（`BackgroundImageStore.kt`）
新建 `app/src/main/java/com/slu/campus/data/BackgroundImageStore.kt`：
1. **选图方式**：使用 `ActivityResultContracts.PickVisualMedia()`（`PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly)`），免申请存储权限，原生支持 Android 8–16。
2. **异步降采样落盘**：
   - 在 `Dispatchers.IO` 读取 `contentResolver.openInputStream(uri)`，先 `inJustDecodeBounds = true` 计算 `inSampleSize`，将长边限制在 **1600px–1920px** 以内，避免原图 1200 万像素导致 OOM。
   - 处理 EXIF 旋转（或用 `ImageDecoder` on API 28+ 自动纠正旋转方向）。
   - 压缩为高质量 JPEG（quality 88）写入 `File(context.filesDir, "backgrounds/${slot}_${System.currentTimeMillis()}.jpg")`，同时删除该槽位旧文件（防止文件名不变导致位图缓存不刷新）。
   - **API 26–30 兼容模糊缓存**：由于 Compose `Modifier.blur()` 仅在 Android 12（API 31+）通过 `RenderEffect` 硬件生效，对 API < 31 设备可在落盘或调滑块时用纯 Kotlin 快速 StackBlur 对低分辨率副本（如长边 360px）生成一份模糊图，再按 `globalBgBlurDp` 透明度平滑叠层，做到 **API 26 到 37 全版本一致的流畅模糊效果**！
3. **内存缓存**：用 `remember(path)` + `produceState<ImageBitmap?>(null, path)` 在 `Dispatchers.IO` 解码并缓存在单一 `LruCache<String, ImageBitmap>(maxSize = 3)` 中，杜绝重组时重复解码掉帧。

### 6.3 液态玻璃（Liquid Glass）视觉实现规范
在 `app/src/main/java/com/slu/campus/ui/components/LiquidGlass.kt`（新建）中封装统一视觉原语，**无需引入重量级第三方库**，并确保在深浅色模式及有无背景图时都极具质感：

1. **全局背景画布层（`CampusBackdropSurface`）**：
   - 放置在 [CampusApp.kt](../app/src/main/java/com/slu/campus/ui/CampusApp.kt) 的根 `Box` 最底层，在 `Scaffold` 之下（将 `Scaffold.containerColor` 设为 `Color.Transparent`，无背景图时画布底色为 `MaterialTheme.colorScheme.background`）。
   - 分层渲染顺序：
     1. 底层实色背景 `colorScheme.background`；
     2. 用户自定义背景照片 `Image(bitmap, contentScale = ContentScale.Crop)` + 模糊处理（API 31+ 直接使用 `Modifier.blur(globalBgBlurDp.dp, BlurredEdgeTreatment.Rectangle)`；API 26–30 使用降采样 StackBlur 缓存图按比例 alpha 叠加）；
     3. 遮罩层（Scrim）：浅色模式下叠加 `colorScheme.background.copy(alpha = globalScrimAlpha)`，深色模式下叠加 `Color(0xFF060A14).copy(alpha = globalScrimAlpha)`，并可在顶部状态栏区域额外加一道 80dp 柔和渐变遮罩，保证状态栏文字与标题永远清晰。
2. **液态玻璃表面层（`Modifier.liquidGlassSurface(...)`）**：
   应用于 [Common.kt](../app/src/main/java/com/slu/campus/ui/components/Common.kt) 的 `CampusCard`、[CampusBottomBar.kt](../app/src/main/java/com/slu/campus/ui/components/CampusBottomBar.kt)、顶部悬浮条、以及 `DetailScaffold` 顶栏：
   - **`SOLID` 模式**：保持现有纯白/深灰实心卡片 + 1dp `outlineVariant` 边框。
   - **`FROSTED` 模式**：半透明主题底色（`surface.copy(alpha = cardOpacity.coerceIn(0.45f, 0.94f))`）+ 柔和描边。
   - **`LIQUID_GLASS` 模式**：
     - **透光底色渐变**：从左上到右下的微斜向双色半透明填充（浅色模式：白 62% -> 淡主题色 38% 乘以 `cardOpacity`；深色模式：深蓝灰 58% -> 极微白光 24% 乘以 `cardOpacity`）。
     - **液态折射镜面高光描边（Specular Rim）**：`1.25.dp` 对角线渐变描边：左上高光 `Color.White.copy(alpha = 0.72f * specular)` -> 中段 `Color.White.copy(alpha = 0.16f * specular)` -> 右下反光 `primary.copy(alpha = 0.35f * specular)`（深色模式白光 alpha 适度下调至 `0.38f` 防止刺眼）。
     - **顶部内折射高光带（Inner Top Sheen）**：通过 `Modifier.drawWithContent` 在圆角顶部边缘内部绘制 1.5dp–12dp 极柔和的垂直白光衰减带，呈现水滴/液态玻璃的饱满厚度感。
     - **轻盈投影**：无硬黑影，使用极低透明度彩色/环境阴影。
   - **关于 `HeroCardContainer` 的协调**：当存在自定义背景图且处于 `LIQUID_GLASS` 模式时，`HeroCardContainer` 的渐变 alpha 可温和调整至 `0.86f–0.92f` 并增强玻璃边缘高光，让 Hero 卡同样呈现晶莹感而不丢文字对比度。
   - **关于 `DetailScaffold`**：当 `globalBgImagePath != null` 时，将 `DetailScaffold` 的 `containerColor` 与 `topBar` 背景改为透明/半透明玻璃，使详情页同样透出全局背景（但 `YktPaymentWebScreen` 保持纯白背景不变，防止影响支付二维码扫码识别！）。

### 6.4 实时所见即所得配置页（`PersonalizationScreen.kt`）
新增路由 `DetailRoute.Personalization`，替换或升级 [ProfileScreen.kt](../app/src/main/java/com/slu/campus/ui/screens/ProfileScreen.kt) 中的「外观模式」入口为「外观与个性化」：
1. **顶部实时预览舞台（Sticky / 顶置微缩预览卡）**：
   - 在一块 `200.dp` 高的圆角画布内，实时渲染：选中的背景图 + 遮罩强度 + 背景模糊 + 1 张缩略 Hero 胶囊 + 1 张缩略玻璃卡片 + 示例中文标题/副标题 + 迷你底部导航栏。
   - 拖动任意滑块（遮罩强度、模糊度、卡片透明度、高光强度、圆角大小）均在预览区 **60fps 实时反馈**。
2. **分组控制项**：
   - **深浅模式**：跟随系统 / 浅色 / 深色（`ChoicePill` 三选一，替代原弹窗）。
   - **主题配色**：横向色球选择器（支持点击切换 7 套 `ThemePalette`，选中带缩放与勾标动效）。
   - **卡片质感**：`纯净实体` / `柔雾磨砂` / `液态玻璃` 分段选择，选中液态玻璃时 `AnimatedVisibility` 展开「卡片不透明度」「镜面高光强度」「卡片圆角」「底栏同步玻璃」滑块与开关。
   - **全局背景照片**：选图按钮（`PickVisualMedia`）+ 清除背景按钮 + 快捷预设（可选内置 3–4 套纯代码绘制的柔和抽象极光渐变壁纸，不占 APK 体积！）+ 「背景遮罩强度」滑块 + 「背景模糊强度」滑块。
   - **可读性防呆提示**：当 `globalBgImagePath != null && globalScrimAlpha < 0.15f && cardOpacity < 0.5f` 时，用 `InfoNote` 提示“当前背景较亮/透明，建议适当调高遮罩或卡片不透明度以保证阅读清晰”。
   - **底部操作**：提供「一键恢复默认外观」按钮（带确认弹窗）。

---

## 7. 模块六：课表外观自定义

### 7.1 数据模型（内嵌于 `AppearanceConfig.timetable`）

```kotlin
enum class TimetableViewMode(val label: String) {
    WEEK_GRID("周网格"),
    DAY_AGENDA("日列表"),
}

data class TimetableAppearance(
    val viewMode: TimetableViewMode = TimetableViewMode.WEEK_GRID,
    val customBgImagePath: String? = null,      // 课表独立背景图；为 null 时可选择是否继承全局背景
    val inheritGlobalBg: Boolean = true,
    val bgScrimAlpha: Float = 0.25f,            // 课表背景遮罩强度 0.0f..0.85f
    val bgBlurDp: Float = 0f,                   // 课表背景模糊强度 0f..24f
    val courseCardAlpha: Float = 0.92f,         // 课程方块透明度 0.45f..1.0f
    val courseCornerRadiusDp: Int = 10,         // 课程方块圆角 6..16dp
    val gridCellHeightDp: Int = 56,             // 每节高度 46..72dp（紧凑 / 标准 / 舒展）
    val showGridLines: Boolean = true,          // 是否显示网格线
    val showTeacherOnBlock: Boolean = false,    // 课程方块上是否同时显示教师名
    val showWeekend: Boolean = true,            // 是否显示周六周日（关闭时 5 列更宽敞！）
    val useGlassCourseBlock: Boolean = false,   // 课程方块启用液态玻璃镜面描边
)
```

### 7.2 课表页面改动（[TimetableScreen.kt](../app/src/main/java/com/slu/campus/ui/screens/TimetableScreen.kt)）
1. **顶部工具栏入口**：在刷新按钮旁新增外观图标按钮 `Icons.Rounded.Palette`（圆形轻容器按钮，与刷新按钮视觉对称），点击弹出 `TimetableAppearanceSheet`（`ModalBottomSheet`）直接就地调整并实时预览下方课表！也可在「外观与个性化」页设置。
2. **背景与遮罩联动**：
   - 有效背景图 = `timetable.customBgImagePath ?: if (timetable.inheritGlobalBg) appearance.globalBgImagePath else null`。
   - 有背景图时，星期表头和网格容器底色切换为透明/半透明玻璃，确保背景整屏贯通。
3. **网格显示增强**：
   - **隐藏周末（5 天模式）**：当 `showWeekend == false` 且周六周日均无课时仅渲染 `1..5` 列（每列变宽 40%，课程名几乎不换行！若周六/周日有课则自动提示或临时显示）。
   - **节次高度**：`GridCellHeight` 从常量改为读取 `timetable.gridCellHeightDp.dp`。
   - **课程方块定制**：`CourseBlock` 应用 `courseCardAlpha`、`courseCornerRadiusDp`、可选 `showTeacherOnBlock`、以及 `useGlassCourseBlock` 镜面描边效果。
   - **周网格 / 日列表双视图切换**：`viewMode == TimetableViewMode.DAY_AGENDA` 时，使用 `AnimatedContent` 平滑切换为类似日程表的单日大卡片列表（大字显示起止时间、节次、地点、教师与周次，适合手机单手快速浏览当天课程）。

---

## 8. 持久化与状态管理清单

| 文件 | 变更内容 |
| :--- | :--- |
| `app/src/main/java/com/slu/campus/data/AppearanceModels.kt`（新建） | `ThemePalette`, `GlassStyle`, `TimetableViewMode`, `TimetableAppearance`, `AppearanceConfig` 及其 JSON 编解码与数值区间 `normalize()` |
| `app/src/main/java/com/slu/campus/data/BackgroundImageStore.kt`（新建） | 选图降采样落盘、旧文件清理、API 26–30 StackBlur 缓存生成与 `LruCache` 解码 |
| `app/src/main/java/com/slu/campus/domain/TimetablePreview.kt`（新建） | 明日早课预告与跨周预览计算纯函数 |
| `app/src/main/java/com/slu/campus/domain/SpendingAnalytics.kt`（新建） | 趣智 + 一卡通双源账单聚合、分类归类、趋势分桶与预算进度计算纯函数 |
| [OnlineStore.kt](../app/src/main/java/com/slu/campus/online/OnlineStore.kt) | 持久化 `AppearanceConfig`、`deviceAliases`、`pinnedDeviceMacs`、`monthlyBudgetYuan`（均存普通 prefs，不触碰 `CredentialVault`） |
| [CampusUiState.kt](../app/src/main/java/com/slu/campus/ui/CampusUiState.kt) | 新增 `appearance: AppearanceConfig`、`monthlyBudgetYuan: Int?`、`QzxyUiState.deviceAliases / pinnedDeviceMacs`、`XqeUiState.nextWeekCache`、`DetailRoute.SpendingStats`、`DetailRoute.Personalization` |
| [CampusViewModel.kt](../app/src/main/java/com/slu/campus/ui/CampusViewModel.kt) | 初始化加载新配置；新增 `updateAppearance`、`resetAppearance`、`setGlobalBackground`、`setTimetableBackground`、`renameDevice`、`togglePinDevice`、`setMonthlyBudget`；周日自动静默预取 `nextWeekCache` |

---

## 9. UI 文件变更清单

| 文件 | 变更内容 |
| :--- | :--- |
| [Theme.kt](../app/src/main/java/com/slu/campus/ui/theme/Theme.kt) & [Color.kt](../app/src/main/java/com/slu/campus/ui/theme/Color.kt) | 多套预设主题色板、Android 12+ 动态取色、`LocalAppearanceConfig` 下发、Hero 渐变联动 |
| `app/src/main/java/com/slu/campus/ui/components/LiquidGlass.kt`（新建） | `CampusBackdropSurface`、`Modifier.liquidGlassSurface`、内置抽象极光预设背景渲染 |
| [Common.kt](../app/src/main/java/com/slu/campus/ui/components/Common.kt) | `CampusCard`、`DetailScaffold`、`HeroCardContainer`、`InfoNote` 响应 `LocalAppearanceConfig`（圆角、不透明度、液态玻璃描边与透光高光） |
| [CampusBottomBar.kt](../app/src/main/java/com/slu/campus/ui/components/CampusBottomBar.kt) | 支持液态玻璃悬浮底栏模式（开启背景图与玻璃时自动浮起带镜面描边） |
| [CampusApp.kt](../app/src/main/java/com/slu/campus/ui/CampusApp.kt) | 根布局接入 `CampusBackdropSurface`；向 `SLUCampusTheme` 透传 `state.appearance`；路由表注册 `SpendingStats` 和 `Personalization` |
| `app/src/main/java/com/slu/campus/ui/screens/PersonalizationScreen.kt`（新建） | 实时预览舞台 + 深浅模式 / 主题色 / 液态玻璃参数 / 自定义背景图 / 遮罩 / 模糊 / 一键重置 |
| `app/src/main/java/com/slu/campus/ui/screens/SpendingStatsScreen.kt`（新建） | 消费统计看板（时间/来源筛选 + 预算条 + Canvas 柱状图 + Canvas 分类环图 + 高频排行） |
| [HomeScreen.kt](../app/src/main/java/com/slu/campus/ui/screens/HomeScreen.kt) | 接入明日早课预告；设备名称改用 `deviceLabel` |
| [TimetableScreen.kt](../app/src/main/java/com/slu/campus/ui/screens/TimetableScreen.kt) | 接入课表外观自定义面板、独立背景/遮罩/模糊、5 天模式、节次高度、玻璃课程块与日列表视图 |
| [LifeScreen.kt](../app/src/main/java/com/slu/campus/ui/screens/LifeScreen.kt)、[LifeDeviceScreen.kt](../app/src/main/java/com/slu/campus/ui/screens/LifeDeviceScreen.kt)、[WasherScreen.kt](../app/src/main/java/com/slu/campus/ui/screens/WasherScreen.kt)、[HairdryerScreen.kt](../app/src/main/java/com/slu/campus/ui/screens/HairdryerScreen.kt) | 全面使用 `deviceLabel`、`orderedDevicesFor` 并提供重命名/置顶入口 |
| [BillsScreen.kt](../app/src/main/java/com/slu/campus/ui/screens/BillsScreen.kt)、[ProfileScreen.kt](../app/src/main/java/com/slu/campus/ui/screens/ProfileScreen.kt) | 新增消费统计看板入口与外观个性化入口 |

---

## 10. 测试与视觉验收标准

接手 Agent 在交付前必须完成以下验证：

1. **新增单元测试**：
   - `TimetablePreviewTest.kt`：覆盖「今日还有课不预告」「今日课全部结束预告明日最早课」「周日跨周读取 `nextWeekCache`」「期末最后一周不越界」。
   - `SpendingAnalyticsTest.kt`：覆盖「双源聚合」「按 7/30/90 天裁剪」「一卡通正数充值不计入支出」「关键字分类准确」「空数据不除零崩溃」。
   - `AppearanceStoreTest.kt`：覆盖 `AppearanceConfig` 与 `TimetableAppearance` 持久化往返读写、越界浮点参数自动 `coerceIn` 归一化、默认配置与历史版本零冲突。
   - `CampusViewModelTest.kt`：补充设备重命名、恢复默认、置顶排序、`updateAppearance`/`resetAppearance` 持久化测试。
2. **截图扩展与人工视觉核验**：
   - 在 [CampusAppScreenshotTest.kt](../app/src/test/java/com/slu/campus/CampusAppScreenshotTest.kt) 追加截图用例：
     - 消费统计看板（浅色）
     - 外观与个性化页（液态玻璃 + 渐变背景预览）
     - 液态玻璃主题下的首页与自定义课表页（浅色 & 深色）
   - 逐张检查生成 PNG：确认无文字截断、无背景对比度不足、深浅色与 `360dp` 窄屏均排版清晰。
3. **最终构建与全量绿灯**：
   ```powershell
   $env:JAVA_HOME = "C:\Program Files\Java\jdk-21"; $env:ANDROID_HOME = "$env:LOCALAPPDATA\Android\Sdk"; .\gradlew.bat :app:testDebugUnitTest :app:assembleDebug --console=plain
   ```
   要求全部单元测试 100% 通过且 `app-debug.apk` 成功产出。

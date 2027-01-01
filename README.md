# SLU 校园通 · v1.4.0

将安徽三联学院分散的校园日常服务整合进一个原生 Android（Jetpack Compose）应用，覆盖**校园生活设备、智慧校园一卡通、喜鹊儿课表与教务/空教室/教师课表、第二课堂全模块、图书馆借阅与馆藏检索、智慧校园宿舍外出报备、桌面小组件、本地提醒、离线缓存**与**在线更新**。

> 本应用为个人第三方工具，与学校官方、趣智校园、喜鹊儿及支付宝均无隶属关系；应用图标取自学校公开校徽资源，仅作个人校园工具标识。更详细的接口协议与架构见 [docs/ARCHITECTURE.md](docs/ARCHITECTURE.md)。

---

## 1.4.0 更新

- [GitHub Release](https://github.com/raincloud0831/SLU-school/releases/tag/v1.4.0) · [蒲公英安装页](https://www.pgyer.com/sluxiaoyuantong)
- 首页和「我的」新增站内搜索，支持常用说法和拼写建议。首页按周末、节日及假期显示问候语，可自定义寒暑假起止日期。
- 悬浮底栏随内容实时变化。滚动到边界时按剩余速度缓冲。轻拉先显示回弹效果，下拉达到阈值时触发一次刷新。
- 课程详情和编辑面板适配窄屏。洗澡、饮水、洗衣和吹风统一处理状态不明确的情况。

## 界面预览

> 所有截图均由 Robolectric 测试使用虚构数据渲染，不含任何真实账号或支付信息。

<table>
  <tr>
    <td align="center" width="25%">
      <img src="docs/screenshots/43-home-v12.png" width="200" alt="首页概览" /><br />
      <sub><b>首页概览（时间·学校·班级）</b></sub>
    </td>
    <td align="center" width="25%">
      <img src="docs/screenshots/04-timetable.png" width="200" alt="全周课程表" /><br />
      <sub><b>全周课程表与 3 项常用工具</b></sub>
    </td>
    <td align="center" width="25%">
      <img src="docs/screenshots/39-timetable-freerooms.png" width="200" alt="实时空教室矩阵" /><br />
      <sub><b>实时空教室矩阵</b></sub>
    </td>
    <td align="center" width="25%">
      <img src="docs/screenshots/40-timetable-teacher.png" width="200" alt="全校教师课表" /><br />
      <sub><b>全校教师课表</b></sub>
    </td>
  </tr>
  <tr>
    <td align="center" width="25%">
      <img src="docs/screenshots/44-exam-schedule.png" width="200" alt="自定义考试与教务排考" /><br />
      <sub><b>考试安排</b></sub>
    </td>
    <td align="center" width="25%">
      <img src="docs/screenshots/45-exam-narrow.png" width="200" alt="窄屏大字体下的考试安排" /><br />
      <sub><b>窄屏与大字体</b></sub>
    </td>
    <td align="center" width="25%">
      <img src="docs/screenshots/46-feature-search.png" width="200" alt="按类别浏览校园功能" /><br />
      <sub><b>功能搜索</b></sub>
    </td>
    <td align="center" width="25%">
      <img src="docs/screenshots/47-feature-results.png" width="200" alt="输入考试后的匹配结果" /><br />
      <sub><b>搜索「考试」</b></sub>
    </td>
  </tr>
  <tr>
    <td align="center" width="25%">
      <img src="docs/screenshots/48-search-glass.png" width="200" alt="紫色玻璃搜索页" /><br />
      <sub><b>主题搜索</b></sub>
    </td>
    <td align="center" width="25%">
      <img src="docs/screenshots/49-search-suggestion.png" width="200" alt="输入空教示时的错字建议" /><br />
      <sub><b>错字建议</b></sub>
    </td>
    <td align="center" width="25%">
      <img src="docs/screenshots/50-glass-controls.png" width="200" alt="调节玻璃折射与眩光" /><br />
      <sub><b>玻璃调节</b></sub>
    </td>
    <td align="center" width="25%">
      <img src="docs/screenshots/53-dryer-occupied.png" width="200" alt="联网吹风机剩余时间" /><br />
      <sub><b>他人使用倒计时</b></sub>
    </td>
  </tr>
  <tr>
    <td align="center" width="25%">
      <img src="docs/screenshots/37-second-classroom.png" width="200" alt="第二课堂总览" /><br />
      <sub><b>第二课堂总览</b></sub>
    </td>
    <td align="center" width="25%">
      <img src="docs/screenshots/38-second-classroom-evaluate.png" width="200" alt="综测在线申报" /><br />
      <sub><b>综测申报（必填红星）</b></sub>
    </td>
    <td align="center" width="25%">
      <img src="docs/screenshots/41-academic-grades.png" width="200" alt="学业与考务成绩" /><br />
      <sub><b>学业与考务（成绩/四六级）</b></sub>
    </td>
    <td align="center" width="25%">
      <img src="docs/screenshots/42-app-update-dialog.png" width="200" alt="在线更新" /><br />
      <sub><b>在线更新（蒲公英/GitHub）</b></sub>
    </td>
  </tr>
  <tr>
    <td align="center" width="25%">
      <img src="docs/screenshots/06-life-hub.png" width="200" alt="校园生活与双钱包" /><br />
      <sub><b>校园生活与双钱包</b></sub>
    </td>
    <td align="center" width="25%">
      <img src="docs/screenshots/19-ykt-center.png" width="200" alt="校园一卡通" /><br />
      <sub><b>校园一卡通</b></sub>
    </td>
    <td align="center" width="25%">
      <img src="docs/screenshots/30-library-loans.png" width="200" alt="图书馆借阅与续借" /><br />
      <sub><b>图书馆借阅与目标</b></sub>
    </td>
    <td align="center" width="25%">
      <img src="docs/screenshots/23-personalization-glass.png" width="200" alt="个性化与液态玻璃" /><br />
      <sub><b>个性化与液态玻璃</b></sub>
    </td>
  </tr>
</table>

<details>
<summary>展开查看更多页面截图（设备控制、消费统计、液态玻璃、图书馆检索与我的页）</summary>
<br />
<table>
  <tr>
    <td align="center" width="25%">
      <img src="docs/screenshots/22-spending-stats.png" width="200" alt="消费统计看板" /><br />
      <sub><b>消费统计看板</b></sub>
    </td>
    <td align="center" width="25%">
      <img src="docs/screenshots/24-home-glass-light.png" width="200" alt="液态玻璃首页" /><br />
      <sub><b>液态玻璃首页</b></sub>
    </td>
    <td align="center" width="25%">
      <img src="docs/screenshots/27-timetable-glass-dark.png" width="200" alt="深色液态玻璃课表" /><br />
      <sub><b>深色液态玻璃课表</b></sub>
    </td>
    <td align="center" width="25%">
      <img src="docs/screenshots/12-profile.png" width="200" alt="我的与多账号绑定" /><br />
      <sub><b>我的与多账号绑定</b></sub>
    </td>
  </tr>
  <tr>
    <td align="center" width="25%">
      <img src="docs/screenshots/07-shower-control.png" width="200" alt="洗澡控制" /><br />
      <sub><b>洗澡控制（云端/蓝牙）</b></sub>
    </td>
    <td align="center" width="25%">
      <img src="docs/screenshots/09-washer.png" width="200" alt="洗衣机控制" /><br />
      <sub><b>洗衣机控制</b></sub>
    </td>
    <td align="center" width="25%">
      <img src="docs/screenshots/16-hairdryer.png" width="200" alt="联网吹风机" /><br />
      <sub><b>联网吹风机</b></sub>
    </td>
    <td align="center" width="25%">
      <img src="docs/screenshots/14-wallet-recharge.png" width="200" alt="项目钱包充值" /><br />
      <sub><b>项目钱包充值</b></sub>
    </td>
  </tr>
  <tr>
    <td align="center" width="25%">
      <img src="docs/screenshots/21-alerts.png" width="200" alt="提醒与通知中心" /><br />
      <sub><b>提醒与通知中心</b></sub>
    </td>
    <td align="center" width="25%">
      <img src="docs/screenshots/32-library-search.png" width="200" alt="馆藏分页检索" /><br />
      <sub><b>馆藏分页检索</b></sub>
    </td>
    <td align="center" width="25%">
      <img src="docs/screenshots/33-library-book-detail.png" width="200" alt="图书详情与馆藏" /><br />
      <sub><b>图书详情与馆藏</b></sub>
    </td>
    <td align="center" width="25%">
      <img src="docs/screenshots/35-library-login.png" width="200" alt="图书馆原生登录" /><br />
      <sub><b>图书馆原生登录</b></sub>
    </td>
  </tr>
</table>
<p>可查看<a href="docs/screenshots/05b-home-life-status.png">首页设备状态示例</a>和<a href="docs/screenshots">其余测试截图</a>。</p>
</details>

---

## 核心功能

### 快速找到功能

点首页的「搜索校园功能」或「我的」右上角的「功能搜索」。留空可以分类浏览，也可以输入名称、别名、拼音全拼、首字母或常见问法。

- 「哪里有空教室」「自习室」和 `KJS` 都能找到空教室。「明天几点考试」与 `kao shi an pai` 都会优先展示考试安排。
- 「二课 综测」会按类别筛选。「眩光」「换个壁纸」「课表背景」能直接定位到相应的个性化设置栏。
- 打错「空教示」时，点选「你可能想找」下的空教室。键盘搜索键只打开匹配明确的站内功能，拼写建议、快递取件和在线更新均需手动点选。
- 课表常用栏保留我的课表、空教室和教师课表。通过搜索「校历」仍可查看学期日历，点教学周即可跳回对应的课表。

匹配在本机完成，不记录功能搜索历史。问句用于查找入口，具体时间、地点和设备状态仍由相应服务提供。进入需要绑定的服务时，应用会先引导登录。

### 液态玻璃

[首次启动](docs/screenshots/57-apple-home.png)默认使用[液态玻璃](docs/screenshots/56-default-glass.png)，采用自动渲染并开启悬浮底栏。升级会保留已保存的材质与参数。在「我的 → 外观与个性化 → 玻璃」可以调节效果，点「重置玻璃参数」可恢复默认值，保留配色、背景和课表设置。

支持自选照片或内置主题背景。顶部预览可以试按，滑块松手后保存。可调整折射度、边缘宽度、眩光、光源角度、镜面高光、色散、触摸高光、卡片底色和圆角，也可以单独关闭底栏玻璃。

| 模式 | 视觉效果与耗电控制 |
| --- | --- |
| 自动 | 默认开启背景折射，在低内存设备上改用轻量模式。 |
| 精细 | Android 13 及以上支持硬件着色器时，可进一步调整边缘色散。 |
| 轻量 | 保留静态光泽，停用折射、色散与触摸高光。 |

搜索框、顶部操作和底栏使用较明显的边缘折射，内容卡片与课程块使用更柔和的底色。切换标签时，选中背景会滑向新的图标和文字。在支持硬件绘制的 Android 12 及以上设备上，滚动内容的颜色也会透过悬浮底栏。

系统省电时自动使用轻量模式，退出省电后恢复选择。Android 10 至 12 使用网格折射，Android 8 至 9 使用轻量效果。详见[渲染路径与验证方法](docs/GLASS_AND_DEVICES.md)。

### 校园生活设备

- 联网设备第一次查询无法确认时，最多自动重试两次。仍不明确时显示「状态待确认」，可以手动刷新。只重查状态，不自动重发启动、开阀或支付请求。
- 洗澡和饮水会核对设备编号、订单号和归属。洗衣机会核对当前账号和设备最近订单。首页、生活页及洗衣详情在前台时每分钟复查洗衣机。
- 吹风机返回「稍后查询」且使用中接口无单时，继续核对设备最近订单。确认启动前会再查一次。
- 联网吹风机被他人使用时，首页和生活页会显示预计剩余分钟数，进入吹风详情可查看秒级倒计时。服务端未提供可信时间时只显示占用状态，倒计时归零后需要刷新确认。不会为他人的订单启动个人提醒。

[首页倒计时](docs/screenshots/51-dryer-home.png) · [生活页倒计时](docs/screenshots/52-dryer-life.png) · [吹风详情](docs/screenshots/53-dryer-occupied.png) · [洗衣机待确认](docs/screenshots/54-washer-unknown.png)

### 服务一览

| 模块 | 主要能力 |
| --- | --- |
| **首页校园生活** | 洗澡、喝水、洗衣、吹风与「生活」页共用设备状态。进入页面、返回前台或下拉时刷新，区分空闲、他人使用中、本人使用中、离线和状态待确认。同类设备分别显示，蓝牙直连设备不在后台自动连接。 |
| **趣智校园（生活设备）** | 密码/短信登录；双项目钱包余额并排展示与跨项目近三月账单汇总；**洗澡与喝水/洗衣/吹风等不同项目设备可同时绑定并分别按归属项目会话控制，绑定或切换查看不会让其他项目设备变成待绑定**；竖屏扫码与附近蓝牙绑定（扫描结束后按 RSSI 信号强度从高到低排序，强/中/弱按 LinYu `≥-70 / -71~-85 / ≤-86 dBm` 分绿黄红，优先显示已绑定备注或服务端设备名称中的位置）；洗衣机/吹风机进入页面后自动读取状态与套餐，刷新状态与读取套餐不会互相丢弃；生活页在设备刷新成功后同步显示“空闲/使用中/运行中”状态；洗澡（云端/蓝牙直连）、直饮水、洗衣机、联网吹风机远程控制，点击结束立即执行、不再二次弹窗确认；**项目钱包充值时只打开所选项目充值页并使用其独立会话，不切换当前项目、不弹“已切换到项目”**；支持设备自定义备注名与置顶；支持服务端下发的项目钱包充值。 |
| **智慧校园一卡通** | 独立账号登录（默认密码为身份证后六位，**密码永不落盘**）；查询大钱包/补助/促销钱包与近 7/30/90 天账单（自动排除划转至洗浴钱包的「用水支出」，避免与趣智洗浴重复统计）；支持支付宝直拉支付与微信扫码支付助手（自动存图并直开微信扫一扫），到账仅以服务器最新余额为准。 |
| **喜鹊儿课表与教务** | 支持学校搜索、自动定位当前学期与本周、自动续期与接口缓存更新；**内置本校分教学楼作息表（A楼 / DEHK楼 / BCFGQ楼 / 康养与实验实训楼，晚间 9–12 节统一），自动识别楼栋并将精准上课时间显示在课表卡片内部、教室统一为 `A000`/`D02` 紧凑格式**，支持单课自定义地点与上下课时间；集成**实时按教学楼/12节次空教室矩阵**、**全校教师课表与蹭课检索**，以及**学业成绩、考试安排、校历与培养方案**查询；**考试安排支持本地自定义**：可按喜鹊儿账号新增、编辑、删除个人考试（课程、时间、地点、座位号、考试形式），与官方排考并列展示且不影响学校数据；**学生评教**支持官方评教任务列表、待评/已评筛选、课程教师分组、问卷分组与单选题逐题作答，提供“一键预填全部为「好」”快捷方式（仅修改本机问卷答案，必须由用户检查、可逐题修改并在二次确认后手动提交）；课表、教师课表、空教室、校历、成绩、考试与培养方案均支持本地离线缓存兜底。 |
| **第二课堂（win.9xueqi.com）** | 独立账号登录；支持总成绩（精确至小数点后三位）、分类/学期学分明细与排名、活动广场（浏览/报名/取消）、组织广场、学分认定、公告/FAQ/消息；支持**综合测评与普通奖项在线申报、阿里云 OSS 证明材料直传、审批流查看、修改/撤销/删除管理**（必填项红星标注，写操作二次确认）。 |
| **图书馆（WebVPN + OPAC）** | 应用内原生登录学校 WebVPN 与 OPAC，自动识别首次登录强制改密（`code=2040`）；支持当前借阅、在线续借、**每月借阅目标进度（默认 12 本，显示还差 XX 本未借，支持自定义目标与「含当前已借未还」统计口径开关，续借严格只计 1 次；与历史月份筛选统一按借阅月份归月，上月借阅本月归还的书不会计入本月目标）**；借阅历史自动多页拉取、合并续借拆行、置顶标明「未还」并支持按月份胶囊与关键词筛选；**服务端按页馆藏检索（分页、跳页、聚焦悬浮搜索历史框、批量检测本页在馆与仅看在馆可借筛选）**及图书详情。 |
| **智慧校园（宿舍外出报备）** | 在「我的 → 账号与绑定」中统一绑定 `智慧校园(宿舍外出报备、换识别人脸)`（`sskq.ahzhuke.cn`，RSA-2048 登录 + 图形验证码 + Keystore 加密续期）；低频收纳至设置页「校园工具与统计」，支持动态读取本校全部启用报备类型、快捷时间与日期选择器、二次确认提交、历史记录分页查看、销假、刷新门禁通行权限及离线缓存兜底，并预留换识别人脸（`rlcj.ahzhuke.cn`）共用入口。 |
| **在线更新与离线缓存** | 内置**蒲公英优先、失败自动切换 GitHub Releases 备用源**的在线更新（自动检查 + 设置手动检查、忽略版本、GitHub 源支持应用内下载校验并调起系统安装）；余额、多周课表、图书馆借阅及消费账单快照均自动写入本地只读离线缓存，配合桌面小组件与系统快捷方式。 |
| **本地提醒与实时倒计时** | 课前提醒支持多次提醒、分楼栋作息及跨周预排。本人设备有明确截止时间且开启提醒时，共用一个临时前台服务，划掉最近任务后可继续倒计时，最后一台到期后自动停止。系统闹钟负责结束提醒，重启后恢复尚未到期的排期。洗澡和喝水按订单保留结算通知，金额延迟时自动补查。另支持一卡通低余额、图书到期提醒和一键测试。提醒送达受系统通知授权、精确闹钟权限和省电策略影响。 |
| **本地配置备份** | 仅导出当前喜鹊儿账号的分学期教室和时间设置。未登录导入时单独暂存，可在登录前重新导出，登录目标账号后需再次导入。增量合并保留本机可用的背景图，图书检索历史只留在本机。 |
| **消费统计与个性化** | 双源消费趋势/分类占比/月度预算看板；7 套主题色 + Android 12+ 壁纸取色；自定义背景照片、模糊/遮罩强度与液态玻璃卡片，支持快递取件快捷跳转（淘宝/拼多多/京东身份码）与方向感知平滑标签页切换。 |

---

## 安全与隐私

- **硬件加密凭据**：账号会话、加密凭据与蓝牙活跃会话统一存于 `slu_secure_store`，由 Android Keystore AES-GCM 保护，`allowBackup=false`。
- **余额严格隔离**：校园一卡通（`ykt.slu.edu.cn`）与趣智项目钱包（洗浴 / 洗衣饮水吹风）账号、余额、账单和充值入口完全独立，绝不在本地虚增余额或伪造转账。
- **最小化存储**：一卡通登录密码不保存；离线缓存仅存只读展示快照（离线借阅自动禁用续借），退出对应账号即刻清空。
- **网络安全边界**：除学校一卡通前端固定使用 `http://ykt.slu.edu.cn:8123`（仅对该单域名放行明文）外，其余全部接口强制 HTTPS；支付 WebView 限制官方支付域名白名单。

---

## 快速开始

环境要求：**JDK 17+**（已用 JDK 21 验证）、**Android SDK Platform 37**（`compileSdk = 37`）。

```powershell
# Windows PowerShell
$env:JAVA_HOME = "C:\Program Files\Java\jdk-21"
$env:ANDROID_HOME = "$env:LOCALAPPDATA\Android\Sdk"

.\gradlew.bat :app:assembleDebug
.\gradlew.bat :app:testDebugUnitTest
```

```bash
# macOS / Linux
export JAVA_HOME=/path/to/jdk-21
export ANDROID_HOME=/path/to/Android/Sdk

sh ./gradlew :app:assembleDebug :app:testDebugUnitTest
```

- Debug APK：`app/build/outputs/apk/debug/app-debug.apk`
- Release APK：`app/build/outputs/apk/release/app-release.apk`（非 debuggable、复用 debug 签名，可直接覆盖安装）
- 自动化测试覆盖协议、设备状态与订单、通知调度、多账号备份、教务、图书馆、宿舍报备、第二课堂、在线更新和 Robolectric 界面渲染。详见[设备状态和界面说明](docs/GLASS_AND_DEVICES.md)及[真机性能复测指南](tools/performance/README.md)。

---

## 已知限制

- 蓝牙直连热水器与联网吹风机均依据公开资料与协议单测实现，不同楼栋机型请以实机测试为准；蓝牙直连吹风机与独立烘干机暂不支持。
- 快递快捷跳转依赖第三方 App 内部深链，若目标 App 更新导致失效将自动回落至应用主界面或网页打开。

## 协议参考与致谢

协议字段核对参考了以下开源项目与公开资料（本客户端为独立 Kotlin 实现）：

- [yehu-imei/linyu](https://github.com/yehu-imei/linyu) / [Ranxian/muguang](https://github.com/Ranxian/muguang) / [Solbrilo/quzhi-campus-third-party](https://github.com/Solbrilo/quzhi-campus-third-party) — 趣智校园接口、充值与蓝牙水表协议参考
- [shutdown-awa/XiQueEr2ICS](https://github.com/shutdown-awa/XiQueEr2ICS) / [Sakana07X/kingosoft-api-notes](https://github.com/Sakana07X/kingosoft-api-notes) — 喜鹊儿网关签名与课表解析参考
- [chuhe0719/QuickJump](https://github.com/chuhe0719/QuickJump) — 快递取件快捷深链与回退思路参考

## 开源协议

本项目基于 [GNU 通用公共许可证第 3 版（GPL-3.0）](LICENSE) 开源。

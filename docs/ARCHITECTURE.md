# SLU 校园通（在线版 1.0.1）· 架构与协议说明

本文记录当前在线版的实际实现：模块划分、趣智校园与喜鹊儿协议、控制状态机、凭据存储、安全边界、测试与维护入口。

## 1. 范围

### 1.1 本版本实现

- 趣智校园：密码/短信登录、账号与多项目余额合并展示、近三个月账单、严格格式的竖屏扫码绑定与附近 BLE 设备发现、云端洗澡/饮水控制、洗衣机模式与启动/状态、**云端联网吹风机套餐/启动/结束结算**、洗澡热水器蓝牙直连（帧协议、费率包、消费上传、写回与异常上报）。
- 智慧校园一卡通（`ykt.slu.edu.cn`，**2.8.0 抓包接入**）：独立一卡通账号登录、大钱包/补助钱包/促销钱包真实余额、学校下发的 H5 充值通道、按分创建充值订单、内置官方支付页及二维码保存/打开微信支付宝助手、返回前台重新查询余额确认到账。
- 一卡通账单与统计（2.9.0）：`/api/user/tradeinfolist` 近一周/近一月/近三月消费与充值记录、支出/充值收入汇总、方式标签；充值到账后自动重载。
- 本地提醒（2.9.0；桌面小组件已在 2.9.1 按用户要求移除）：上课前本地通知、洗衣/吹风预计结束提醒、一卡通低余额（每天最多一次）提醒。
- 趣智项目钱包：`/account/wallet` 多项目余额、服务端充值渠道/套餐与项目钱包充值（与一卡通相互独立；旧版 `/settlement/campus/*` 代理一卡通入口仍不启用）。
- 喜鹊儿：学校搜索、登录、学期列表、作息时间、按周课表同步、当前周计算、学期/周次切换、课程详情、令牌过期自动重登。
- 2.10.0（P1–P6）：明日早课预告（含周日静默预取下一周）、设备自定义备注与置顶、消费统计看板（双源聚合/预算/Canvas 图表）、7 套主题色与 Android 12+ Material You 动态取色、背景照片+模糊+液态玻璃个性化、课表外观自定义（独立背景/网格与日列表/5 天模式等）。
- 通用：首页、生活页、课表、校园一卡通页、我的、外观与个性化、消费统计、深色模式、Keystore 加密凭据与蓝牙会话存储。

### 1.2 本版本不做

- 学分 / 成绩查询。
- 微信支付及其他学校未开通的充值通道。
- 一卡通余额转入生活/趣智项目钱包（两个系统的接口均未提供该能力，本版本不做假转账，只如实隔离两套余额并分别标注）。
- 蓝牙饮水机、蓝牙洗衣机、蓝牙吹风机控制（仅洗澡热水器支持蓝牙直连；吹风机整体不支持）。
- 系统推送通知、桌面小组件。

## 2. 模块结构

```text
ui (Compose)
  CampusApp / MainScaffold / DetailHost / Navigation
  CampusViewModel (StateFlow<CampusUiState>) ── 调用 ──▶ QzxyRemote / XqeRemote / YktRemote
  CampusViewModel ──▶ BleClient (Android BLE)
  screens: Home / Life / LifeDevice / Washer / Timetable / Bills / CampusCard /
           Ykt（含内置支付 WebView / 一卡通账单）/ Alerts / BindQzxy / BindXiqueer / AddDevice / Profile
                       │
                       ▼
online
  QzxyApi (QzxyRemote)          QzxyController
  QzxyRechargeProtocol          ble: BleFrame / BleSigner / BleShowerController
  BleClient(接口) ← AndroidBleClient / BleScanner
  XiqueerApi (XqeRemote)        XiqueerCrypto
  YktApi (YktRemote)            YktProtocol（余额/通道/金额/支付校验/账单解析）
  widget/                       ReminderScheduler / Receivers / Notifications / DeviceLiveStatusService（系统闹钟提醒、设备运行期动态通知与后台结算）
  OnlineStore ──▶ CredentialVault (Android Keystore AES-GCM)
  Http (OkHttp)  JsonExt  各协议数据模型与纯解析函数
                       │
                       ▼
          https://v3-api.china-qzxy.cn
          https://api.xiqueer.com/manager/wap/wapController.jsp
          http://ykt.slu.edu.cn:8123（仅此域名允许明文 HTTP）
          Android WebView（学校统一支付平台/安徽农金云缴费） / Android BLE GATT / 支付宝 SDK
```

设计要点：

1. **UI 不直接发网络请求**：交互式异步操作由 `CampusViewModel` 发起并写回单一 `CampusUiState`；闹钟唤醒后的自动用水结算查询统一走 `QzxyBackgroundSettlements` 注入式网关，复用同一 `QzxyRemote` 与加密会话，不直接构造网络客户端，也不写 UI 状态。
2. **远端接口可替换**：`QzxyRemote` 与 `XqeRemote` 是接口，ViewModel 测试用假实现注入，无需网络。
3. **协议解析与界面解耦**：`QzxyModels.kt`、`XiqueerModels.kt` 中提供纯解析函数（如 `parseQzxyDevice`、`parseXqeWeek`、`parseSections`、`parseXqePeriods`）。
4. **写操作先确认再复核**：`QzxyController` 封装“下发指令 → 轮询确认 → 状态复核 → 结算核对”，不把 HTTP 200 当作成功。
5. **蓝牙传输可替换**：`BleClient` 接口把 Android GATT 回调封装成挂起函数；`BleShowerController` 只依赖该接口和 `QzxyRemote`，可用假 BLE 客户端做纯 JVM 单测。
6. **支付只信服务端**：趣智项目钱包只展示服务端下发的通道与套餐，支付宝 orderInfo 交官方 SDK；智慧校园一卡通只展示 `/api/payChannel/getChannelListByChannelName` 下发的通道，下单返回的官方支付地址在受限 WebView 中打开。两套充值均不改本地余额：项目钱包重新请求钱包/账单，一卡通重新请求 `/api/user/querycardinfo`，只有大钱包余额增加才确认到账，不自动重复下单。

## 3. 趣智校园协议

### 3.1 基础约定

| 项 | 值 |
| --- | --- |
| Base URL | `https://v3-api.china-qzxy.cn` |
| 客户端版本上报 | `version=6.5.29` |
| 密码处理 | `MD5(UTF-8 密码)` 后取最后 10 位并转大写 |
| 短信 `secret` | `MD5(手机号前 3 位 + 后 4 位 + "klcx")` |
| 鉴权字段 | `loginCode,userId,accountId,projectId,telephone,telPhone,phoneSystem=android,version=6.5.29` |
| 请求头 | `Config-Project: <projectId>`、`Config-Keys: module_list,...`（登录/项目信息接口也按实现附带） |
| 成功判据 | 必须读取响应 JSON 的 `success` / `errorCode`；HTTP 200 也可能是业务失败 |

### 3.1.1 生活账户余额口径（`/account/wallet`）

趣智校园的「钱包余额」是用于洗澡、喝水、洗衣的生活账户，与校园一卡通余额是两个独立账户。解析规则（`parseQzxyWallet`）：

1. 总余额优先取 `money` 或 `balance`（元，字符串如 `"12.900"` 或数字）。
2. 基本账户余额：优先取 `accountRealMoneyStr / accountMoneyStr / balanceMoneyStr / realMoneyStr / basicMoneyStr`（元字符串）；没有再取数值 `accountRealMoney / accountMoney`。
3. 赠送账户余额：优先取 `accountGivenMoneyStr / givenMoneyStr / accountGivenStr`（元字符串）；没有再取数值 `accountGivenMoney / givenMoney`。
4. 数值分项 `accountRealMoney` / `accountGivenMoney` 按官方口径是**厘**（1 元 = 1000），显示前 ÷1000（例如 `12340 → ¥12.34`，`560 → ¥0.56`）；如果 `money` 存在且数值分项之和直接等于总余额（旧样例/测试里把元放进数值字段），则按元处理，避免把正确总额缩小 1000 倍。
5. 总分项缺失时 `basicMoney/givenMoney` 为空，界面显示 `—`，不编造 0 或拿一卡通余额填充；缺少总分项时用基本+赠送作为总余额。

### 3.2 使用的端点

| 方法 | 路径 | 用途 |
| --- | --- | --- |
| POST | `/user/login` | 手机号 + 密码登录 |
| GET | `/user/verification/code/get` | 发送短信验证码（`typeId=3&platform=1&secret=...`） |
| POST | `/user/registerAndLogin` | 短信验证码登录/自动注册（`type=5`） |
| GET | `/account/wallet` | 趣智项目钱包余额（当前项目内洗澡/喝水/洗衣/吹风）：总余额 `money`；基本/赠送分项按字符串元或数值厘解析，见 3.1.1；查询其他项目时使用其项目上下文 |
| GET | `/account/info` | 姓名、学号、手机号 |
| GET | `/project/info/triple` | 学校名 `projectName` |
| GET | `/project/group/list/v2` | 当前账号可访问的全部项目（`projectId/projectName/projectDescript/groupId`） |
| GET | `/user/info?projectId=<目标>` | 切换项目，必须使用目标项目上下文请求并采用响应中的新账号字段 |
| GET | `/order/query/account/bill/list` | 月度账单（`month=yyyy-MM&billRequestType=2`） |
| GET | `/device/info/mac` | 通过 12 位设备 MAC 查询设备（`isNew=1`） |
| POST | `/order/tcpDevice/query/rateOrder/using` | 查询设备进行中订单；`errorCode=307` 表示占用 |
| POST | `/order/tcpDevice/downRate/rateOrder` | 开阀（`xfModel=0&snCode=...`） |
| POST | `/order/tcpDevice/query/downRateResult` | 轮询开阀结果，成功后返回 `orderNo`；`errorCode=1` 视为未就绪 |
| POST | `/order/tcpDevice/closeOrder` | 关阀（`snCode&orderNo`）；`307` 或“已在”视为已受理，仍需复核 |
| POST | `/order/consumeOrder/result/query` | 查询订单消费结果；`consumeMoney` 单位是**厘**（÷1000 = 元） |
| GET | `/device/mode/list` | 洗衣机模式（`smallTypeId`）；**吹风机套餐（`smallTypeId&deviceId`）**，解析 `modeId/modeName/modeMoneyYuan/modeTimeQuantity/modeTimeMinute` |
| POST | `/order/tcpDevice/downRate/modeOrder` | 启动洗衣机或联网吹风机（`snCode&xfModel=modeId`；洗衣机另外带 `isHaier`） |
| POST | `/order/tcpDevice/washer/status` | 洗衣机当前账号订单状态 |
| GET | `/order/query/lastOrder/byMac` | 设备视角最近订单（用于展示他人正在使用） |
| GET | `/settlement/campus/userInfo` | 一卡通真实余额、姓名、学号、`signStatus` |
| GET | `/settlement/recharge/pay/mode` | 学校开通的充值通道 `payWay` 与 `noSaveMessage` |
| GET | `/settlement/recharge/package/list` | 充值套餐（`typeId, amount, givenMoney`） |
| POST | `/settlement/campus/jump/address` | 校园卡充值下单（`payWay=36`），返回 `campusRechargeUrl` |
| POST | `/settlement/alipay/recharge/balance` | 支付宝支付方式的一卡通充值下单（`payWay=2`），`data` 为 orderInfo 字符串 |
| POST | `/settlement/juhe/recharge/balance` | 聚合收银台支付方式的一卡通充值下单（`payWay=26`），返回 `cashierUrl` |
| POST | `/order/downRate/bluetooth/rateOrder` | 蓝牙表：签名后下付费率包 `downData`、`consumeDate`、`orderNo` |
| POST | `/order/upload/bluetooth/data` | 蓝牙表：上传 `xfData` 消费数据，返回 `clData`、`upMoney` |
| POST | `/order/upload/bluetooth/fail` | 蓝牙表：关阀/结算失败时上报 `consumeDate` 释放预扣 |

### 3.3 设备分类

`QzxyDeviceInfo.category` 的规则（实现于 `online/QzxyModels.kt`）：

- 洗衣机：`bigTypeId == 6` 或名称包含“洗衣机/洗烘”。
- 直饮水机：`bigTypeId == 5`、`bigTypeName` 含“饮”，或名称包含“饮水/直饮/开水机/开水器/冷水”。
- 吹风机：`bigTypeId == 7` 或名称包含“吹风/烘手”→ `LifeCategory.HAIR_DRYER`，支持云端联网吹风机；`isBle == true` 的蓝牙直连吹风机在绑定与操作前拒绝并提示官方 App。
- 其余水控设备按洗澡热水器处理。
- `needsBluetoothControl = isBle == true`：页面禁用云端开阀并提示使用官方 App。
- `belongsToProject(session.projectId)` 为 false 时拒绝绑定/控制，避免用错项目账户。

设备二维码解析（`DeviceCode.kt`）：支持 `KLCXKJ-Water,M,AABBCCDDEEFF`、`AA:BB:CC:DD:EE:FF`、`aa-bb-cc-dd-ee-ff`、带 URL 参数的二维码或文本中提取 12 位十六进制地址；输出统一为 12 位大写无冒号格式。

### 3.4 洗澡 / 喝水控制状态机

```text
进入设备页
  └─ refreshLifeUsage: POST queryUsing
       ├─ data=null                         → Idle（空闲）
       ├─ orderNo 非空且 isOwner=true        → Mine（使用中）
       └─ 其他 / errorCode=307               → Occupied（他人使用中或归属待确认）

Idle 下点击开始（二次确认）
  ├─ VM 先再次 queryUsing：若有订单 → 不重复开阀，更新为 Mine/Occupied
  ├─ POST downRate
  ├─ 最多 6 次轮询 downRateResult（800ms 间隔）；errorCode=1 视为未就绪
  ├─ 若仍无结果：fallback 到 queryUsing，只有 isOwner=true 且有 orderNo 才接受
  └─ 仍无法确认 → 报错并保留 Idle，不自动重复开阀

Mine 下点击结束（立即执行，无二次确认弹窗）
  ├─ POST closeOrder（307/“已在”视为受理）
  ├─ 最多 9 次 queryUsing（1000ms 间隔）：
  │     only 当无订单或订单号已变化 → closedConfirmed=true
  │     网络错误不改变原状态，继续下一轮
  ├─ closedConfirmed=false → 保留 Mine 并提示刷新/重试，不显示“已结束”
  └─ closedConfirmed=true → QzxySettlement 轮询 consumeOrder/result/query（缺失 consumeMoney 不当作 ¥0.00）
        consumeMoney(厘)/1000 且 amountConfirmed=true → 元，发「洗澡/喝水已结束 · 本次消费 ¥x.xx」系统通知，并提示本次消费；随后后台刷新余额与账单
        结算延迟 → 应用内最多约 50 秒补查；自动关停经 `QzxyBackgroundSettlements` 查询并每 12 秒重试，约 8 次仍无结果才发「金额待同步」通知
```

界面上的用时倒计时以本 App 开阀成功时间为起点；从其他入口开启的订单不伪造用时。自动关停倒计时仅当服务端返回 `autoDisConTime` 时显示，否则显示“以设备为准”。

### 3.5 洗衣机流程

```text
进入洗衣页
  └─ refreshWasher: POST washer/status
       ├─ 同时查询 lastOrder/byMac 获取设备视角订单归属
       ├─ 状态 isOwner=true、订单号/账户归属本人 → 显示运行中（模式、状态、剩余时间）
       ├─ isOwner=false、订单/状态 accountId 非本账号或运行订单号不一致 → 他人使用中
       │         └─ 仅展示占用提示，不产生本人倒计时、预计结束提醒或进度通知
       └─ 其他 → 空闲

选择洗衣模式
  └─ GET device/mode/list?smallTypeId=...
       洗衣机模式号优先取 typeId（真正的下单编号），仅缺失时回退 modeId；
       （吹风机相反：优先 modeId，见 3.10）
       兼容字段：typeName/modeName、modeMoney/money（厘）、
       modeMoneyYuan、modeTimeQuantity/times（秒）、modeTimeMinute、positionId
       过滤 positionId != 0 的附加项，按取到的编号去重

确认启动
  └─ POST downRate/modeOrder {snCode, xfModel=typeId, isHaier}
       ├─ errorCode=307 且 data.isOwner=false → OccupiedByOthers，不轮询
       ├─ 成功或 307 且可能为本人订单 → 最多 5 次 query washer/status
       ├─ 查到 looksActive → Started(confirmed=true)
       └─ 请求成功但状态未确认 → Started(confirmed=false)，提示稍后刷新，不重复下单
```

洗衣机状态字段兼容：`timeIds/orderNo/liquidOrderNo`、`time/expireTimes`、`modelName/modeName/xfModelName`、`perMoney/preDeductMoney`、`accountId/userId`、`isOwner`。`WasherStatus.isRunning` 必须是本人订单；`isOtherRunning` 表示他人占用。剩余时间在 `refreshedAtMs` 之后由界面按秒递减，最低到 0 时显示“即将结束，请刷新”。

**2.6.1 误报「正在被他人使用」修复**：

- `parseWasherMode` 之前优先使用 `modeId`；v3 洗衣机模式列表中 `modeId` 可能是模板编号，下单真正需要的是 `typeId`。现在洗衣机 `washerModes` 使用 `preferTypeId=true`（typeId → 缺失才回退 modeId），吹风机保持 `preferModeId`。启动 `xfModel` 使用修正后的编号。
- `lastOrderByMac` 的历史记录若缺少 `liquidOrderStatus`，不再默认 0（0=运行中）而默认 1（非运行），避免旧单/未带状态的记录被误显示为他人使用中；只有显式 `liquidOrderStatus=0` 且有订单号才判为运行中。
- 但 `washer/status` 返回 `errorCode=307 / isOwner=false`（常见仅带 `expireTimes`，无 `orderNo/modeName`）时是设备被他人占用的权威信号；此时即使 `lastOrderByMac` 的 `liquidOrderStatus=null` 被保守解析为 1，控制器也会把该有效最近订单提升为运行中，使生活页/首页/详情显示“他人使用中/设备占用中”。该分支只产生占用提示，不产生本人剩余时间、预计结束闹钟或通知进度。
- `/device/info/mac` 常不返回 `projectId`（参考实现 DeviceInfo 无此字段），之前自动切换项目的条件依赖 `device.projectId`，导致当前在「洗浴」项目时扫码洗衣机仍用洗浴上下文调用 washer/status/modeOrder，服务端把订单当作非本人/他项目订单，表现为「设备正在被他人使用」但官方 App（洗衣饮水吹风项目上下文）正常。`submitDeviceCode` 现按设备分类选择可访问项目：洗衣机→名称/描述含「洗衣/洗烘」的项目、吹风机→「吹风/洗衣」、饮水→「饮水/直饮/开水/洗衣」、洗浴→「洗浴/洗澡/热水/淋浴」；在无活跃订单时静默切到该项目上下文后再绑定/进入洗衣页。

### 3.6 扫码 / 附近设备绑定

1. **二维码格式**：严格匹配 `KLCXKJ-Water,<类型>,<MAC>`（前缀不区分大小写；忽略 BOM/首尾空白；第二段非空；最后一段必须是 12 位十六进制）。类型字段不用于判断设备类型或通信通道，全部以 `/device/info/mac` 返回结果为准。
2. **附近 BLE 扫描**：`BleScanner` 使用 `BluetoothLeScanner`（8 秒超时），只接受广播名包含 `KLCXKJ-Water` 且地址合法的设备，展示 RSSI；点击设备后与扫码走同一个 `submitDeviceCode(mac, fromBle = true)`。
3. **地址换算**：安卓扫描得到的是空口广播地址，服务端台账可能保存的是清除首字节高两位的公开地址。`MacFormat.lookupVariants` 先查原始地址，未找到再查推导地址（小写无分隔）；蓝牙连接则相反，`connectAddressFor` 把台账 MAC 的首字节高两位置 1。原始地址永远优先，避免对正常学校多发请求。
4. **服务端校验**：必须返回 `snCode`（或 `deviceSnCode`）且当前分类受支持、设备项目属于登录账号项目；不完整响应不会用 MAC 猜设备码。吹风机（`bigTypeId=7`）等仍拒绝绑定。
5. **通信通道偏好**：`QzxyDeviceInfo.blePreference`（null=跟随服务端 `isBle`/`realMac`，true=蓝牙，false=云端）随设备加密保存。附近蓝牙扫描绑定会写入 `true`。设备页只对洗澡类别显示「云端控制 / 蓝牙直连」；蓝牙连接发现无 FF00 服务时自动写回 `false` 并触发云端刷新。

### 3.7 蓝牙直连洗澡热水器

**GATT 与帧**

- 服务 `0000FF00-0000-1000-8000-00805F9B34FB`，通知特征 `FF01`，写特征 `FF02`，CCCD `2902`；MTU 默认 23，按 20 字节分片写，每片等待 `onCharacteristicWrite` 回执并间隔 20ms。
- 二进制帧：`60 00 len+3 80 cmd data... crc 16`，`crc = (sum(data) + 0x80 + cmd) % 256`。线上帧为 `#` + 大写 HEX + `\n`。解析支持分片累积，按 `0x0A` 切帧，校验头/长度/尾/CRC。
- 命令：`0x23` 查状态（载荷 `00`）；`0x21` 写费率包；`0x22` 关阀（载荷 `00`，应答 `80` 或“已关”`81`）；`0x85` 采集消费数据（载荷 `00`，应答载荷 ≥42 字节且首字节 `0x80` 才允许上传）；`0x86` 写回清理包。
- **发送前清空残留帧**：设备可能主动推送上一笔 `0x22+0x85`；不清空会把旧消费数据误当本次应答。

**状态帧解析**（`BleStateParser`）

| 载荷长度 | protocolType | randomNumber | state | devType / a1 |
| --- | --- | --- | --- | --- |
| 28 字节（短布局） | 空串 | `p[21..22]` 4 位 HEX | `p[19]` | `p[23]` / `p[24]` |
| ≥31 字节（长布局） | `p[19]` 2 位 HEX | `p[24..27]` 8 位 HEX | `p[28]` | `p[29]` / `p[30]` |

`state`：0 空闲，1 使用中，3/6 已关阀但有未结算遗留记录（需要自动补结算），其他视为占用/未知。

**签名**（`KlcxkjSigner` + `BleSignBuilder`）

```
inner = md5(raw + "&key=" + loginCode)
signature = md5(inner + "&key=sign-kailu-855c74a88b8b494187c99b08b8c9a744")
```

`raw` 是按 key 升序拼接的 `key+value`，null 值整体跳过：

- 费率：`deviceId, randomNumber(小写), telephone, xfModel`
- 上传：`loginCode, telephone, xfData(小写)`
- 失败上报：`consumeDate, loginCode, telephone`

**费率接口字段**：`deviceId`, `macAddress`（优先 `realMac`，否则台账 `macAddress`）, `macType = %02x%02x(devType, a1)`, `bigTypeId`, `smallTypeId`, `protocolType`, `randomNumber`（小写）, `xfModel=0`, `signature` + 认证字段。服务端 `downData` 必须能 hex 解码且非空，否则不得写入设备。

**流程**

```text
refresh(连接设备页/刷新)
  连接 → 查状态
    ├─ 连接上但无 FF00/FF01/FF02 → NotBleDevice → VM 标记偏好=false 并切云端
    ├─ 无响应/连接失败 → Failed（保留已有 Mine 会话，不用错误状态覆盖）
    ├─ state=3/6 → collect → 上传 → 写回（补结算）→ 提示重新开阀
    ├─ state!=0 且存在同 snCode 的已保存会话 → InUse(恢复 Mine)
    ├─ state!=0 无会话 → OccupiedByOthers（断开连接）
    └─ state=0 → Idle（保留连接，方便立即开阀）

start(需用户二次确认)
  连接 → 查状态 → 空闲置必须
  → 用设备 randomNumber/protocolType 签名请求 rateOrder
  → 解码 downData → 0x21 写费率 → 0x80 应答则 Opened
       并保存 BleStoredSession(sn, 连接地址, protocolType, randomNumber, consumeDate, orderNo, startedAtMs)
     ├─ 写入未被确认 → Unconfirmed：仍保存暂定会话（若阀其实打开，刷新后可恢复/关闭），绝不自动重试
     ├─ state=3/6 且补结算成功 → Recovered，提示重新点击开阀
     ├─ state 非 0 且有同设备已存会话 → Resumed，沿用 startedAtMs
     └─ 无蓝牙服务 → NotBleDevice，切回云端

stop(需用户二次确认)
  连接（必要时重连已保存地址）→ 0x22 关阀
    ├─ 未确认 → 上报 `/order/upload/bluetooth/fail`，保留会话与 Mine 状态
    └─ 确认 → 断开重连 → 查状态 → 0x85 采集 → 校验载荷 → 上传
          → 取 clData 做 AES-128-ECB 解密（key 20210118klcx@002）写入 0x86
          ├─ 上传成功 → Completed：清会话、Idle、后台同步余额/账单
          └─ 重连/采集/上传失败 → 上报失败订单，返回 PartialSettlement：已关阀但结算未完成，清会话并提示下次刷新自动结清
```

注意：`state=3/6` 的自动补结算只需要当前状态帧的 `randomNumber/protocolType`；AES 解密采用 BouncyCastle 轻量 API，便于 JVM 单测。写回失败不会推翻服务端已记账的结果，但设备可能再次处于待结算状态，下次连接会继续尝试。

### 3.8 项目钱包充值（趣智）与旧版一卡通代理（界面不启用）

> **2.4.3 / 2.8.0 状态**：趣智旧版 `/settlement/campus/*` 的一卡通代理入口与接口仍不在界面暴露；项目钱包充值保持原样——生活页 `ProjectBalancesCard` 每个项目下方的「充值」调用 `rechargeProject(project)`（必要时后台切到该项目上下文）→ 打开 `CampusCardScreen`（标题「钱包充值」，`DetailRoute.CampusCard`），只充当前趣智项目钱包（`/account/wallet`），不展示趣智旧版一卡通余额。`CampusCardEntry` 不在任何界面使用；`syncQzxyData` 保留的 `campusCardInfo` 不在界面展示。**2.8.0 新增的「校园一卡通」是另一套独立系统**（`ykt.slu.edu.cn`，`DetailRoute.Ykt`，见 3.12），只充学校一卡通大钱包，与 `CampusCardScreen` 的项目钱包无关，也不能互相转账。不要将两者入口或余额混用。

**账户隔离**：`/account/wallet` 是趣智项目钱包（当前项目内的洗澡/喝水/洗衣/吹风扣款，按 `projectId` 独立）；`/settlement/campus/userInfo` 是当前项目的校园一卡通账户。两者相互独立：一卡通充值只增加当前项目的一卡通余额，**不会自动进入项目钱包**。按学校规则，一卡通余额需要先转入项目钱包，或开通一卡通免密代扣后才可用于生活消费。公开协议资料没有提供「一卡通 → 项目钱包」的转入端点，本应用不做假转账、不把一卡通余额计入项目钱包，也不拿一卡通余额充抵生活消费。经确认「洗衣饮水吹风」项目只开通支付宝充值，本版本**不显示「从一卡通充值」入口**，保留服务端下发的渠道现状。

**一卡通余额**：`GET /settlement/campus/userInfo`（认证参数同时带 `telephone` 与 `telPhone`）。`data` 可能为 null；有效时解析 `studentNumber/studentName/amount(string)/signStatus`（1=已签约免密）。`amount` 缺失时不回退成本地估算，只显示未知。该结果随趣智同步一起刷新，也可以在校园一卡通页点击刷新。

**充值通道**：`GET /settlement/recharge/pay/mode` 返回 `data.payWay`（字符串/数字数组）与可选 `noSaveMessage`。支持并展示：

| payWay | 应用内名称 | 下单接口 | 结果处理 |
| --- | --- | --- | --- |
| 36 | 校园卡 | `POST /settlement/campus/jump/address` | 取 `campusRechargeUrl` 等 URL，打开系统浏览器 |
| 2 | 支付宝 | `POST /settlement/alipay/recharge/balance` | `data` 为 orderInfo，校验含 `sign=` 且非 http，交给 `PayTask.payV2` |
| 26 | 聚合收银台 | `POST /settlement/juhe/recharge/balance` | 取 `cashierUrl` 等 URL，打开系统浏览器 |

通道顺序固定为校园卡 → 支付宝 → 聚合，学校没有开通校园卡时默认选择下一个可用通道。页面只渲染 `/settlement/recharge/pay/mode` 实际返回的渠道：**洗衣饮水吹风项目只有支付宝（`payWay=2`）**，因此只显示支付宝；洗浴等其他项目按各自服务端返回显示。页面标题「钱包充值」、确认弹窗「确认钱包充值」，充值对象为 `QzxyRechargeUiState.targetProjectId` 指定的项目（`rechargeProject(project)` 打开时设置，`openCampusCard` 默认当前活动项目）；`loadRechargeOptions/submitRecharge` 通过 `sessionForProject(targetProjectId)` 使用目标项目的独立会话，不切换活动钱包项目、不弹「已切换到项目」，到账后刷新目标项目钱包 summary。不再以校园一卡通为充值对象。页面不提供自定义金额输入，也不添加任何未抓包的「从一卡通充值」方式。

**套餐与金额**：`GET /settlement/recharge/package/list` 返回 `typeId, amount, givenMoney`；金额做 `0.01..10000`、最多两位小数规范化（`10.0 → 10`），不合法套餐丢弃。

**下单签名**：仅 4 个字段参与（key 升序、无分隔拼接、null 跳过），追加固定后缀后 MD5 小写：

```
raw = loginCode + payWay + rechargeMoney + telPhone 的 key+value 升序串 + "sign-kailu="
signature = md5_hex(raw)
```

请求体 = `payWay, rechargeMoney, signature, telephone, telPhone` + 认证字段（`loginCode,userId,accountId,projectId,phoneSystem,version`）。`telephone`/`telPhone` 双字段必须同时存在。

**支付与到账**

- 订单信息只保存在 ViewModel 内存；`paymentRequestSeq` + `activePaymentRequestId` 防止重复消费。
- 支付宝：通过当前 Activity 的 `lifecycleScope` 在 IO 线程调用 `PayTask.payV2(orderInfo, true)`，用 `resultStatus` 映射 `QzxyAlipayResult`；即使返回 9000 也不记本地余额，统一重新请求当前项目钱包余额、生活账户余额与账单。
- 浏览器：`Intent.ACTION_VIEW` 打开 URL，返回后界面显示「我已完成支付，刷新余额」，由用户触发 `refreshAfterRecharge()`；若无法打开页面则恢复空闲并报错，不重复下单。
- 所有错误（服务端原话、订单无效、缺少通道、页面/支付宝无法打开）都保留在页面就地显示；会话失效走统一 `expireQzxySession()`。

**界面口径（2.4.3 起）**：

- 「生活」页顶部渐变卡片 `ProjectBalancesCard` 左右两栏分别显示「洗衣饮水」与「洗浴」两个项目钱包的总余额与基本/赠送分项，每栏下方有「充值」按钮调用 `rechargeProject(project)`；首页余额条也并排显示这两个金额；**不显示项目切换行或项目选择面板，也不显示校园一卡通入口**。
- `CampusCardScreen` 仅作为**项目钱包充值**页（标题「钱包充值」），显示所选充值项目的钱包余额（`projectWallets[targetProjectId]`）、服务端下发的渠道与套餐、确认弹窗「确认钱包充值」，不再展示一卡通余额或调用 `refreshCampusCardIfNeeded()`；`CampusCardEntry` 不在任何界面使用；`rechargeProject` 在 `ProjectBalancesCard` 的充值按钮中可达，现在只设置充值目标并打开页面，绝不调用 `switchProject`。

### 3.9 多项目（同一账号的独立服务项目）

部分学校把同一账号的业务拆成多个项目，例如「安徽三联学院洗浴」和「安徽三联学院洗衣饮水吹风」分别有独立的钱包余额、账单、一卡通余额与设备。客户端不得根据项目名称硬编码分类，必须以服务端项目列表为准。

1. **项目列表**：登录后调用 `GET /project/group/list/v2`（当前会话上下文），解析 `data` 数组为 `QzxyProject(projectId, projectName, description, groupId)`，过滤 `projectId` 为空或 `0` 的项并去重。列表缓存到加密存储，UI 在「生活」页 `ProjectBalancesCard` 中把「洗衣饮水」放左侧、「洗浴」放右侧并排显示各自余额（首页以同样顺序并排显示两个金额）；多出的项目按服务端顺序追加到下方行。
2. **切换项目与余额合并读取**：`GET /user/info?projectId=<target>`，请求使用 `session.copy(projectId = target)`：查询参数和表单认证字段中的 `projectId` 以及 `Config-Project` 请求头都必须是目标项目 ID，其余 `loginCode/userId/accountId/telephone` 沿用当前会话。切换项目时采用响应中的新 `loginCode/accountId/userId/telephone/name/projectId/projectName`；`accountId` 在不同项目间可能不同。`loadProjectWalletSummaries` 使用缓存的各项目会话上下文（缺失时用 `/user/info` 获取并缓存到 `projectSessions`，不改变当前会话）分别调用 `/account/wallet`，将结果写入 `QzxyUiState.projectWallets: Map<projectId, ProjectWalletSummary>`；当前项目用 `qzxy.wallet`，后台项目返回只更新 summaries 且只有当 `old.session.projectId == projectId` 时才写 `wallet`，避免覆盖当前项目。失败只标记该项目错误，不因次要项目失败注销登录。
3. **切换前置条件**：`switchQzxyProject` 在以下情况拒绝切换并提示用户：任何 `Mine` 用水订单、已保存的 BLE 活跃会话、洗衣机运行中、吹风机订单活跃 (`hairdryer.order?.isActive`)、`washer.busy`、充值 `busy/awaitingConfirmation`，以及 `sync/projects/auth/device/campus/start_*/stop_*` 加载中（`project_wallets` 后台读取不阻止切换）。切换前断开 BLE 连接、保存当前项目的设备/选中设备/蓝牙会话到内存与加密存储。
4. **切换后的状态**：更新 `QzxySession`（新 `projectId/loginCode/accountId`）和 `schoolName`，更新 `projectSessions[newProjectId]`；清空 `wallet/bills/campusCard/recharge/usage/washer/hairdryer/ble`，但**保留 `projectWallets` 中所有项目余额 summaries**；从按项目存储的映射恢复目标项目的设备列表、选中设备、蓝牙会话；随后立即调用 `syncQzxyData` 拉取目标项目的钱包、账单、学校名（一卡通状态仍会同步但界面不展示），并更新当前项目的 summary。`rechargeProject(project)` 设置 `pendingDetailAfterProjectSwitch = DetailRoute.CampusCard`，若目标非当前项目则调用 `switchQzxyProject`（若已有活跃订单/同步等则被阻止并清除待跳转），成功后打开「钱包充值」页；若已是当前项目则直接打开。
5. **持久化隔离**：`StoredOnlineState` 保存 `qzxyProjects`、`projectDevices`、`projectSelectedDevices`、`projectBleSessions`（都以 `projectId` 为 key），并保留 old `devices/selectedDevices/bleSessions` 字段用于从旧版本迁移。退出登录/清除会话同时清理这些映射；切换不同账号会重新开始。
6. **扫码入口与竖屏**：已登录时首页右上角（头像左侧）与「生活」页右上角（刷新按钮左侧）直接提供扫码图标，复用 `rememberQzxyScanAction`，无需进入二级「添加设备」页；`ScanOptions.setCaptureActivity(PortraitCaptureActivity::class.java)`，`PortraitCaptureActivity` 在 `AndroidManifest.xml` 中声明 `android:screenOrientation="portrait"`（`clearTaskOnLaunch/stateNotNeeded`、`@style/zxing_CaptureTheme`），因此覆盖 ZXing 库默认的 `sensorLandscape`，`CaptureManager.lockOrientation()` 也会锁定竖屏；扫码结果仍走同一 `submitDeviceCode`（按当前项目校验 `belongsToProject` 与设备类型）。
7. **UI 展示**：`ProjectBalancesCard` 沿用原渐变余额卡样式，`orderProjectsForBalance` 将洗衣饮水吹风项目排左、洗浴项目排右，`ProjectBalanceColumn` 显示项目短名（洗衣饮水吹风/洗浴）、总余额、基本/赠送分项、同步/错误状态与「充值」按钮（回调 `rechargeProject(project)`）；无项目行点击或切换控件。`HomeScreen` 余额条同样并排显示两个项目金额；`ProjectWalletsCard`、`WalletCard`、`CampusCardEntry` 为未使用旧代码（不参与可达界面）。顶部刷新按钮触发 `refreshQzxy()`（同步当前项目 + `loadProjectWalletSummaries(force=true)`）。
8. **设备跨项目共存与控制（本次修复）**：`QzxyUiState.devices` 不再只保存活动钱包项目，而是汇总所有项目已绑定设备；设备对象必须带明确 `projectId`（旧持久化数据在启动时按所属 map 补齐），`OnlineStore.projectDevices` 继续按项目分桶，`CampusViewModel.persistOnline` 从聚合 state 反向重建 `devicesByProject/selectedByProject/bleSessionsByProject`。`submitDeviceCode` 查询设备后根据设备 `projectId` 或 `preferredProjectForCategory` 确定归属项目，并通过 `sessionForProject(targetProjectId)` 获取/缓存该项目会话，只把设备并入聚合列表与全局分类选中，不修改 `state.qzxy.session`（活动钱包项目）。所有洗澡/饮水/洗衣/吹风操作在协程内用 `deviceProjectId(device)` 解析对应项目会话；`isCurrentSession` 改为同账号任意项目会话有效，登出/重新登录仍由 `authGeneration` 失效。解绑/切换分类设备/持久化重启均保留其他项目设备；不再显示“该设备属于其他校园项目，请重新扫码切换项目”或据此禁用按钮。
9. **跨项目账单汇总（2.7.0/2.7.1）**：`QzxyUiState` 新增 `projectBills: List<QzxyProjectBill(projectId, projectName, bill)>`、`projectBillProjectsLoaded: Set<projectId>`、`projectBillErrors: Map<projectId,String>`。`loadAllProjectBills(force)` 对每个可访问项目复用 `projectSessions` 缓存的项目上下文（缺失时用 `/user/info` 切换获得并缓存，不改变当前活动项目），分别调用 `loadRecentBills(context)` 拉取近三个月账单并写入 `projectBills`，按消费时间降序；`syncQzxyData` 拉到当前项目账单后也会合并入 `projectBills` 并标记该 projectId 已加载。项目切换/充值/扫码设备导致活动项目变化时只清空 `bills/billsLoaded`（当前项目明细），**保留 `projectBills`**，随后同步当前项目会更新其中该项目部分。**`HomeScreen` 主页「最近账单」、`LifeScreen`「最近账单」与 `BillsScreen`「全部账单」**都优先展示 `projectBills`（空时回退 `bills` 当前项目）并通过 `BillRow(projectName=...)` 标注项目名；主页最近账单也补上了 `LaunchedEffect` 触发 `loadAllProjectBills()`。点击任意 `BillRow` 调用 `openDetail(DetailRoute.BillDetail(bill, projectName))`，由 `BillDetailScreen` 显示消费金额、所属项目、消费类型、设备类型、设备/地点、交易时间、消费说明、订单号与账单编号；`BillRow` 新增可选 `onClick` 与 `projectName` 参数。顶部合计/笔数/月份分组均基于合并结果；`refreshQzxy()` / 登录后项目列表加载完成都会触发 `loadAllProjectBills`。这样即使当前设备上下文在洗浴/洗衣之间切换，设备/充值入口不会让其他项目的账单消失。

### 3.10 联网吹风机（云端）

吹风机协议依据公开实测资料（淋雨项目文档 4.12，在湖北大学联网扫码型吹风机验证；不同学校机型可能有差异），本应用仅实现**云端联网吹风机**，不实现蓝牙直连吹风机/独立烘干机：

1. **识别与绑定**：二维码实测格式 `KLCXKJ-Water,W,<12位MAC>`；`QzxyDeviceInfo.isHairDryer = bigTypeId == 7 || deviceName contains 吹风/烘手`，`category = LifeCategory.HAIR_DRYER`；实测 `communicationTypeId=5`、`smallTypeId` 以设备详情为准。`submitDeviceCode` 仍用 `/device/info/mac` 查询，绑定后进入 `DetailRoute.HairDryer`；`isBle == true` 的吹风机会在绑定/操作前被拒绝并提示。`selectedDevices` 的 key 为 `HAIR_DRYER`，按项目隔离持久化。
2. **套餐读取**：`QzxyApi.hairdryerModes(session, device)` 调 `GET /device/mode/list?smallTypeId=<device.smallTypeId>&deviceId=<device.deviceId>`（`deviceId>0` 时传），解析 `modeId`（不要用列表项的 `id`）、`modeName`、`modeMoneyYuan`（缺失时 `modeMoney/1000`）、`modeTimeQuantity` 秒或 `modeTimeMinute*60`；过滤 `isMain && modeId>0`。`CampusViewModel.loadHairdryerModes(force)` 写入 `hairdryer.modes` 与 `modesDeviceKey`。进入洗衣机/吹风页会同时请求刷新设备状态与套餐；由于两者共用 `washer.busy/hairdryer.busy`，控制器在 busy=`refresh` 时把套餐请求记为待办，`finishWasherBusy/finishHairdryerBusy` 释放 busy 后自动加载套餐，扫码绑定后无需再手动点“刷新套餐”。
3. **启动**：`startHairdryer(mode)` 调 `QzxyController.startHairdryerAndConfirm` → `POST /order/tcpDevice/downRate/modeOrder`（表单 `snCode`、`xfModel=mode.modeId`、`isHaier`）；写接口成功可能 `data:null`，不能据此确认启动；随后轮询 `queryDownRateResult(snCode)`（`xfModel=0`）直到返回 `orderNo`（成功样本 `state=1,result=0`，可含 `xfModelName`/`deviceSnCode`），核对设备后构造 `HairdryerOrder(orderNo,modeName,modeId,modeTimeSeconds,priceYuan,preDeductMoneyRaw,startedAtMs,confirmed)` 写入 `hairdryer.order`；超时未确认时仍保留推测订单但 `confirmed=false` 并提示刷新，不重复下单。活跃订单阻止切换项目/解绑。
4. **刷新与结束**：`QzxyController.refreshHairdryer` 先 `queryDownRateResult`，无结果时才尝试 `queryUsing`（文档说明吹风机 `query/rateOrder/using` 可返回 `data:null`，不能据此判断已停）；若有 `orderNo`，再调用 `consumeResult(sn,orderNo)`：非空表示已结算 → `order=null`；为空则仍活跃，保留本地已知订单（即使服务端 using 为空）并更新时间。`stopHairdryer` 调 `closeOrder(sn, orderNo)` 后轮询 `consumeResult` 直到非空才确认关闭/结算并清空订单、刷新余额；未确认时提示稍后刷新且不重试关停/下单。
5. **UI**：`HairdryerScreen`（`DetailRoute.HairDryer`）：设备切换 pills + 添加设备；Hero 卡显示设备名/在线/设备码；空闲态列套餐（名称、时长、价格）供选择，确认弹窗核对套餐/价格/时长后只提交一次；运行态显示模式、预计剩余（本地 `startedAtMs` 或刷新时刻起算）、套餐价格、订单号，按钮「结束吹风」「刷新吹风机状态」；底部说明 modeOrder/downRateResult/consumeResult 语义及蓝牙吹风机/独立烘干机不支持。Life/Home 服务卡片新增「吹风」（`LifeCategory.HAIR_DRYER`，`Icons.Rounded.Air`，Accent.ORANGE），首页四张服务卡改为 2×2 网格。

### 3.11 快递取件快捷跳转（参考 QuickJump）

参考 [github.com/chuhe0719/QuickJump](https://github.com/chuhe0719/QuickJump)（本轮参考其 `QuickMax` 的 deeplink 配置与多级回退逻辑），在首页 `HomeHeader` 下方新增紧凑的 `ExpressPickupQuickRow`：**当前保留「淘宝待取快递」「拼多多待取快递」「京东身份码」三个入口；京东按真机确认改为跳转京东 App 内置「身份码」页面，不跳微信小程序；不实现抖音、菜鸟/淘宝/拼多多身份码、微信小程序或取件码 OCR 页面**。实现位于 `ui/ExpressPickup.kt`，不读取账号/通知/短信，不新增权限。

| 入口 | 包名与深链（依次尝试） | App 回退 | 网页兜底 |
| --- | --- | --- | --- |
| 淘宝待取快递 | `com.taobao.taobao`；`taobao://m.taobao.com/tbopen/index.html?h5Url=https%3A%2F%2Fpages-fast.m.taobao.com%2Fwow%2Fz%2Funiapp%2F1100333%2Flast-mile-fe%2Fm-end-school-tab%2Fhome`；`tbopen://...` 同 h5Url | 无（与参考一致） | `https://pages-fast.m.taobao.com/wow/z/uniapp/1100333/last-mile-fe/m-end-school-tab/home`：先 `setPackage(com.taobao.taobao)` 交 App Link，再不带包名交浏览器 |
| 拼多多待取快递 | `com.xunmeng.pinduoduo`；`pinduoduo://com.xunmeng.pinduoduo/mdkd/package` | `getLaunchIntentForPackage(com.xunmeng.pinduoduo)` 打开拼多多主界面并提示在 App 内查看待取快递 | `https://m.pinduoduo.net/mdkd/package?entry_source=18&extra_params=from_wx_jump%3D1&p_channel=0`：先 `setPackage`，再浏览器 |
| 京东身份码 | `com.jingdong.app.mall`；`openapp.jdmobile://virtual?params=<URLEncoder(JSON)>`，JSON 为 `{"category":"jump","des":"m","url":"https://convenient-h5.jd.com/identityCode?channel=xueshengjirukou"}`（params 必须 URL 编码，否则 JD 路由丢弃） | `getLaunchIntentForPackage(com.jingdong.app.mall)` 打开京东主界面并提示 | `https://convenient-h5.jd.com/identityCode?channel=xueshengjirukou`（浏览器，如未登录可能需登录） |

`ExpressPickupJump.jump(context, target, clearTask)` 的回退顺序：链路深链（`ACTION_VIEW + setPackage`，flags `CLEAR_TOP|SINGLE_TOP`，`clearTask=true` 时 `NEW_TASK|CLEAR_TASK`）→ `openAppPackages`（拼多多、京东）→ `webUri`（目标 App 然后浏览器）→ `ExpressJumpResult.Failed`；`OpenedApp` 通过 Snackbar 提示用户手动进入。所有 `startActivity` 捕获 `ActivityNotFoundException/SecurityException/IllegalArgumentException` 后继续回退，不会崩溃。`AndroidManifest.xml` 的 `<queries>` 声明 `com.taobao.taobao`、`com.xunmeng.pinduoduo`、`com.jingdong.app.mall` 包与 `taobao/tbopen/pinduoduo/openapp.jdmobile/openjd/https` scheme（Android 11+ 包可见性）；无新增 `<uses-permission>`。deeplink 是第三方 App 内部页面，更新后可能失效，修改 `ExpressPickup.kt` 的 `entries` 即可调整。

**京东 App 真机确认（2.6.0）**：在用户手机上打开京东 App → 点击首页「京东快递」图标 → 进入 `com.jingdong.app.mall/.WebActivity`，页面标题「身份码」，logcat 确认其 URL 为 `https://convenient-h5.jd.com/identityCode?channel=xueshengjirukou`（页面含每次取件动态条形码，每 20 分钟自动更新）。随后直接通过 `am start` 用 `openapp.jdmobile://virtual?params=<percent-encoded JSON>` 拉起，JD `InterfaceActivity` 正确打开同一身份码页；未编码的 JSON 会被 JD 丢弃回到首页，因此代码里必须 URL 编码。京东 App 未安装或路由失效时回退到浏览器 H5 / 京东 App 首页；不需要微信小程序。

### 3.12 智慧校园一卡通（ykt.slu.edu.cn，2.8.0 抓包接入）

入口是学校「安徽三联学院智慧校园一卡通」H5（`http://ykt.slu.edu.cn:8123/login?school_no=200116312722`，Vue3 + Vben 风格、`/api` 前缀）。2.8.0 的协议不是猜测：2026-12-20 用 adb 截屏 + Chrome DevTools 域名抓包（无注入、无改包），由用户本人完整操作登录 → 余额查询 → 充值 → 支付 → 到账后再次查询，共 792 个请求（含静态资源）与 97 张屏幕帧；原始记录含账号敏感信息，已在分析完成后从本机清理，不随仓库/APK 分发。文档、README 与单元测试中的账号均为虚构测试数据（如「林知夏 / 2023123456」），不含真实姓名、学号、手机号、密码或令牌。

**接口与字段（`YktApi.kt` / `YktProtocol`）**

| 接口（全部 `POST`，`Content-Type: application/json`） | 请求信封与字段 | 响应/解析 |
| --- | --- | --- |
| `/api/user/login` | `{"appid":"","from":4,"data":{"school_no":"200116312722","work_no":"<学号/工号>","password":"<一卡通密码>"},"token":""}` | `code=200` 且 `data.token` 非空；解析 `user_name/work_no/school_no/school_name/cust_code`，`backUrl` 等大字段丢弃 |
| `/api/user/querycardinfo` | `{"appid":"","from":4,"token":"<token>"}` | `data.wallet0_amount=大钱包`、`wallet1_amount=补助钱包`、`wallet2_amount=促销钱包`，**单位为分**（例如 1234 分为 12.34 元）；`amount` 为独立原始字段（不用于覆盖大钱包）；`wallet*` 全部缺失且 `amount` 缺失时返回 null 并提示未知，不编造 0 |
| `/api/payChannel/getChannelListByChannelName` | `{"appid":"","from":4,"data":{"channelName":"H5_PAY"},"token":"<token>"}` | `data` 数组：`id, channelName, payName, iconUrl, status, sort, payUrl`；实测 2 项：`BOC_GATEWAY_PAY/统一支付微信支付`、`BOC_GATEWAY_ALI_PAY/统一支付支付宝支付`，两者 `payUrl=/bocGateway/recharge` |
| `/api` + 通道下发的 `payUrl`（实测 `/api/bocGateway/recharge`） | `{"appid":"","from":4,"data":{"amount":<分>,"openId":null,"webReturnUrl":"http://ykt.slu.edu.cn:8123/recharge"},"token":"<token>"}` | `data` 为学校统一支付平台地址字符串（实测跳转 `https://epay.slu.edu.cn:1228/zhifu/payAccept.aspx?prePayId=...` → `/zhifu/mpay.aspx?pid=...`）；`YktProtocol.parsePayUrl` 只接受 HTTPS |

| `/api/user/tradeinfolist` | `{"appid":"","from":4,"data":{"pageNum":1,"pageSize":100,"day_num":"30"},"token":"<token>"}`（页面默认 `pageSize=12`；未传 `trade_type` 表示全部） | `data.list` 与 `data.all_count`；单条字段：`desc`、`trade_time`、`trade_amount`（带符号分，负=消费/正=充值或收入）、`is_recharge`、`pay_way`、`dev_name`、`trade_no`、`remark`、`wallet0_amount_after`；`YktProtocol.parseTradePage` 容错缺字段，`summarizeTrades` 以负值合计支出、正值合计充值/收入；`tradeMethodLabel` 按官方 detail 页映射 `pay_way`（扫码/刷脸/微信充值/银行卡等） |

**真实链路（已抓包核对）**

1. 一卡通登录页登录成功 → 主页；点击「余额查询」调用 `querycardinfo`，弹窗按官网 JS 的 `wallet0_amount*.01.toFixed(2)` 显示大钱包等三项。
2. 充值页默认选中第一个通道与预设金额；点充值 → `POST /api/bocGateway/recharge`，`amount` 以分为单位 → 浏览器跳转到 `payAccept.aspx?prePayId=...` → 学校支付平台 `mpay.aspx` 显示「一卡通充值、订单号 BOCG...、充值金额、合肥科技银行 微信支付」→ 用户确认后 POST 到 `.../hfkjBank/transferpage.aspx` → `https://yunpay.ahrcu.com:8443/app/index.html`（安徽农金云缴费）→ 实名/金额确认 → 二维码支付页（二维码内容来自 `qr.95516.com`，微信/支付宝/安徽农金手机银行/云闪付均可扫）。
3. 用户用微信/支付宝扫码完成支付后，再次进入余额查询：`wallet0_amount` 的增量与订单金额相符，确认到账。
4. `code=300`（登录失效）由前端拦截器清 token 跳回登录；客户端 `YktApi` 将其作为 `OnlineException(sessionExpired=true)`，ViewModel 的 `expireYktSession()` 清会话、保留上次账号用于预填。

**客户端状态与界面（`YktUiState` / `YktScreen.kt` / `YktSummaryCard.kt`）**

- `DetailRoute.Ykt` + `YktScreen`：未登录显示「智慧校园一卡通」说明、学号/工号与密码输入框（`remember` 密码不写入 saved state/存储）；登录后显示大钱包主余额、补助/促销 chips、三行余额明细、金额预设（10/50/100/200/300/500）与自定义输入（`YktProtocol.filterAmountInput` 限数字+最多两位小数，`parseAmountCents` 转分并拒绝 ≤0/超长）、服务端通道卡片、主按钮与确认弹窗「确认一卡通充值」。`openDetail(DetailRoute.Ykt)` 由首页与生活页的 `YktSummaryCard` 触发；首页为紧凑卡，生活页额外展示三钱包分项。
- 金额输入状态 `YktUiState.amountInput: String`（默认 `"10"`），由 `selectYktAmount` 过滤；`selectYktChannel` 只在服务端通道列表内切换；`canSubmit` 要求已登录、非 busy、无支付等待/支付页、有通道且金额可解析为分。
- `submitYktRecharge()`：设置 `placing=true` → `YktRemote.createRecharge(session, channel, amountCents)` → 成功写入 `paymentUrl`（只在内存）和 `paymentChannelName`；`placing=false`。失败保留会话并显示服务端 msg；`sessionExpired` 则清会话。进入支付页后、未确认到账前 `canSubmit=false`，不会重复下单。
- `closeDetail()` 在 `detail==Ykt && paymentUrl!=null` 时只调用 `dismissYktPayment()`：清除支付 WebView 标记、置 `awaitingPayment=true` 并保留等待提示；只有再点「我已完成支付，刷新余额」才会 `refreshYktBalance(afterPayment=true)`。`dismissYktAwaitingPayment()` 用于用户确认未支付后回到表单重新选金额。
- `refreshYktBalance(announce, afterPayment)`：记录刷新前 `balance.wallet0Cents`；请求成功后若 `previous != null && new > previous`，才把 `awaitingPayment/paymentUrl/paymentChannelName` 清空并提示「充值已到账，大钱包余额 ¥xx.xx」；余额未增加则保持等待状态，提示「已重新查询余额；若刚完成支付，到账可能有短暂延迟，请稍后刷新」。`CampusApp` 的 `ON_RESUME` 调用 `onYktAppResumed()`，在等待支付或支付页仍打开时自动回查。手动刷新/顶栏刷新也走同一逻辑，不直接改余额。
- `logoutYkt()` 清空会话、余额、通道、支付状态并持久化（保留 `lastAccount` 预填）；`detail==Ykt` 与其他详情互不影响。`CampusViewModel.init` 的 `autoSync` 在已有一卡通会话时会启动一次余额刷新（测试默认 `autoSync=false`）。
- **一卡通账单（2.9.0）**：`YktUiState` 新增 `trades/tradesTotal/tradesLoaded/tradesDays(默认30)/tradesError`，`loading` 增加 `trades`；`loadYktTrades(force)` 调 `/api/user/tradeinfolist`，`pageSize=100`，最多 3 页，失败显示服务端错误、`code=300` 走会话失效；`selectYktTradeDays(7/30/90)` 重置并重新加载；`YktProtocol.summarizeTrades` 汇总已加载记录。`refreshYktBalance` 判断到账后自动 `loadYktTrades(force=true)`，顶栏刷新同时刷新余额与账单。`YktBillsCard`/`YktTradeRow` 位于余额明细与充值区之间：周期 pill、支出/充值收入/记录数、最多 20 笔列表（说明、时间、终端、方式、有符号金额；正数绿色、负数红色）、刷新按钮与已加载/总数说明。
- **一卡通低余额提醒（2.9.0）**：`refreshYktBalance` 获得新余额后调用 `maybeNotifyYktLowBalance`；`ReminderScheduler.maybeNotifyLowBalance` 在已开启开关且 `wallet0Cents < threshold*100` 时用 prefs `low_balance_last_day` 限每天一次，调用 `ReminderNotifications.showLowBalance`；余额恢复后清除标记，退出/切换一卡通登录也清除标记。


**内置支付 WebView 与二维码助手（2.8.1 微信白屏修复）**

- `YktPaymentWebScreen` 在 `DetailRoute.Ykt` 且 `ykt.paymentUrl != null` 时替换一卡通页显示：`DetailScaffold` 标题「一卡通充值支付」，顶栏「我已完成支付」调用 `refreshYktAfterPayment()`，返回键走 `closeDetail()` 的支付等待逻辑。`AndroidView` 创建 WebView（`key(url)` 防重建），开启 JS/DOM/第三方 Cookie，设置与抓包 Chrome 相同的移动 UA、关闭多窗口、`MIXED_CONTENT_NEVER_ALLOW`；证书错误只取消加载并提示，不 `proceed()`。
- **支付宝 `BOC_GATEWAY_ALI_PAY`**：订单创建后直接 `tryOpenAlipay()` → `alipays://platformapi/startapp?appId=20000067&url=<Uri.encode(paymentUrl)>`，由支付宝接管并进入支付/小程序（不展示二维码）；成功后立刻调用 `CampusViewModel.markYktPaymentHandedOff()`：清 `paymentUrl`、置 `awaitingPayment=true`、显示等待卡，**不再用应用内 WebView**。返回应用时 `onYktAppResumed()` 自动重新查询余额；若支付宝未安装/启动失败则 `alipayLaunchFailed=true`，回退到内置 WebView 流程。
- **微信首屏加载卡住 → 自动重载**：真机 WebView 抓包显示进入 `https://yunpay.ahrcu.com:8443/app/index.html#/...` 后，阻塞脚本 `app/lib/ionic/js/ionic.bundle.min.js` 请求一直无响应（`readyState=loading`、`document.body=null`、无 console/JS 异常，DOM 无法解析）。`YktPaymentWebScreen` 对 `YktProtocol.isYunpayShellUrl()`（仅 `yunpay.ahrcu.com` 的 `/app/index.html` GET 页面）设置 4 秒看门狗：`onPageStarted` 启动计时，`onPageFinished`/错误取消；若仍未完成则 `reload()`，最多自动重载 2 次；超过则提示用「浏览器」打开。**不自动重载 `epay.slu.edu.cn` 的 POST 支付页**，避免重复提交/重复下单。`onDispose` 清理 Handler 回调。
- **云缴费 DOM 正常但画面白屏 → 注入高度适配**：重载后 `readyState=complete`、`document.body.innerText` 已有「缴费详情…」但真机全白；WebView 调试测得 `html/body/ion-nav-view` 的 `getBoundingClientRect().height` 均为 0（Ionic 1 的 `.pane/.view-container{height:100%}` 在本应用 WebView 中塌陷）。`onPageFinished` 时若 host 为 `yunpay.ahrcu.com`（`YktProtocol.isYunpayHost`），`evaluateJavascript(yunpayLayoutFixScript())` 注入 id=`slu-ykt-layout-fix` 的局部样式：以 `window.innerHeight`（实测 522）将 `html,body` 设为该像素高度，`ion-nav-view,.view-container` 设为 `position:fixed; top/left/right:0; width:100%; height:${h}px`，`.pane{height:${h}px}`。实测注入后立即显示「缴费详情」，点击「确认缴费」后 `#/payMoney` 二维码页也正常显示。脚本幂等、只对 `yunpay.ahrcu.com` 生效，不改学校支付接口、金额或页面脚本。
- 主页面跳转由 `handlePaymentRedirect` + `YktProtocol.isAllowedPaymentHost` 白名单判断：允许 `*.slu.edu.cn`、`*.ahrcu.com`、`*.95516.com`、`*.unionpay.com`、`*.chinaunionpay.com`，以及同域子域；其他 HTTP(S) 主机交系统浏览器；`alipays://`、`weixin://` 等自定义 scheme 交 `ACTION_VIEW` 外部应用（无处理应用时 Toast）。`shouldOverrideUrlLoading` 对子 frame 直接放行。
- **微信二维码助手（2.9.0，真机验证直开扫一扫）**：`YktPaymentHelperBar` 主按钮为「**保存并打开微信扫一扫**」（`saving` 防重复）。`saveAndThen()` 先用 `PixelCopy.request(activity.window, ...)` 截取当前可见窗口（含硬件渲染 WebView；失败回退 `webView.draw`），保存到相册 `Pictures/SLU校园通`（Android 10+ MediaStore `IS_PENDING`，不需要权限；Android 8–9 写应用专属外置图片目录并 `MediaScannerConnection.scanFile`，清单仅 ≤9 声明 `WRITE_EXTERNAL_STORAGE`），然后调用 `openWechatScanner()`：显式 `Intent(ACTION_VIEW)` 指向 `ComponentName("com.tencent.mm","com.tencent.mm.ui.LauncherUI")`，`putExtra("LauncherUI.From.Scaner.Shortcut", true)`，flags `0x14000000`（NEW_TASK|CLEAR_TASK）；成功则前台直接进入微信扫一扫（`BaseScanUI`），失败回退 `getLaunchIntentForPackage("com.tencent.mm")` 打开微信主界面并提示手动扫一扫。成功/失败均用 Toast+Snackbar 提示「扫码页已保存到相册，已打开微信扫一扫。请点**左下角**「相册」选择刚保存的图片」；第二行保留「仅保存」「支付宝」「浏览器」。
- **微信扫一扫直开的定位过程（2.9.0）**：`weixin://dl/scan` 在本机微信 8.0.81 进入错误页，`weixin://scanqrcode` / `weixin://dl/scanqrcode` 被微信 `WXCustomSchemeEntryActivity` 忽略。你给出的 adb 命令 `am start -n com.tencent.mm/com.tencent.mm.ui.LauncherUI -a android.intent.action.VIEW --ez LauncherUI.From.Scaner.Shortcut true -f 0x14000000` 可用：微信导出的 `LauncherUI` 识别 boolean extra `LauncherUI.From.Scaner.Shortcut`（`Scaner` 为微信原始拼写）并把「从快捷方式启动」路由到扫一扫界面。客户端改为发送等价显式 Intent 并真机验证：点击后先保存二维码截图，前台变为 `com.tencent.mm/.plugin.scanner.ui.BaseScanUI`，底部 Toast 可见，微信扫一扫左下角为相册入口；该路径不依赖 URL scheme。ColorOS 首次可能弹启动微信确认。

### 3.13 本地提醒（2.9.0；2.9.1 移除桌面小组件）

**纯逻辑（`data/ReminderSettings.kt`）**

- `ReminderSettings` 包含 `classReminderMode(SINGLE/MULTIPLE)`、`classReminderOffsetsMinutes` 等提醒设置；旧版本的 `backgroundKeepAliveEnabled` 已移除，旧持久化/旧配置备份中的该字段会被忽略。单次和多次槽位都允许 1–1440 分钟任意整数；`normalizeClassLeadOffsets` 统一做范围校验、去重、升序、最多 8 槽；阈值仍限制在 10/20/50。偏好通过 `OnlineStore` 存 `slu_online_prefs`，并随配置备份导出/导入（旧备份按单次口径迁移）。
- `ReminderPlanner.planClassReminders(week, periodTimes, leadMinutes, now, nextWeek)`：遍历当前周及可用的下一周缓存，支持周日提前 24 小时提醒周一早课；每个 (课程, 槽位) 生成计划，`requestCode` 由稳定哈希加碰撞探测分配唯一值，不截断计划列表（不再存在 64/128 条静默丢失）。

**调度与通知（`widget/ReminderScheduler.kt`、`ReminderNotifications.kt`、`ReminderReceivers.kt`）**

- 通知 channel：上课、设备结束、消费金额、余额、图书与设备运行实时倒计时；旧 `slu_keep_alive` 渠道与通知 7090 在应用启动时删除/取消。`ReminderNotifications` 统一构建通知，点击打开 `MainActivity` 对应路由，异常全部 runCatching 不崩溃。
- 上课提醒：`applyClassReminders` 取消上一批已保存 requestCode 后安排所有新计划；有精确闹钟权限时用 `setExactAndAllowWhileIdle`，否则降级 `setAndAllowWhileIdle`。`ClassReminderReceiver` 用可读时长（如「1 小时 30 分钟后上课」）提醒。`syncPeriodicFeatures` 同时传入当前周与周日晚间预取/缓存的下一周，`nextWeekCache` 更新会触发重新排期。
- 设备结束/消费提醒：`DeviceKind` 支持 WASHER、HAIRDRYER、SHOWER、DRINKING；`scheduleDeviceReminder` 保存账号、设备 SN、订单号、设备显示名与模式名。ViewModel `syncDeviceReminders()` 为洗衣机、吹风机、热水器与直饮水机计算倒计时；热水/饮水有 `autoDisConSeconds` 时即使关闭倒计时开关也单独安排消费结算查询。`DeviceReminderReceiver` 通过 `QzxyBackgroundSettlements` 只读取已加密会话并调用 `QzxyRemote.consumeResult`，确认金额后发「本次消费 ¥x.xx」，8 秒内未结算每 12 秒重试至多 8 次，仍无结果才发「金额待同步」。
- 无常驻后台保活：旧 `CampusKeepAliveService`、`KeepAliveReceiver`、心跳/重启闹钟与设置 UI 全部移除；`LegacyKeepAliveCleanup` 仅负责升级后清理旧通知渠道与残留闹钟。提醒由 `AlarmManager` 系统闹钟、`BootCompletedReceiver` 恢复保证，不使用常驻前台服务。
- 设备运行期动态通知：仅当**本人**设备正在运行且设备提醒开启时，`syncDeviceReminders` 生成 `LiveDeviceNotificationSpec` 并把第一条有效通知临时提升为 `DeviceLiveStatusService`（specialUse）前台通知；该服务与已存在的设备进度通知共用同一通知 ID，不增加第二条常驻通知。ViewModel 的 `ensureLiveStatusTicker` 对齐整秒边界更新进度；服务自身也按 `anchorTimeMs` 每秒重算 `remainingSeconds=ceil((endAt-now)/1000)` 并重发 `setProgress(total, total-remaining)`，因此进度条随倒计时前进。到 0 时不再绘制倒计时 Chronometer：ticker 取消运行通知、Alarm 接收器接管结束提醒；普通刷新得到 0 时渲染静态“预计已结束，请打开应用刷新状态”（无负数），无有效剩余时间或非本人订单不会启动该服务。服务 `START_NOT_STICKY`、`stopWithTask=true`，空闲/结束后自动停止。
- 低余额：`maybeNotifyLowBalance` 仅在余额低于阈值时发通知，`low_balance_last_day` 限制同一自然日一次；高于等于阈值或退出登录重置。
- `syncPeriodicFeatures()` 由 `CampusApp` 的 `LaunchedEffect(state.reminders, state.qzxy.washer.ownStatus, state.qzxy.hairdryer.order, state.xqe.week, state.xqe.periodTimes, state.xqe.currentWeek)` 触发：重排上课提醒、同步设备提醒。2.9.1 已删除桌面小组件快照发布逻辑。

**提醒设置界面（`ui/screens/AlertsScreen.kt` + `DetailRoute.Alerts`）**

- `AlertsScreen` 提供权限/精确闹钟状态卡片与提醒可靠性说明（明确不再有后台保活开关/常驻通知）；上课提醒可选单次/多次、自定义 1–1440 分钟输入与预设胶囊；设备提醒开关只影响倒计时/预计结束提醒，不影响用水后的消费金额通知。
- Android 清单包含 `POST_NOTIFICATIONS`、`RECEIVE_BOOT_COMPLETED`、`FOREGROUND_SERVICE`、`FOREGROUND_SERVICE_SPECIAL_USE`、`REQUEST_IGNORE_BATTERY_OPTIMIZATIONS`，以及设备/课程提醒 receiver、`BootCompletedReceiver` 与仅运行期使用的 `DeviceLiveStatusService`（specialUse，property 声明）。

## 4. 喜鹊儿协议

### 4.1 网关与版本

- 网关：`https://api.xiqueer.com/manager/wap/wapController.jsp`
- 当前版本常量：`XiqueerApi.APP_VERSION = "2.6.452"`，`XiqueerCrypto.ENC_KEY = "yt6n78"`，`MI 8 / Android / 10`。
- 2026-12 实测：`2.6.450` 被版本门拦截（返回“必须更新”加密提示），`2.6.452` 通过版本门；`XiqueerApi` 在版本门错误时自动依次尝试 `2.6.452 → 2.6.500 → 2.6.600 → 2.7.0`。

### 4.2 学校目录

`POST` 表单：`action=getAgent&xxmc=&appver=<APP_VERSION>`（返回 JSON 数组，包含 `xxdm,xxmc,pinyin,serviceUrl`）。学校列表在客户端按名称/代码/拼音过滤；`BindXiqueerScreen` 输入关键字后展示前 10 条。

### 4.3 登录

1. 构造明文字符串（顺序固定）：
   `loginId=...&xxdm=...&pwd=<jsEscape(password)>&pwdsfzm=1&action=getLoginInfoNew&zddl=1&isky=1&sjbz=&sswl=&sjxh=MI 8&os=Android&xtbb=10&loginmode=0&appver=<版本>`
2. `XiqueerCrypto` 计算：
   - `param = encodeParam(raw, "yt6n78")`（字符加和 + 3 位十进制拼接 + 每 9 位转 base36 取后 6 位）
   - `param2 = md5(md5(raw) 去掉第 3/10/17/25 个字符后的字符串)`
   - `xqerSign = md5(raw)`
   - 信封字段：`param, param2, timestamp, echo, encrptSecretKey(64 个 x), xqerSign, token=00000, appinfo=Android<版本>, appsjxh=MI 8`
3. POST 表单。响应若不是 JSON，则按 `percent-decode → Base64 → AES-128-CBC/PKCS7`（key `loginkeyapp93214`，IV `12fg45gpsdfz34ab`）解密（使用 BouncyCastle 轻量 API，避免 JVM 单元测试中的 JCE 校验问题）。
4. 解密 JSON：`flag == "0"` 成功，读取 `userid, token, usertype, uuid, xm, xxmc, xxdm, cache.md5`；否则给出服务端 `msg`。若 `flag == -99` 且文案含“更新/升级/版本”，尝试下一版本候选。

### 4.4 已鉴权请求

- 明文参数在业务字段后追加：`xqerxm=jsEscape(name)`、`uuid`、`md5=cacheMd5`、`userId`、`usertype`。
- 使用同样的信封字段，`token=<登录 token>`，以 GET query 发送（实测 2026-12 可用）。
- 返回 JSON；`errcode` 非 `0` 且非空时视为错误；`errcode == -1` 或文案含“口令失败/过期/失效/token”等 → `OnlineException(sessionExpired=true)`，ViewModel 用本机加密保存的账号密码重新登录并重试一次。
- **接口缓存轮换（2.6.2 真机日志确认）**：真机 00:07 请求 `getXtgn` 返回 `{"errcode":"-3","message":"接口缓存需要更新","cache":{"jklist":[...],"md5":"0BBE92F848DD71A06C416D29243CBD82"}}`。`XiqueerApi.getSigned` 现在识别 `errcode=-3` 或文案含“缓存需要更新/接口缓存”，读取响应 `cache.md5`/`cache.cacheMd5`，替换原始请求明文中的 `md5=` 参数并用新 md5 重新签名、重试同一请求（最多 2 次）；`cacheMd5Overrides[userId]` 缓存新值供后续 `authedRaw` 使用，`withXqeRelogin` 在成功后把新 `cacheMd5` 写回 `XqeUiState.session` 与加密存储。避免午夜缓存轮换后课表刷新失败或退回第 1 周。
- 响应为空字符串：抛出“课表接口返回空内容，请确认账号已绑定教务课表或稍后重试”。

### 4.5 端点与解析

| 动作 | 明文业务字段 | 解析 |
| --- | --- | --- |
| 学期列表 | `action=getXtgn, step=xnxq`（失败回退 `getKb&step=xnxq`） | `xnxq[{dm,id,mc,name,dqxq}]`，`dqxq=="1"` 为当前学期 |
| 作息时间 | `action=jwsj, step=gettime`（回退 `action=sksj, step=obtainSksj`） | `sksj` JSON 字符串：`[{jieci,time,shichang}]` → 每节起止时间 |
| 周课表 | `action=getKb, step=kbdetail_bz, bjdm=, jsdm=, xnxq=学期码, week=周次, userId=..., channel=jrkb` | 顶层 `qssj`（**实际是所请求那一周的周一**，`parseXqeWeek` 按 `qssj - (week-1)周` 归一化为学期首周一）与 `maxzc`；`week1..week7` 天桶 |

课程字段映射（`parseXqeCourse`）：

- 名称 `kcmc/title`；教师 `rkjs/jsxm`；地点 `skdd/jsmc/cdmc`；
- 节次 `jcxx/jc`，缺失时读取 `jcdm`：支持 `0304` 这类紧凑编码按两位拆分，或 `3-4节`、`[03-04节]`、`第3,4节` 等；
- 周次 `skzs/zc` + `dsz`（单/双周）；教学班 `skbjmc/skbj`；课程代码 `kcdm`；
- 起止时间由节次查作息表，查不到时回退到通用 12 节时间。

时间计算：归一化后的学期首周一 `firstMonday = qssj - (week-1)周`；`currentWeek = clamp((today - firstMonday)/7 + 1, 1, maxzc)`。当前学期默认定位到当前周，非当前学期默认第 1 周；`dateForXqeWeekday(firstMonday, week, weekday)` 用于界面显示具体日期。

**qssj 根因修复（2.4.4，真机抓日志确认）**：设备实测请求 week=1 返回 `qssj=2026-08-31`，请求 week=16 返回 `qssj=2026-12-14`（今天 2026-12-19 是第 16 周）。此前把每次响应的 `qssj` 当作学期首周一，导致加载第 16 周后把 `firstMonday` 错存成 2026-12-14，再计算 `currentWeek` 得到 1，界面周日期也整体偏移；随后 `focusXqeCurrentWeek()` 又按错误首周一回到第 1 周。现在 `parseXqeWeek` 对所有周的响应统一还原学期首周一（week=1 时不变），初始加载第 1 周拿到真实首周一并计算当前周，再请求当前周；`XiqueerProtocolTest` 新增 week=16 的回归测试及 `TestFakes.sampleWeek` 模拟真实网关返回。

**当前学期标记解析（2.4.2 修复）**：`parseXqeTerms` 的 `isCurrent` 使用 `boolOrNull("dqxq") ?: boolOrNull("isCurrent")`，兼容字符串 `"1"/"true"`、数字 `1/0` 与布尔 `true/false`。此前只接受字符串 `"1"`，若网关返回 JSON 布尔 `true` 会误判当前学期，进而走 `selectXqeTerm` 的“非当前学期=第1周”分支，表现为打开课表回到第 1 周。

**打开自动定位本周**：`CampusViewModel.init` 在已绑定且 `autoSync` 时调用 `focusXqeCurrentWeek()`；`selectTab(MainTab.TIMETABLE)` 也调用它；`CampusApp` 通过 `LifecycleEventObserver` 监听 `ON_RESUME`（App 从后台恢复/返回前台）再次调用。`focusXqeCurrentWeek()`：未加载学期（`terms.isEmpty()`）时调用 `refreshXqeTimetable(announce=false)`；当前学期未选中则 `selectXqeTerm(currentTerm, preferCurrentWeek = true)`（即使当前学期 `isCurrent` 标记缺失，也基于该学期 `firstMonday/maxWeek` 计算本周并加载）；已选中当前学期时优先用当前 `week.firstMonday` 重算 `targetWeek`（否则用 `currentWeek`），周次不等于目标则 `selectXqeWeek(targetWeek)`；当前学期本周但数据缺失则刷新。`refreshXqeTimetable()` 首次加载（`snapshot.selectedTerm == null`）先请求第 1 周以拿到 `firstMonday/maxWeek`，计算 `currentWeek` 后若不为 1 再请求当前周并写回 `selectedWeek`；手动浏览时手动刷新保持当前查看周，不强行跳回，直到重新进入课表 Tab 或 App 回到前台。

## 5. 状态管理与持久化

`CampusUiState` 分为 `QzxyUiState`、`XqeUiState`、`YktUiState`（智慧校园一卡通，2.8.0 新增）、`reminders: ReminderSettings`（本地提醒偏好，2.9.0 新增；设备提醒默认开、上课/低余额默认关）、`monthlyBudgetYuan: Int?`（2.10.0 消费统计预算，默认 null）与 `appearance: AppearanceConfig`（2.10.0 外观配置，默认 `COBALT + SOLID` 保持原样）：

- 加载状态用 `loading: Set<String>` 表达：`auth, sms, sync, campus, device, projects, project_wallets, switch_project, usage_<类别>, start_<类别>, stop_<类别>` 与 `schools, bind, timetable`。
- `washer.busy`：`refresh / modes / start`；`washer.refreshedAtMs` 用于倒计时修正。
- `hairdryer = HairdryerUiState(order: HairdryerOrder?, modes: List<WasherMode>, modesDeviceKey, refreshedAtMs, busy: "refresh"/"modes"/"start"/"stop")`；`HairdryerOrder` 含 `orderNo, modeName, modeId, modeTimeSeconds, priceYuan, preDeductMoneyRaw, startedAtMs, refreshedAtMs, confirmed`，`isActive` 与 `remainingSeconds(nowMs)` 供 UI 倒计时；切换项目/解绑/重新绑定吹风机时重置（切换前检查活跃订单阻止）。
- 充值：`QzxyRechargeUiState` 保存 `loaded/loading/channels/packages/selectedChannel/selectedPackageId/placing/paying/awaitingConfirmation/noSaveMessage/error/notice/paymentLaunch`；`QzxyPaymentLaunch` 是一次性启动请求（Alipay/Browser + requestId），界面消费后立即 `ackPaymentLaunch`。
- 多项目：`QzxyUiState.projects/projectsLoaded/projectError` 保存项目列表与加载状态；`projectWallets: Map<projectId, ProjectWalletSummary(projectId, projectName, wallet, loading, loaded, error)>` 保存所有项目的钱包摘要；`projectBills`（合并账单，带项目名）、`projectBillProjectsLoaded`、`projectBillErrors` 保存跨项目账单状态；`currentProjectName` 优先取当前 `projectId` 在项目列表中的名称；加载 key 为 `projects`（项目列表）、`project_wallets`（合并余额）、`project_bills`（合并账单）和 `switch_project`（切换项目）。
- 智慧校园一卡通：`CampusUiState.ykt: YktUiState` 保存 `session(YktSession: token/workNo/userName/schoolNo/schoolName/custCode)`、`lastAccount`、`loading`（`auth/balance/channels`）、`authError`、`balance(YktBalance: wallet0/1/2Cents, amountCents, cardStatus, cardType)`、`balanceLoaded/balanceError/balanceUpdatedAtMs`、`channels/channelsLoaded/channelsError/selectedChannelName`、`amountInput`、`placing`、`awaitingPayment`、`paymentUrl/paymentChannelName`、`error/notice/sessionExpired`；派生 `selectedChannel` 默认第一条、`amountCents`、`busy`、`canSubmit`。`DetailRoute.Ykt` 用于一卡通页/内置支付页；与 `QzxyUiState`、`XqeUiState` 完全独立，趣智退出/切换项目不会清空一卡通状态。
- 2.9.0 补充：`YktUiState` 增 `trades/tradesTotal/tradesLoaded/tradesDays/tradesError` 与 `tradesLoading`；`CampusUiState.reminders` 由 `OnlineStore.loadReminderSettings` 在 `buildInitialState` 载入，`updateReminderSettings` 归一化后写入。
- 2.10.0 补充：`QzxyUiState.deviceAliases`（规范化 MAC→自定义名）与 `pinnedDeviceMacs` 在 `buildInitialState` 从普通 prefs 读取，`deviceLabel(device)` / `orderedDevicesFor(category)` 提供显示名与置顶排序；`XqeUiState.nextWeekCache` 缓存周日静默预取的下一周（仅 `refreshXqeTimetable()` 成功或首页 `prefetchNextWeekForPreview()` 后写入，失败不弹错）；`setMonthlyBudget(yuan)` 只写 prefs/状态；`updateAppearance`、`resetAppearance`、`setGlobalBackground`、`setTimetableBackground` 归一化后写入 `slu_online_prefs`；`setGlobalBackground` / `setTimetableBackground` 仅保存 `BackgroundImageStore` 返回的私有目录路径。
- 蓝牙：`QzxyUiState.ble = BleUiState(connecting, connected, error)`；活跃会话 `bleSessions: Map<snCode, BleStoredSession>`；控制方式偏好存在 `QzxyDeviceInfo.blePreference`。
- 导航：`MainTab = HOME / LIFE / TIMETABLE / PROFILE`；详情 `DetailRoute = LifeDevice(category) / Washer / HairDryer / AddDevice / BindQzxy / BindXiqueer / Bills / CampusCard / Ykt / Alerts / SpendingStats / Personalization / BillDetail(bill, projectName)`；`LifeCategory = SHOWER / DRINKING / WASHER / HAIR_DRYER`。`CampusCard` 仍只用于趣智项目钱包充值，`Ykt` 专用于智慧校园一卡通，避免混淆。
- 一次性消息通过 `SharedFlow<String>` 驱动 Snackbar；登录/绑定错误保留在 `qzxy.authError`、`qzxy.deviceError`、`xqe.bindError` 中就地展示。
- 会话失效：
  - 趣智：`OnlineException.sessionExpired=true` 或 HTTP 401/403 → 清除会话、密码与设备，设置 `sessionExpired=true`。
  - 喜鹊儿：先尝试用已存密码自动重登；重登失败才清除会话与课表缓存。
  - 一卡通：HTTP 200 但业务 `code=300/401/403` → `YktApi` 抛 `OnlineException(sessionExpired=true)`；`expireYktSession()` 清 token/余额/通道/支付等待，保留 `lastAccount` 并 `sessionExpired=true`，不尝试保存或重放密码。
- 并发保护：长期同步完成后会核对 `loginCode/userId` 是否仍是当前会话，避免退出登录后的旧请求回写状态。

### 加密存储

`OnlineStore` 中敏感部分（`StoredOnlineState`）包含：

- 趣智：`QzxySession`、密码（密码登录时）、姓名/学号/学校缓存、项目列表 `qzxyProjects`、按 `projectId` 隔离的设备列表/选中设备/蓝牙活跃会话（`projectDevices/projectSelectedDevices/projectBleSessions`，字段含 `realMac`、`blePreference`、`snCode, mac, protocolType, randomNumber, consumeDate, orderNo, startedAtMs`）；旧版单项目字段保留用于迁移；
- 喜鹊儿：`XqeSession`、密码。
- 智慧校园一卡通：`yktSession(YktSession)`、`yktLastAccount`（上次学号/工号，仅用于预填）。**不保存一卡通密码**；余额、通道、选中的支付方式、订单 URL、账单与支付等待状态只存在 ViewModel 内存，不写入加密存储；每次进入/重启应用重新向学校查询。
- 本地提醒（2.9.0；2.9.1 移除桌面小组件）：提醒偏好存应用私有 `slu_online_prefs`（非加密，MODE_PRIVATE）；`slu_reminder_prefs` 存已安排的上课提醒计划/requestCode 与低余额提醒日期。2.9.1 起不再写入小组件快照 `slu_widget_prefs`，已删除 Provider 与布局资源。
- 2.10.0 纯本机 UI 配置同样存 `slu_online_prefs`（普通 prefs，不触碰加密块）：`appearance_config_json`、`device_aliases_json`、`pinned_devices_json`、`monthly_budget_yuan`。背景照片文件在 `files/backgrounds/`（建议文件名 `global_*.jpg` / `timetable_*.jpg`），只接受该目录下路径；`BackgroundImageStore` 负责 1800px 降采样、EXIF 旋转、JPEG quality 88、替换旧槽位文件、内存 `LruCache` 与 API<31 柔焦副本缓存。

序列化 JSON 后由 `CredentialVault` 使用 Android Keystore 中不可导出的 AES-256-GCM 密钥加密，存放于 `slu_secure_store` 的 `payload`。每条记录格式为 `Base64(12 字节 IV + 密文)`。主题模式单独存放在 `slu_online_prefs`。

Robolectric JVM 环境没有 AndroidKeyStore Provider，`CredentialVault` 在检测到 `robolectric` 指纹时使用测试专用的可逆编码；真机走 Keystore。

趣智项目钱包充值订单、支付宝 orderInfo、校园卡/收银台 URL 只保存在 ViewModel 内存中；智慧校园一卡通的 `paymentUrl`（学校统一支付平台 URL）与余额也只保存在内存状态；重新进入应用会重新向服务端请求。已保存到系统相册的支付页截图由用户管理，应用不读取/上传相册。

## 6. 安全、隐私与合规注意

- 权限：`INTERNET`、`CAMERA`（仅 zxing 相机扫码）、`BLUETOOTH_SCAN/CONNECT`（Android 12+ 附近蓝牙设备）、`ACCESS_FINE_LOCATION`（仅 Android 8–11 的 BLE 扫描）、`WRITE_EXTERNAL_STORAGE`（仅 Android 8–9，用于保存支付页二维码截图到媒体库）；App 不读取相册、通讯录或后台定位。
- 关闭系统备份（`allowBackup=false`），避免加密凭据包被导出。
- 不在日志中打印密码、验证码、Token 或完整手机号；界面手机号使用 `138****1111` 脱敏。
- 第三方客户端风险：趣智校园的登录令牌存在挤号机制；喜鹊儿接口为高校内部网关逆向协议，官方升级可能导致登录失败或字段变化。应向使用者如实说明并避免提交敏感操作自动化。
- 账号安全建议：仅在本人设备使用；不要把账号密码交给他人；不修改非本人账号；遵守学校与官方服务条款。
- 支付：充值通道与套餐只来自趣智校园服务端；支付宝由官方 SDK 拉起，校园卡/聚合收银台由服务端返回的 HTTPS 页面完成；客户端不改本地余额、不保存支付宝/银行卡信息、不自动重复下单。`QzxyAlipayResult` 中取消/失败/处理中/未知均有明确文案，未知状态引导刷新余额。
- 智慧校园一卡通：仅对 `ykt.slu.edu.cn` 在 `res/xml/network_security_config.xml` 放行明文 HTTP（学校官网现状）；因此登录密码与 token 经 HTTP 传输，登录页 `InfoNote` 明确告知，且密码不落盘。支付页只在白名单官方 HTTPS 域名内由 WebView 显示，证书错误取消加载；支付宝通道直接交给官方支付宝 App，不再进入应用内 WebView；微信通道的布局注入只调整 `yunpay.ahrcu.com` 的显示高度，不改页面脚本与请求；保存二维码/「保存并打开微信扫一扫」需用户主动点击；微信扫一扫通过显式 Intent 的 `LauncherUI.From.Scaner.Shortcut` extra 直开，不调用不可靠的 weixin:// scheme；提醒权限只在用户开启提醒时请求，图片写入 `Pictures/SLU校园通` 并在界面提醒支付后自行删除；到账只以 `querycardinfo` 大钱包余额增加为准。
- 蓝牙：只写入服务端下发的费率包 `downData`，不伪造费率；`randomNumber` 必须来自设备状态帧；关阀未确认不报告成功；结算失败会上报失败订单，避免预扣悬挂。

## 7. 测试与验证

- **171 项自动化测试**（详见 README 表格）：协议客户端用 `MockWebServer` 验证请求路径、表单/查询字段、错误码与响应解析，其中 `QzxyProtocolTest` 覆盖钱包基本/赠送数值按厘换算、字符串元字段与缺失总分项回退、联网吹风机设备分类及**洗衣机模式 typeId 优先于 modeId 并以 typeId 下单**，`XiqueerProtocolTest` 覆盖 `dqxq` 字符串/布尔/数字兼容、`qssj`（请求周周一）归一化为学期首周一并正确算出第 16 周、**`errcode=-3` 接口缓存需要更新时采用 `cache.md5` 并重试同一次请求**，`QzxyExtraApiTest` 覆盖项目列表与切换项目在目标项目上下文请求并采用新凭证、吹风机套餐 `smallTypeId+deviceId` 查询与 `modeOrder` 启动字段（吹风机仍优先 modeId）；`QzxyRechargeProtocolTest` 验证充值签名向量、套餐/订单解析；**`YktApiTest`（8 项）**验证一卡通登录信封与 token/姓名解析、余额三项分字段与 token 认证、业务 code 300 会话失效、充值通道解析与非法 payUrl 过滤、充值订单 `amount(分)/openId=null/webReturnUrl` 字段、HTTPS 支付 URL 校验、非 HTTPS 与任意主机通道拒绝、金额过滤、支付域名白名单、`/api/user/tradeinfolist` 的 `pageNum/pageSize/day_num`、有符号分账单/`all_count`/方式标签/汇总与 token 失效；**`ReminderPlannerTest`（2 项）**验证当前周未来课程提醒时间/唯一请求码/过去跳过与提醒参数归一化；**`TimetablePreviewTest`（6 项）**验证今日仍有课不预告、全部结束取明日最早课、无课日 12:00 前后边界、周日读取/缺缓存标记、期末最后一周不越界、未绑定/未加载不预告；**`SpendingAnalyticsTest`（6 项）**验证双源聚合、7/30/90 天窗口、充值不计支出、来源隔离、关键字分类、Top 合并排序、空数据、预算自然月、非法金额/日期忽略与图表分桶守恒；**`AppearanceStoreTest`（4 项）**验证默认值、prefs/JSON 往返、参数归一化、未知枚举与坏 JSON 回落、历史偏好兼容；`BleProtocolTest` 验证帧 CRC、状态解析、嵌套 MD5 签名、MAC 换算、AES 写回与蓝牙控制器流程；`QzxyController` 用脚本化假远端验证轮询与复核语义，并覆盖吹风机 `downRateResult` 启动确认、`consumeResult` 刷新/关停确认且不依赖 `queryUsing`；`CampusViewModelTest`（39 项）用假远端与假 BLE 客户端走完整登录/绑定/云端与蓝牙控制/项目钱包充值（项目行充值先切项目再开页）/多项目上下文与隔离恢复/双项目余额合并读取/**跨项目账单汇总并在切换项目后保留全部项目账单、点击账单打开 BillDetail 路由**/扫码绑定其他项目设备时后台静默切换/**扫码洗衣机缺少 projectId 时按类型自动切到洗衣饮水吹风项目再绑定**/联网吹风机流程/课表自动本周（含当前学期标记缺失时按首周计算本周）与持久化，以及**一卡通登录后余额/通道加载、密码不落盘、登录失败、20 元→2000 分下单并保留官方支付 URL、离开支付页不重复下单、余额未变保持等待、返回前台余额增加才确认到账、非法金额阻止下单、token 失效与退出登录隔离、支付宝交接后不再显示应用内 WebView 且不重复下单、一卡通账单加载/周期切换/到账后重载、提醒设置持久化/归一化/低余额每日标记、设备别名/置顶持久化与排序、外观配置更新与重置**；`ExpressPickupTest` 验证仅保留淘宝/拼多多/京东待取快递及 QuickJump 深链/包名/回退配置；Robolectric 启动真实 `MainActivity` 验证点击与导航；截图测试驱动真实 ViewModel + 假远端渲染 **30 张**界面（新增一卡通登录、一卡通余额/充值等待、提醒与通知、消费统计浅色/滚动明细、外观与个性化液态玻璃及滚动控件、液态玻璃首页/课表浅色与深色、课表深色日列表；不渲染内置支付 WebView 的真实银行页面）。
- 联网实测：
  - 喜鹊儿学校目录返回 521 所学校；
  - 喜鹊儿登录信封：不存在账号在 `2.6.450` 被版本门拦截，`2.6.452` 通过并返回加密的“账号不存在！”；
  - 喜鹊儿 `getXtgn&xnxq` 返回学期列表结构；
  - 趣智校园 v3 API 可达并返回统一 JSON 错误包。
  - **智慧校园一卡通真实闭环（2026-12-20）**：手机 Chrome（`ykt.slu.edu.cn:8123`）登录取 token → `querycardinfo` 查询余额 → `getChannelListByChannelName H5_PAY` 返回微信/支付宝统一支付 → `bocGateway/recharge` 创建订单 → `epay.slu.edu.cn:1228` 支付平台 → `yunpay.ahrcu.com:8443` 安徽农金云缴费 → `qr.95516.com` 银联二维码 → 用户扫码支付成功 → 再次 `querycardinfo` 确认余额增量与充值金额一致。证明该真实账号余额、下单与到账链路可用；用户随后确认支付宝通道经 `alipays://` 可直接进入支付无需扫码。2.8.1 真机复测微信通道：抓包复现了 `ionic.bundle.min.js` 首屏卡住与 `html/body/ion-nav-view` 高度 0 导致的白屏，加入自动重载与高度适配后页面正常显示「缴费详情」并进入二维码页；微信 8.0.81 拒绝 `weixin://scanqrcode`，`weixin://dl/scan` 打开错误页，故改为自动保存二维码后打开微信；2.9.0 真机补验：使用客户端真实登录态调用 `/api/user/tradeinfolist` 成功显示实际充值/消费记录与收支合计；「保存并打开微信扫一扫」真机自动存图到 `Pictures/SLU校园通` 并进入 `com.tencent.mm/.plugin.scanner.ui.BaseScanUI`（左下角为相册）。测试保存的二维码图片已删除。
  - 趣智旧版 `/settlement/campus/*` 一卡通代理、项目钱包支付宝/聚合与蓝牙三个接口按公开客户端资料实现并通过 MockWebServer 校验，未用真实账号通过旧接口实际支付；洗衣饮水吹风只有支付宝由用户确认。
- 未做真实账号端到端验证：仓库不含账号/令牌；真实开阀、蓝牙开阀/结算、洗衣机启动、联网吹风机启动/结算、多项目余额真实返回值、竖屏扫码、趣智项目钱包真实充值、真实课表拉取与自动本周，以及 2.9.0 上课提醒/设备预计结束提醒/低余额提醒按时间实际弹出、微信扫一扫相册选图完成整笔支付后的到账提示需要你在真机验收。

## 8. 维护入口

| 需要修改的内容 | 位置 |
| --- | --- |
| 趣智 API 域名、客户端版本 | `QzxyApi.BASE_URL`、`QzxyApi.CLIENT_VERSION` |
| 趣智请求头 `Config-Keys` | `QzxyApi.CONFIG_KEYS` |
| 趣智登录/控制/洗衣接口字段 | `QzxyApi.kt` 对应方法 |
| 趣智设备分类与名称清洗 | `QzxyModels.kt` 中 `QzxyDeviceInfo` |
| 开阀/关阀轮询次数与间隔 | `QzxyController.kt` 参数（默认 6×800ms、9×1000ms、结算 6×1000ms） |
| 智慧校园一卡通登录/余额/充值通道/下单与解析（`YktRemote`） | `online/YktApi.kt`（`YktApi`、`YktProtocol`、`YktDefaults`、`YktSession`、`YktBalance`、`YktPayChannel`） |
| 智慧校园一卡通状态与流程 | `CampusUiState.kt`（`YktUiState`）、`CampusViewModel.kt`（`submitYktLogin / refreshYktBalance / loadYktChannels / submitYktRecharge / dismissYktPayment / refreshYktAfterPayment / onYktAppResumed / logoutYkt`）、`Navigation.kt`（`DetailRoute.Ykt`）、`OnlineStore.kt`（`yktSession/yktLastAccount`） |
| 智慧校园一卡通界面与内置支付 WebView/二维码保存 | `ui/screens/YktScreen.kt`（`YktScreen / YktPaymentWebScreen / YktPaymentHelperBar / capturePaymentScreen / savePaymentScreenshot`）、`ui/components/YktSummaryCard.kt`、`HomeScreen.kt`、`LifeScreen.kt`、`CampusApp.kt`（`ON_RESUME`）、`AndroidManifest.xml`（`networkSecurityConfig`、`queries com.tencent.mm`）、`res/xml/network_security_config.xml` |
| 趣智旧版一卡通代理余额/套餐/签名（界面不启用） | `QzxyRecharge.kt`（`QzxyRechargeProtocol`） |
| 项目列表与切换接口 | `QzxyApi.kt` 的 `projects / switchProject`，模型在 `QzxyModels.kt`（`QzxyProject / parseQzxyProjects / QzxyProjectSwitchResult`） |
| 项目切换状态与持久化隔离 | `CampusViewModel.kt` 的 `loadQzxyProjects / switchQzxyProject / devicesByProject`，`OnlineStore.kt` 的 `qzxyProjects / projectDevices / projectSelectedDevices / projectBleSessions` |
| 双项目余额并排显示与后台读取 | `CampusUiState.kt`（`ProjectWalletSummary / projectWallets`）、`CampusViewModel.kt`（`loadProjectWalletSummaries / projectSessions`）、`LifeScreen.kt`（`ProjectBalancesCard / ProjectBalanceColumn / orderProjectsForBalance`）、`HomeScreen.kt` 余额条 |
| 快递取件快捷跳转（淘宝/拼多多待取快递、京东身份码；京东跳 JD App 身份码页） | `ui/ExpressPickup.kt`（`ExpressPickupJump.entries / jump / tryOpenUri / tryOpenApp / JD_IDENTITY_CODE_URL`）、`HomeScreen.kt` 的 `ExpressPickupQuickRow`、`AndroidManifest.xml` 的 `<queries>`、`ExpressPickupTest.kt` |
| 设备跨项目静默采用上下文（无手动切换 UI） | `CampusViewModel.kt` 的 `submitDeviceCode`（设备所属 `projectId` 与当前不同且无活跃订单时调用 `switchProject` 后绑定）、`switchQzxyProject` 保留为底层能力 |
| 项目快捷扫码与竖屏相机 | `QzxyScanner.kt`、`HomeScreen.kt`、`AddDeviceScreen.kt`、`ui/scan/PortraitCaptureActivity.kt`、`AndroidManifest.xml`（portrait） |
| 联网吹风机接口与确认流程 | `QzxyApi.kt` 的 `hairdryerModes`（`/device/mode/list`）与 `startWasher`（`modeOrder`）、`QzxyController.kt` 的 `startHairdryerAndConfirm / refreshHairdryer / stopHairdryerAndConfirm` |
| 联网吹风机状态与页面 | `QzxyModels.kt`（`LifeCategory.HAIR_DRYER / HairdryerOrder / QzxyDownRateResult.modeName`）、`CampusUiState.kt`（`HairdryerUiState`）、`CampusViewModel.kt`（`refreshHairdryer / loadHairdryerModes / startHairdryer / stopHairdryer`）、`HairdryerScreen.kt`、`Visuals.kt`、`HomeScreen.kt`（四卡 2×2） |
| 课表打开/回前台自动定位本周 | `CampusViewModel.kt`（`focusXqeCurrentWeek / refreshXqeTimetable` 首次加载当前周）、`CampusApp.kt`（`ON_RESUME` observer）、`selectTab(MainTab.TIMETABLE)` |
| 充值下单接口与认证字段 | `QzxyApi.kt` 的 `campusCardInfo / rechargeOptions / rechargePackages / createRecharge` |
| 充值签名/通道顺序 | `QzxyRecharge.kt` 的 `sign`、`QzxyRechargeChannel` |
| 项目钱包充值界面与支付拉起（`CampusCardScreen` 标题「钱包充值」，只显示服务端下发渠道；仅充趣智项目钱包，与 `DetailRoute.Ykt` 独立） | `CampusCardScreen.kt`、`CampusViewModel` 的 `rechargeProject / loadRechargeOptions / submitRecharge`、`LifeScreen.kt` 的 `ProjectBalancesCard` 充值按钮；`CampusCardEntry` 不在界面使用 |
| 本地提醒（上课/设备结束/低余额） | `data/ReminderSettings.kt`（`ReminderPlanner`）、`widget/ReminderScheduler.kt`、`widget/ReminderNotifications.kt`、`widget/ReminderReceivers.kt`、`CampusViewModel`（`updateReminderSettings / syncPeriodicFeatures / syncDeviceReminders / maybeNotifyYktLowBalance`）、`AlertsScreen.kt`、`AndroidManifest.xml`（POST_NOTIFICATIONS / RECEIVE_BOOT_COMPLETED / receivers） |
| 一卡通账单与统计 | `YktApi.kt`（`tradeList / parseTradePage / summarizeTrades / tradeMethodLabel`）、`CampusUiState.kt`（`YktTrade` 状态）、`CampusViewModel.kt`（`loadYktTrades / selectYktTradeDays`）、`YktScreen.kt`（`YktBillsCard / YktBillStat / YktTradeRow`） |
| 微信扫一扫直开 | `YktScreen.kt`（`openWechatScanner`：`LauncherUI` + `LauncherUI.From.Scaner.Shortcut=true` + flags `0x14000000`；`saveAndThen` 先保存截图）、`YktPaymentHelperBar` |
| 跨项目账单与账单详情 | `CampusUiState.kt`（`QzxyProjectBill / projectBills / projectBillProjectsLoaded`）、`CampusViewModel.kt`（`loadAllProjectBills`，`syncQzxyData` 合并当前项目账单）、`HomeScreen.kt`/`LifeScreen.kt`/`BillsScreen.kt`（`BillRow(projectName, onClick)`）、`Navigation.kt`（`DetailRoute.BillDetail`）、`BillDetailScreen.kt`、`DetailHost.kt` |
| 蓝牙帧/UUID/分片 | `ble/BleFrame.kt`、`ble/AndroidBleClient.kt` |
| 蓝牙签名与 MAC 换算 | `ble/BleSigner.kt`（`KlcxkjSigner`、`BleSignBuilder`、`MacFormat`、`KlcxkjCrypto`） |
| 蓝牙状态帧与费率/结算数据解析 | `ble/BleModels.kt`（`BleStateParser`、`parseBleDownRateData`、`parseBleUploadResult`） |
| 蓝牙流程与失败上报 | `ble/BleShowerController.kt` |
| 蓝牙权限申请与附近设备扫描 | `ui/BlePermissions.kt`、`screens/AddDeviceScreen.kt`、`ble/BleScanner` |
| 喜鹊儿网关、版本、候选版本 | `XiqueerApi.DEFAULT_GATEWAY`、`APP_VERSION`、`VERSION_CANDIDATES` |
| 喜鹊儿信封密钥与 AES 密钥 | `XiqueerCrypto.kt` |
| 喜鹊儿请求动作/字段 | `XiqueerApi.kt` 的 `terms / periodTimes / weekTimetable` |
| 课表解析与作息回退 | `XiqueerModels.kt` 的 `parseXqeWeek / parseXqeCourse / DEFAULT_XQE_PERIODS` |
| 扫码与设备码解析 | `DeviceCode.kt`、`AddDeviceScreen.kt` |

## 9. 后续路线

1. 真实设备验证与字段微调：确认你所在学校的蓝牙热水器 `realMac`、`macType`、协议帧、短/长状态布局与上传写回；云端设备确认 `isBle`、`smallTypeId`、`isHaier`。
2. 真实充值验证：趣智项目钱包确认学校开通的 `payWay`、套餐、支付宝拉起与到账；智慧校园一卡通已确认支付宝直接拉起与微信「保存→打开微信扫一扫」路径，下一步在真机用相册选图完成一次整笔支付并确认返回自动到账；同时验收本地上课/设备/低余额提醒的实际触发。
3. 蓝牙扩展：待协议资料充分后再评估蓝牙饮水机/洗衣机；当前不支持。
4. 学分/成绩模块：在生活、一卡通与课表稳定后再评估接入喜鹊儿成绩接口。
5. 未来可选：推送通知、课表变动提醒、蓝牙后台连接；桌面小组件已于 2.9.1 按用户要求移除，后续需要时再加回。
6. 发布准备：Release 签名、R8 规则核对（支付宝 SDK 与 BouncyCastle 注意 keep 规则）、隐私政策与第三方开源声明页面、App 备案。

## 10. 2.10.0 六项功能实现（P1–P6）与 2.10.1 液态玻璃修复

> **2.10.1 液态玻璃修复**：真机上 Material3 `Surface`（透明 color）叠加 `shadowElevation`，以及把 `.shadow()` 放在玻璃背景之前时，会在高透明度卡片/悬浮底栏内部产生矩形亮块。修复方式：玻璃分支的 `CampusCard` 与 `CampusBottomBar` 将 Surface 的 `shadowElevation` 固定为 0 且不再给 `liquidGlassSurface` 传递阴影，`liquidGlassSurface` 本身只绘制渐变底、内高光与镜面描边；实体（SOLID）卡片继续保留原有 1.5dp 阴影，默认外观不变。真机复测用户在低不透明度+高透明度设置下，账号卡片、偏好卡片与悬浮底栏矩形亮块消失。另修正柔雾磨砂模式下不透明度滑块显示值与实际 0.45–0.94 区间不一致的问题，可读性提示仅在非 SOLID 且背景透明时提示。

> **2.10.3 标签页切换性能优化**：实测 debug 包切换每页会出现 1 帧 65–93ms 的 UI 线程长帧；2.10.2 的 `AnimatedContent` 滑入滑出会同时组合两个含玻璃与背景的重页面，导致用户体感更卡，已移除该方案。现行实现：`MainScaffold` 用 `key(currentTab)` 仅组合目标页，旧页立即移除；新页用 `animateFloatAsState(tween(170, EaseOut))` 驱动 `Modifier.offset { }` 的轻量 placement 位移（16dp，方向由 Tab order 决定），不做整屏 `graphicsLayer` 透明度混合、不逐帧重组页面内容；`SaveableStateProvider(tab.name)` 保留滚动位置。`CampusApp` 拆成只订阅 `(themeMode, appearance)` 的 `ThemeSnapshot` 外层与收集完整状态的 `CampusAppShell`，`CampusBackdropSurface` 改为无参 `BoxScope` 扩展，因此 Tab 变化不再触发主题与背景照片层重算。`app/build.gradle.kts` 的 release 变体复用 debug 签名（可直接 `adb install -r` 覆盖，保留数据），`isMinifyEnabled=false`、非 debuggable，真机 gfxinfo 对比（8 次切换）：debug 95th 61–77ms / release 95th 约 36ms、90th 约 20ms，janky frames 约 6.25%。仍为个人侧载包，不是正式发布签名。

1. **P1 明日早课预告**：`domain/TimetablePreview.kt` 的 `buildTomorrowPreview(...)` 为纯 Kotlin 函数，输入 `today/now/isBound/currentWeek/maxWeek/currentTermCode/currentWeekLoaded/currentWeekData/nextWeekCache`，输出 `TomorrowPreview(date, weekday, targetWeek, courses, earliestCourse, isNextWeekNotLoaded)`。触发条件：当前周已加载且已绑定；今日无课需 `now >= 12:00`，今日有课则全部 `endTime <= now`；明日有课才展示，周日读取同 term 的 `nextWeekCache`（周次=currentWeek+1），缺缓存返回 `isNextWeekNotLoaded=true`，最后一周不越界。`CampusViewModel.prefetchNextWeekForPreview()` 仅在周日且当前周已加载时静默拉取下一周，失败忽略；`openTimetableDay(week, day)` 先 `selectTab(TIMETABLE)` 再切换目标周/日。首页 `TodayHero` 增加半透明胶囊、`TomorrowPreviewGroup` 最多显示前 2 节 + 查看完整课表。
2. **P2 设备备注名与置顶**：`OnlineStore.loadDeviceAliases/saveDeviceAliases`、`loadPinnedDeviceMacs/savePinnedDeviceMacs` 使用 `slu_online_prefs` 的 `device_aliases_json` / `pinned_devices_json`；键为 `QzxyDeviceInfo.normalizeMac` 后的 MAC。`QzxyUiState.deviceLabel(device)` 与 `orderedDevicesFor(category)` 为展示层统一入口。`CampusViewModel.renameDevice(device, alias)` 去除首尾/合并空白并截断 18 字，空串或等于原显示名时移除别名，持久化并提示「已更新设备备注」；`togglePinDevice` 切换置顶。别名/置顶在退出登录（`logoutQzxy`）后保留在状态与 prefs，解绑设备不删除。弹窗组件 `ui/components/DeviceAliasDialog.kt` 提供输入、原名、恢复默认、置顶切换；LifeScreen/BoundDeviceRow、LifeServiceCard、LifeDeviceScreen/WasherScreen/HairdryerScreen 的 chips、Hero、确认弹窗与首页 QuickLifeCard 均使用 `deviceLabel`/`orderedDevicesFor`。
3. **P3 消费统计**：`domain/SpendingAnalytics.kt` 定义 `SpendingSourceFilter`（全部/一卡通/趣智生活）、`SpendingPeriod`（7/30/90 天）、`SpendingCategorySlice`、`DailySpendingPoint`、`SpendingSummary`、`QzxySpendingEntry`、`MonthlyBudgetProgress`。`summarize()` 将趣智账单金额（元→分，`roundToLong`）与一卡通有符号分交易归一化为记录，按 `today.minusDays(days-1)..today` 过滤；一卡通正数为收入不计支出；分类规则见 `classifyQzxy/classifyYkt`；`dailyPoints` 为完整逐日序列，`chartBuckets()` 负责 7 日逐日、30 日按周、90 日按月聚合；`monthlyBudgetProgress()` 只统计自然月支出。`OnlineStore.loadMonthlyBudgetYuan/saveMonthlyBudgetYuan` 存 `monthly_budget_yuan`；`CampusUiState.monthlyBudgetYuan` 与 `CampusViewModel.setMonthlyBudget` 接入。`SpendingStatsScreen` 使用 `DetailScaffold`，无图表库依赖，Canvas 柱图使用 `animateFloatAsState(tween(240, EaseOut))` 有限动画、圆环 `drawArc` 带 2° 间隙，预算进度条使用有限动画；页面滚动容器带 `testTag("spendingScroll")` 供截图使用。
4. **P4 主题色**：`data/AppearanceModels.kt` 定义 `ThemePalette`（COBALT 默认、DYNAMIC、EMERALD、CORAL、IRIS、ROSE、SLATE）、`GlassStyle`、`TimetableViewMode`、`TimetableAppearance`、`AppearanceConfig`，均带 `normalized()` 与 JSON 编解码。`ui/theme/Theme.kt` 保留 COBALT 的原始 `LightColors/DarkColors` 不变，其他预设通过 `makePresetScheme` 手工 tokens+派生中性容器色温；`SLUCampusTheme(darkTheme, appearance = AppearanceConfig(), content)` 在 API 31+ 且 `DYNAMIC` 时使用 `dynamicLightColorScheme/dynamicDarkColorScheme`，低版本回落 COBALT；`LocalAppearanceConfig` 下发全应用。`Color.kt` 的 `heroBlueGradient()`/`heroProfileGradient()` 对 COBALT 保持原精确色值，其他预设与动态主色生成协调渐变；业务语义渐变保持。
5. **P5 背景与液态玻璃**：`data/BackgroundImageStore.kt` 提供 `importImage(context, uri, slot)`（`PickVisualMedia` 选图；API 28+ `ImageDecoder` 自动纠正方向并限长边 1800px，API 26–27 `BitmapFactory` + `ExifInterface` 旋转/翻转 + 缩放；JPEG quality 88 写 `files/backgrounds/<slot>_<timestamp>.jpg`，删除同槽旧 jpg）、`isUsablePath`（canonical path 必须在 `files/backgrounds` 内）、`loadBitmap`（`LruCache<String, ImageBitmap>(3)`）、`blurredVariant`（API<31 低分辨率 360px + 3 次盒式模糊、`LruCache` 2）；Compose `rememberBackgroundBitmap(path)` / `rememberBlurredBitmap(path)` 在 IO 解码。`ui/components/LiquidGlass.kt` 提供 `PhotoBackdropLayer(path, scrimAlpha, blurDp, baseColor, topScrim)`、`CampusBackdropSurface()`（根布局最底层）、`Modifier.liquidGlassSurface(shape, solidColor, solidBorderColor)`：SOLID 原样，FROSTED `solidColor.copy(alpha=opacity.coerceIn(.45,.94)) + 1dp border`，LIQUID_GLASS 双色半透明渐变底 + `SpecularRim` 1.25dp 渐变描边 + 顶部 18dp 内高光带。`Common.kt` 的 `CampusCard`、`HeroCardContainer`、`DetailScaffold`（`opaqueBackground` 供支付页保持纯白不透明）、`InfoNote` 接入；`CampusBottomBar` 在背景图+非 SOLID+`bottomBarGlassEnabled` 时浮起为玻璃圆角条；`CampusApp` 根 Box 放置 `CampusBackdropSurface` 并把主 `Scaffold.containerColor` 设为透明；`YktScreen` 的内置支付 WebView `DetailScaffold` 传 `opaqueBackground = true`。`PersonalizationScreen`（路由 `DetailRoute.Personalization`）提供 204dp 实时预览、深浅/配色/质感/滑块/背景选图与清除/可读性提示/恢复默认；Profile 的「外观模式」入口改为「外观与个性化」。
6. **P6 课表外观**：`TimetableAppearanceControls`（共用控件）与 `TimetableAppearanceSheet` 被课表页右上角调色板按钮调用，也嵌入 `PersonalizationScreen` 的「课表外观」区。`TimetableScreen` 有效背景 = `timetable.customBgImagePath ?: if (timetable.inheritGlobalBg) appearance.globalBgImagePath else null`，并用 `BackgroundImageStore.isUsablePath` 校验；有背景时在本地层渲染 `PhotoBackdropLayer`（遮罩/模糊）并使页头、星期表头、网格容器半透明，底栏可浮起玻璃；无背景回退原有纯色布局。`cellHeight = timetable.gridCellHeightDp.dp` 替代固定 `GridCellHeight`；`visibleDays` 在 `showWeekend=false` 且周末无课时为 1..5，否则 1..7（周末有课自动显示并提示）；`CourseBlock` 通过 `courseOpacityFactor()` 让默认 `courseCardAlpha=0.92` 精确映射到原来的 alpha（零回归），其余控制圆角/教师/玻璃描边；视图切换使用内层 `AnimatedContent` + `CampusMotion.stateCrossfade()` 在周网格与 `DayAgendaContent`（大字起止时间、节次、地点、教师、周次）间有限动画切换。

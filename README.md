<p align="center">
  <img src="assets/rear_charge_icon.png" width="88" alt="背屏充电图标">
</p>

<h1 align="center">背屏充电 · Rear Charge</h1>

<p align="center"><strong>简体中文</strong> | <a href="README.en.md">English</a></p>

<p align="center">让小米手机的背屏成为一块可自定义的充电仪表盘。</p>

<p align="center">Shizuku 免 Root · Root 直接授权 · LSPosed · 双摄圆环 · 温度提醒</p>

<p align="center">
  <a href="#版本更新">版本更新</a> ·
  <a href="#效果预览">效果预览</a> ·
  <a href="#安装与使用">安装与使用</a> ·
  <a href="docs/BUILDING.md">构建指南</a> ·
  <a href="docs/UPSTREAM.md">项目来源</a>
</p>

**Rear Charge** 是基于 MRSS 背屏控制能力改造的 Android 充电应用，提供独立的主屏电池仪表盘与背屏充电页。插电触发显示、拔线退出；开启常亮后，在正面锁屏时维持或恢复背屏充电页。

当前正式版 **1.3.8（构建号 2026）**。[下载 ARM64 安装包](https://github.com/NiToot/RearCharge/releases/download/v1.3.8/RearCharge-1.3.8-arm64.apk) · [更新说明](docs/RearCharge-1.3.8-更新说明.md) · [三种背屏控制方式](docs/RearCharge-1.3.8-背屏控制方式.md)

适用于带背屏的小米 17、18 系列机型。双摄圆环以小米 17 Pro 的实机位置为基准，其他机型可在背屏上微调。实际显示和锁屏恢复能力取决于机型、系统版本和后台设置。

## 版本更新

### [v1.3.8](https://github.com/NiToot/RearCharge/releases/tag/v1.3.8) · 背屏圆环调试与三种控制方式

同一个 APK 支持 Shizuku、Root 直接授权和内置 LSPosed 模块。可直接在背屏上移动两个圆环、单独调整半径。新增定时预设和充电页进退场动画，修复水位与圆环配色保存问题，以及监测服务重建后倒计时状态丢失的问题。

### [v1.3.7](https://github.com/NiToot/RearCharge/releases/tag/v1.3.7) · 背屏显示与外观

新增背屏定时关闭和遮挡暂停，定时结束后移开遮挡也不会重新点亮。加入随电量和倾斜变化的满屏水位，以及显示电量、温度和实时功率的双摄圆环。「关于」页支持保存微信或支付宝赞赏码。

### [v1.3.6](https://github.com/NiToot/RearCharge/releases/tag/v1.3.6) · 锁屏恢复

改善锁屏时重新插电后的背屏恢复，修复短暂显示计时和监测服务停止后无法重试的问题。首页新增实际显示状态、重试和应用设置入口。

### [v1.3.5](https://github.com/NiToot/RearCharge/releases/tag/v1.3.5) · 自适应曲线预览

将功率曲线嵌入实时瓦数下方，按最近两分钟的有效采样自动调整显示范围。采样中断时断线，稳定读数显示为平线。

### [v1.3.4](https://github.com/NiToot/RearCharge/releases/tag/v1.3.4) · 背屏充电预览

通过 Shizuku 实现免 Root 插电显示和拔线退出。提供三套单页布局、自定义 RGB 配色，以及电池端功率、预计充电时间和温度提醒。

## 效果预览

图中使用演示数据，由应用界面代码绘制。背屏附加效果按小米 17 Pro 的镜头位置预览。部分截图沿用 1.3.7 版界面。

### 满屏水位与双摄圆环

![背屏充电数据叠加蓝色水位和双摄圆环](docs/images/rear-effects-1.3.7.png)

### 背屏定时与遮挡暂停

<p align="center"><img src="docs/images/rear-controls-1.3.7.png" width="370" alt="主屏背屏控制里的遮挡开关和定时关闭选项"></p>

| 功率趋势与高温提醒 | 环形电量 |
| --- | --- |
| ![温度偏高时，状态和温度变为橙色](docs/images/rear-temperature.png) | ![环形电量与单页充电参数](docs/images/rear-ring.png) |

### 主屏电池仪表盘

<p align="center"><img src="docs/images/dashboard.png" width="340" alt="主屏电池仪表盘演示界面"></p>

## 功能

| 功能 | 说明 |
| --- | --- |
| 插电自动显示 | 通过当前选定的方式控制背屏。拔线后关闭充电页，重置本次统计 |
| 充电期间常亮 | 复用已准备的背屏任务，正面锁屏后尝试恢复；短期重试超时后等待系统事件，避免持续唤醒；关闭时为约 8 秒短暂显示 |
| 定时关闭 | 选择 5、10、15、20、30、45、60 分钟预设，也可输入分钟数或按 1 分钟调整。「设为默认」只保存时长，插电后点「开始计时」才启动 |
| 遮挡暂停 | 后置接近检测可用时，充电中遮挡暂停、移开恢复。独立开关默认关闭，定时到期优先 |
| 运行状态 | 首页分别显示控制方式的连接状态和充电页的显示状态，提供重新检查、重试背屏显示与应用设置入口 |
| 单页参数 | 功率、电量、温度、电流、电压、峰值、3 秒均值、已充时长、预计充满 |
| 可选外观 | 功率趋势、环形电量。升级后可沿用已选的大字速读外观，直到主动切换 |
| 背屏效果 | 满屏水位和双摄圆环都是独立附加效果。水位随电量和倾斜变化，静置时轻微起伏。水位、圆环支持自定义配色和恢复默认 |
| 圆环调试 | 在「背屏外观」的「附加效果」中开启「双摄圆环」，点「圆环调试」。在背屏上点按或长按方向键移动双环，也可分别调整上环、下环的位置和半径，点「应用」保存 |
| 自定义 | 显示项、字号、即时 / 3 秒 / 5 秒功率、RGB / HEX 配色；各方案独立保存 |
| 功率曲线 | 嵌入瓦数下层的两分钟曲线，自动缩放、淡色填充与末端标记；无边界数字和网格线，数据缺失时断线 |
| 预计充满 | 有效系统值优先；缺失时按本次电量增长估算，明确标注来源 |
| 温度联动 | 背屏、主屏提示与系统通知联动；可调整阈值及测试通知 |
| 支持 RearCharge | 从首页右上角「关于」进入，切换微信赞赏或支付宝，保存当前选中的原始二维码图片 |

主屏只保留电池相关功能；上游的应用投放、DPI 调整、录屏和通知转发入口不在本应用的使用流程中。已有的部分底层代码仍保留在仓库中，便于追溯来源。

## 安装与使用

GitLab 同步仓库：[yodo.nitoot/RearCharge](https://gitlab.com/yodo.nitoot/RearCharge)，提供[版本及 APK 下载](https://gitlab.com/yodo.nitoot/RearCharge/-/releases)。源码、标签与发布附件通过 [GitHub Actions](https://github.com/NiToot/RearCharge/actions/workflows/sync-gitlab.yml) 单向同步；触发方式、凭据维护及限制见[同步说明](docs/GITLAB_SYNC.md)。

从 [1.3.8 正式版发布页](https://github.com/NiToot/RearCharge/releases/tag/v1.3.8)下载 `RearCharge-1.3.8-arm64.apk`、对应源码与校验记录。原签名用户直接覆盖安装可保留设置。也可按[构建指南](docs/BUILDING.md)自行构建。

三种方式共用一个 APK。在首页「背屏控制方式」选一种，检查通过并保存后才切换。切换失败会保留原有的有效连接。

| 方式 | 首次启用 |
| --- | --- |
| Shizuku（默认，免 Root） | 安装并启动 [Shizuku](https://github.com/RikkaApps/Shizuku)，回到首页点「申请 Shizuku 授权」 |
| Root 直接授权 | 已 Root 的设备点「申请 Root 权限」，在管理器中确认。连接断开后需手动重新申请 |
| LSPosed | 需 Android 14 及以上和支持现代 Xposed API 101 的框架。停用旧独立模块，启用内置模块「背屏充电」，作用域只勾选「背屏中心」(`com.xiaomi.subscreencenter`)。重启手机后回到首页点「检查模块并切换」 |

Root 和 LSPosed 方式均无需启动 Shizuku，LSPosed 也无需另装模块包。详见[启用与排查指南](docs/RearCharge-1.3.8-背屏控制方式.md)。

1. 在系统应用设置中允许「锁屏显示」，将省电策略设为「无限制」，检查后台弹出界面和自启动设置。开启「插电自动显示」，需要正面锁屏后持续显示时再开启「充电期间常亮」。
2. 在「背屏控制」设置定时或开启遮挡暂停。在「背屏外观」调整版式、水位和圆环。更改或恢复默认配色后点「应用」保存。
3. 插电检查读数，再按电源键锁住正面屏幕，确认背屏继续更新。拔线确认退出。若同时使用原版 MRSS，请关闭其中的充电动画，避免争用背屏。
4. 手机重启后，使用 Shizuku 的用户需重新启动该服务。其他用户在首页检查所选方式的连接状态。

重启、强行停止或系统回收背屏任务后，请解锁打开应用重新准备。仅有常驻通知并不代表背屏已显示；可查看主屏运行状态并点击重试。应用不会强制抢占其他背屏应用。

曲线的纵轴会自动变化；比较绝对功率时应以瓦数读数为准。稳定功率不会被画成虚假的大幅波动。

## 读数说明

- **功率来自电池端**：由系统电流、电压计算，显示大小，不等同充电器输入功率。充电状态使用系统状态，避免把厂商返回的负电流误判为放电。
- **校准只影响显示**：倍率默认 1.00；电芯数仅作手动备注，不自动倍乘或按机型猜测。
- **预计时间有来源**：有效值显示「系统预计充满」；备用计算显示「预计充满（估算）」。样本不足显示「估算中」，不会刚插电就编造分钟数。估算需完整百分比边界后的至少 2 个百分点增长，以及不少于 60 秒的观察跨度。
- **温度是电池温度**：默认 45°C 持续 10 秒触发提醒，可设为 35–60°C；降至阈值以下至少 2°C 持续 30 秒解除。提醒不会修改系统温控或自动断电。
- 读数可能因系统接口缺失而不可用。关闭通知权限或系统结束监测服务，会影响通知和后台功能。

## 开发与测试

构建环境：Flutter **3.32.8**、Dart **3.8.1**、JDK **17**、Android SDK **35**、NDK **27.0.12077973**。完整配置、签名和预览生成步骤见[构建指南](docs/BUILDING.md)。

```sh
flutter pub get --enforce-lockfile
flutter analyze --no-pub
flutter test --no-pub
pwsh -File scripts/Test-Core.ps1
flutter build apk --release --split-per-abi --target-platform android-arm64 --no-pub
```

Windows PowerShell 可直接运行 `./scripts/Test-Core.ps1`。APK 输出到 `build/app/outputs/flutter-apk/app-arm64-v8a-release.apk`。

发布附件中的校验记录提供 SHA-256。自动化测试与构建结果见 [GitHub Actions](https://github.com/NiToot/RearCharge/actions/workflows/build.yml)。实机复测步骤见[三种控制方式验收要点](docs/RearCharge-1.3.8-背屏控制方式.md#真机验收要点)。历史记录见 [1.3.7 使用说明](docs/RearCharge-1.3.7-使用说明.md)和 [1.3.4 验证记录](docs/charging-1.3.4-validation.md)。

```text
lib/                        主屏仪表盘、外观设置及预览
android/app/src/main/        原生背屏显示、控制方式切换、电池会话
android/lsp/                 内置 LSPosed 模块及编译期 API
android/rear-api/            主应用与模块的通信接口
assets/                     应用图标
scripts/                    本地构建与 Java 测试
test/                       Flutter 测试
tests/                      Java 逻辑测试及 Android 桩
docs/                       使用、构建、来源、许可及验证说明
docs/images/                中英文 README 共用的示例效果图
.github/                    GitHub Actions 与贡献指南
README.md / README.en.md    中文 / English 项目入口
```

## 借鉴项目与致谢

| 项目 | 在本项目中的作用 |
| --- | --- |
| [MiRearScreenSwitcher（MRSS）](https://github.com/AntiOblivionis/MiRearScreenSwitcher) | **代码基础**。继承其背屏控制、Shizuku 服务及部分生命周期处理；本项目基于 V3.3.2 对应工作基础继续改造 |
| [ChargeMeter](https://github.com/123xxss/ChargeMeter) | **设计与展示思路参考**。参考充电功率大字、电流 / 电压 / 温度 / 峰值和曲线的组织方式；本项目的数据处理规则以本文说明为准 |
| [Shizuku](https://github.com/RikkaApps/Shizuku) / [Shizuku API](https://github.com/RikkaApps/Shizuku-API) | 默认控制方式。用户授权后可免 Root 控制背屏 |
| [libxposed API](android/lsp/libs/README.md) | 内置模块的编译期接口，运行时由 LSPosed 提供 |
| [Flutter](https://github.com/flutter/flutter) | 主屏界面、设置与预览框架 |

感谢 MRSS 作者 **AntiOblivionis**、原项目测试与协作者，以及上述项目的维护者。详细来源、基线提交和许可链接见 [UPSTREAM.md](docs/UPSTREAM.md)。本项目是独立的派生项目，与小米及上述项目均无官方合作或背书关系。

## 许可与参与

沿用 **GPL-3.0**，详见 [LICENSE](LICENSE)。保留上游版权说明；第三方依赖与历史资源的权属见[来源说明](docs/UPSTREAM.md)及[第三方许可声明](docs/THIRD_PARTY_NOTICES.md)。

欢迎提交 Issue 和 Pull Request。反馈时请附设备型号、HyperOS / Android 版本、应用版本、所选背屏控制方式、连接状态和复现步骤。请先移除日志中的个人信息。参见[贡献指南](.github/CONTRIBUTING.md)与[版本发布步骤](docs/BUILDING.md#发布版本)。更新功能或限制时，请同步中英文 README。

# 跑跑小狼 · Paopao Wolf

DG-LAB Coyote 3.0 的跑步疲劳控制器：**原生 Android**。

> **非官方项目，与 DG-LAB 无关。18+。电击设备，风险自担。**
> 使用前请先读 [安装与安全说明](android-app/README-安装说明.md)。

## 功能

- 连接 Coyote 3.0（V3，`47L121`），BLE 直连；自动连接 + 设备列表手动选择
- 原生前台服务 + 部分唤醒锁：息屏继续；锁屏显示运行界面
- 流程：就位 → 静止校准 → 等待起跑（按钮）→ 起步校准 → 正式跑步
- 判定：GPS 速度 + 步频；停下输出停止强度，掉速输出减速强度
- 固定 / 随机强度；随机停止强度按上限 80% 均值的截断正态，减速 = 停止 × 减速强度%
- 疲劳衰减：每次减速把速度 / 步频阈值各降 1.5%，下限 55% / 60%

### 模式（设备卡下方）

- **判定**
  - 一般：训练时长结束后不再判定停下和掉速
  - 严格：训练时长结束后依旧判定停下和掉速
- **结束惩罚**
  - 关闭：三次确认的减速惩罚保留；提前结束和停止都没有惩罚
  - 开启：三次确认的减速惩罚保留；时长满后没有结束惩罚，提前结束接受惩罚
  - 地狱：结束后前 60 秒、或超出分钟数为 3 的奇数倍时不罚提前结束；停止仍按超出分钟赌博

### 结束：三次确认

- 点「结束」或长按屏幕 2 秒 → **第一次确认**，5 秒倒计时；不确认就继续跑
- 确认 → **减速惩罚 `2 + 尝试次数` 秒** → 随机 3–10 秒 → **第二次确认**
- 第二次确认和第一次一样：确认再接受一次减速惩罚，5 秒不确认就继续跑
- 第三次确认：显示惩罚强度和最短时长，确认后按模式结算
  - 关闭：直接结算
  - 开启：接受 `(max(剩余秒数 / 30, 10) + 停止强度) × 尝试次数` 秒停止惩罚后结算
  - 地狱：结束后前 60 秒或超出分钟数为 3 的倍数时无提前结束惩罚，否则按超出分钟结算
- **尝试次数**跨结束尝试累计，只在本次训练结束时清零
- 跑步中不显示倒计时；超时后运行页每分钟一条记满的进度条

### 其它

- 结算：距离 / 均速 / 均步频 / 减速 / 停止；GPS 轨迹（无地图），按速度 / 步频染色，5 秒播放
- 内置官方 16 条波形 + 连续
- 通知栏「结束」会打开 App，让你走三次确认，不再直接结束

## 界面

| 控制 | 起跑 |
|---|---|
| ![控制页](docs/screenshots/control.jpg) | ![起跑页](docs/screenshots/hold.jpg) |

| 运行 | 结算 |
|---|---|
| ![运行页](docs/screenshots/running.jpg) | ![结算页](docs/screenshots/summary.jpg) |

## 仓库结构

```
paopao-wolf/
├── android-app/                    # 原生 Android
│   ├── src/com/paopao/wolf/        # Engine / CoyoteBle / RunService / MainActivity / Wave / SensorHub / Cues
│   ├── res/                        # 图标（自适应 + 48–192 mipmap）
│   ├── test/                       # JVM 单测（Engine / Wave）
│   ├── AndroidManifest.xml
│   ├── build.sh
│   └── README-安装说明.md
├── LICENSE
├── THIRD_PARTY.md
└── README.md
```

## 下载

- APK：见 [Releases](../../releases)
- 安装 / 使用 / 排错：[android-app/README-安装说明.md](android-app/README-安装说明.md)

## 从源码编译 Android

需要 JDK 17+ 和 Android SDK（build-tools 34 + platform 35）。

```bash
sdkmanager "build-tools;34.0.0" "platforms;android-35"

export BT="$ANDROID_HOME/build-tools/34.0.0"
export AJ="$ANDROID_HOME/platforms/android-35/android.jar"

bash android-app/build.sh
# 产物：android-app/out/paopao-wolf.apk
```

图标资源在 `android-app/res/`，`build.sh` 会用 `aapt2 compile` + `link` 一起打包。

## 测试

Android 引擎：

```bash
cd android-app
mkdir -p out-test
javac -encoding UTF-8 -d out-test test/android/os/SystemClock.java src/com/paopao/wolf/Engine.java test/EngineTest.java
java -cp out-test EngineTest
```

真机：

- 已在 Android 手机上安装、连接、跑过基础流程（v1.1）
- v1.2 的「模式、三次确认、超时进度条、图标」需要你在真机上再回归一遍
- 未在平板、模拟器、其它品牌 ROM 上系统测试

## 已知限制

- 只支持 Coyote 3.0（`47L121`）；V2（`47L120` / `D-LAB ESTIM`）暂不支持
- 需要 Android 8.0+；国产 ROM 需要电池白名单
- 结算轨迹需要 GPS 位置；室内 / 跑步机没有轨迹
- 不同 ROM 的权限 / 电池策略可能仍需调整
- 语音依赖系统 TTS；没有 TTS 或静音时只有震动

## 许可

- **源代码：MIT** — 见 [LICENSE](LICENSE)
- **官方 16 条波形：非商业**，不在 MIT 授权范围内 — 见 [THIRD_PARTY.md](THIRD_PARTY.md)
- 商用：替换官方波形，或联系 DG-LAB 取得授权

## 商标

“DG-LAB”“Coyote” 是其权利人的商标。本项目是非官方项目，与 DG-LAB 没有隶属或背书关系，不使用官方 logo。

## 安全

- **18+**；电击类设备，按设备说明书使用
- 不是医疗器械；有心脏起搏器、癫痫、皮肤破损等情况不要使用
- 手边保留设备的实体电源 / 开关；任何不适立即关机
- 强度上限会写进设备（BF 包），但不要依赖软件作为唯一保护
- 遵守你所在地区的法律

## 创意与代码来源

- 创意：豆包
- 代码：DeepSeek V4.1 Flash

## 致谢

- **创意来自豆包，感谢豆包带来的超级折磨**
- DG-LAB 公开的蓝牙协议和官方波形
- Android SDK

## 免责声明

本项目按“现状”提供，不提供任何明示或暗示的担保。使用本软件造成的任何伤害、损失或法律后果由使用者自行承担。

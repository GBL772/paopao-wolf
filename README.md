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
- 倒计时结束只停止判定，不提醒、不结算；手动结束才结算
- 结算：GPS 轨迹（无地图），按速度 / 步频染色，5 秒播放（每段用时按实际速度分配）
- 内置官方 16 条波形 + 连续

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
│   ├── test/                       # JVM 单测（Engine / Wave）
│   ├── AndroidManifest.xml
│   ├── build.sh
│   └── README-安装说明.md
├── docs/screenshots/               # 界面截图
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
# 用 Android Studio 的 SDK Manager，或 commandline-tools：
sdkmanager "build-tools;34.0.0" "platforms;android-35"

export BT="$ANDROID_HOME/build-tools/34.0.0"
export AJ="$ANDROID_HOME/platforms/android-35/android.jar"

bash android-app/build.sh
# 产物：android-app/out/paopao-wolf.apk
```


## 测试

Android 引擎：

```bash
cd android-app
mkdir -p out-test
javac -encoding UTF-8 -d out-test test/android/os/SystemClock.java src/com/paopao/wolf/Engine.java test/EngineTest.java
java -cp out-test EngineTest
```

## 已知限制

- 只支持 Coyote 3.0（`47L121`）；V2（`47L120` / `D-LAB ESTIM`）协议不同，控不了
- 需要 Android 8.0+；国产 ROM 需要电池白名单
- 结算轨迹需要 GPS 位置；室内 / 跑步机没有轨迹
- 已在真机上实测；不同 ROM 的权限 / 电池策略可能仍需调整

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

- DG-LAB 公开的蓝牙协议和官方波形
- Android SDK

## 免责声明

本项目按“现状”提供，不提供任何明示或暗示的担保。使用本软件造成的任何伤害、损失或法律后果由使用者自行承担。

# 第三方内容与许可

本仓库的 **源代码** 以 MIT 许可发布（见 [LICENSE](LICENSE)）。
但仓库里包含以下第三方内容，它们 **不在 MIT 的授权范围内**，请分别遵守各自的条款。

---

## 1. DG-LAB 官方波形（16 条）

- **来源**：`dungeonlab-open/dglab-websocket-simple` 的 `expectedV3` 数据
  - https://github.com/dungeonlab-open/dglab-websocket-simple
  - 参考：https://github.com/dungeonlab-open/dglab-bluetooth-protocol
- **出现在**：
  - `android-app/src/com/paopao/wolf/Wave.java`
- **权利**：© DG-LAB
- **条款**：官方仓库写明

  > 未经授权，请勿将本内容用于任何商业用途。如有商业合作需求，请联系我们。

  （English: *Please do not use this content for any commercial purposes without authorisation.*）

- **结论**：
  - 可以随本项目用于 **非商业** 用途；
  - **商业使用需要 DG-LAB 授权**；
  - 本仓库的 MIT 许可 **不覆盖** 这 16 条波形的数据。

- 如果你要商用：把 `Wave.java` / 网页里的官方波形替换成你自己的，或联系 DG-LAB。
- 如果你是权利方，希望移除这些数据：请开 issue，我会删除。

---

## 2. Android SDK（Apache-2.0）

- Android SDK 以 Apache-2.0 发布。

---

## 3. 商标

- “DG-LAB”、“Coyote” 是其权利人的商标。
- 本项目是 **非官方** 项目，与 DG-LAB 没有隶属或背书关系。
- 仓库和 App 中不使用官方 logo；对设备名称的使用仅为描述性说明。

---

## 4. 字体

- 设计稿与 App 使用系统字体栈，不包含需要单独授权的字体。

## 5. 图标

应用图标中的跑步小人姿态参考 Material Icons 的 `directions_run`：

- © Google, Material Design Icons
- Apache License 2.0：https://www.apache.org/licenses/LICENSE-2.0
- 来源：https://github.com/google/material-design-icons

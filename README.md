# 卡密管家（CardManager）

小米 14 上使用的本地卡密管理 App：批量导入 A/B 两种卡密，一键生成发货文案并复制，自动扣减库存，保留发货历史与文案快照。完全离线，不需要联网权限。

- 包名：`com.example.cardmanager`
- 版本：1.5.2（versionCode 20）
- 最低系统：Android 8.0（minSdk 26）
- 目标：Android 15（targetSdk 35），已在 400×890dp / Android 15 模拟器上验证；小米 14 真机安装见「已知限制」
- 安装包：运行 `./gradlew :app:assembleRelease`，产物为 `app/build/outputs/apk/release/app-release.apk`。

### 1.5.2 更新

- 支持逐行导入 `卡密----2026/12/5 13:29:05`，分别保存卡密与这一张的到期时间，精确到秒；粘贴和 TXT 共用解析规则。
- 行内到期时间优先；没有行内时间的卡密沿用上方默认设置。重复判断只按卡密本身，不把时间拼进卡密。
- 格式错误、已过期时间或同一卡密的冲突到期时间，会显示具体行号并拒绝整批导入；已有库存不会被覆盖。

### 1.5.1 更新

- 导入改为全屏页，到期时间固定在输入区上方，键盘弹起仍可见；导入草稿和到期设置支持页面重建。
- 到期时间支持直接粘贴 `到期 2026/12/5 13:29:05`，精确到秒，保留日历选择；同一入口用于整批导入、批量修改和单张修改。
- 库存页新增明显的「批量管理」入口，可选择当前类型待取出/已过期卡密，统一修改或取消有效期，或批量删除；两类操作均再次确认范围与数量。
- 批量操作会在事务内重新检查所有卡密的类型和状态；发送中/已发货不可批量修改或删除，状态变化则整批拒绝，不会部分执行。
- 编辑文案以中文自动标签显示，不再直接暴露变量代码。只修改普通文字即可，原始模板和已有历史不变。
- 单次导入最多 64,000 个字符；过大文件或粘贴会明确拒绝而非截断，避免页面重建丢失导入草稿。

### 1.5.0 更新

- 出库和库存页将有可用库存的类型排在前面，同组保持原顺序，不打断当前选择。
- 粘贴或 TXT 导入时可设置整批卡密的固定到期日期与时间；长按卡密可修改或取消有效期。
- 库存列表显示到期时间和倒计时，剩余 24 小时内高亮。已过期的待取出卡密不计入可用库存，不会被新取出，也不会被自动删除。
- 数据库 v5 → v6 只增加有效期字段。旧卡密默认不设有效期，备份 v6 保留设置并兼容旧备份。

### 1.4.2 更新

- 保留页内只读预览，移除底部重复的预览按钮。保存移到页头，只在有修改时可用，页头标明保存状态。

### 1.4.1 更新

- 模板默认统一管理一份通用模板，正文、教程链接、免责声明可按类型分别跟随或独立设置；支持批量确认跟随。
- 发货文案默认只读预览，点击「编辑文案」进入独立编辑页；「插入自动内容」逐项说明用途，完成编辑仅更新草稿，保存模板才生效。
- 旧类型升级后保留原模板，不自动统一；新增类型在通用模板存在时默认跟随。历史发货文案不变。
- 数据库 v4 → v5 仅新增继承标记，备份格式 v5 保留通用模板和字段设置，仍兼容旧备份。
- 验证：30 项单元测试、32 项 Android 15 模拟器设备测试通过；已在小米 14 上保留数据覆盖安装 1.4.1。

详见 [1.4.0 更新](docs/release-1.4.0.md)、[1.4.1 更新](docs/release-1.4.1.md)；[只读预览](docs/screenshots/template-v141/readonly.png)、[自动内容说明](docs/screenshots/template-v141/automatic-content.png)。

### 1.1.0 更新

- 新增「快捷复制」tab：保存常用话术，停止输入自动保存，点按整行复制，支持搜索。
- 类型 A/B 的显示名称可自定义（模板页「类型名称」或右上角菜单），A/B 仍作为内部标识。
- 生成卡密、标记已发货增加二次确认弹窗，避免误触扣库存或误改状态。
- 备份格式升到 version 2，包含快捷文案；旧版备份仍可导入。
- 数据库 v1 → v2 自动迁移，升级不会清空已有卡密、模板、历史。

## 功能

| 模块 | 说明 |
| --- | --- |
| 发货 | 选类型 → 二次确认 → 生成文案并复制；生成后自动扣 1 张库存并写入历史，可再次复制、确认后标记已发货 |
| 库存 | A/B 分栏、三态统计（待使用 / 已生成 / 已发货）、粘贴批量导入、TXT 文件导入、去重、长按复制/删除、清空待使用 |
| 快捷复制 | 常驻第五个 tab：保存常用话术，停止输入自动保存，点按整行即复制，支持搜索标题/正文 |
| 历史 | 搜索卡密或文案、按类型筛选、按日期分组、查看完整文案快照并再次复制、确认后补标记已发货 |
| 模板 | 通用模板 + 按类型逐字段独立设置；只读预览、独立编辑、带说明的自动内容插入；链接/声明为空时整行删除 |
| 备份 | 导出 JSON、从备份合并或覆盖恢复；换机、重装不丢卡 |

关键保障：

- 取卡、扣库存、写发货记录在 **同一个 Room 事务** 里，任一步失败整体回滚。
- 历史记录保存的是 **生成当时的完整文案**，之后改模板不会影响旧记录。
- 生成卡密、标记已发货都有二次确认弹窗，避免误触扣卡或误改状态。
- 一张卡密最多一条发货记录（`card_code_id` 唯一索引）。
- 升级安装（相同包名 + 相同签名 + `versionCode` 递增）不会清空本地数据。

## 界面

设计规范：[`docs/design-system.md`](docs/design-system.md)；设计稿：[`docs/mockups/screens.png`](docs/mockups/screens.png)。

实机截图：[`docs/screenshots/`](docs/screenshots/)

| 发货 | 生成确认 | 快捷复制 | 历史 |
| --- | --- | --- | --- |
| ![发货](docs/screenshots/01-deliver.png) | ![确认](docs/screenshots/02-confirm.png) | ![快捷复制](docs/screenshots/04-quick.png) | ![历史](docs/screenshots/05-history.png) |

| 库存 | 模板 | 类型名称 | 深色模式 |
| --- | --- | --- | --- |
| ![库存](docs/screenshots/03-inventory.png) | ![模板](docs/screenshots/06-template.png) | ![类型名称](docs/screenshots/07-type-names.png) | ![深色](docs/screenshots/08-dark.png) |

## 技术栈

- Kotlin 1.9.24，Android Gradle Plugin 8.6.1，Gradle 8.7
- 单 `MainActivity` + 4 个 Fragment + 底部导航
- Material Components 3（XML + ViewBinding）
- Room 2.6.1（KSP）本地数据库
- 协程 + StateFlow
- Gson（备份 JSON）

项目没用 Compose，也没有联网框架，构建链更短，方便在不同电脑上复现同一个 APK。

### 目录

```
app/src/main/java/com/example/cardmanager/
├── CardManagerApp.kt           Application：数据库、仓库、偏好
├── MainActivity.kt             底部导航、备份/恢复入口、系统栏适配
├── data/                       Room 实体、DAO、数据库
├── repository/                 事务发货、导入、备份恢复
├── ui/                         五个页面 + ViewModel + 列表适配器
│   └── view/                   类型卡、胶囊高亮 Span
└── util/                       模板渲染、导入解析、时间格式、偏好
docs/                          设计规范、设计稿、验收记录
keystore/                      共用正式签名包（shared/ 随私有仓库同步）
```

## 构建

环境：JDK 17、Android SDK 35（build-tools 34+）。

```bash
./gradlew :app:assembleRelease
# 产物：app/build/outputs/apk/release/app-release.apk
```

Android Studio：直接打开项目根目录，等待 Gradle 同步完成，Build → Generate Signed Bundle / APK 也可以，但推荐直接跑上面的命令，签名配置已经接好。

命令行构建如果提示找不到 SDK，在项目根目录新建 `local.properties`（不进 Git）：

```properties
sdk.dir=/path/to/Android/sdk
```

或者设置环境变量 `ANDROID_HOME`。

调试构建用 `./gradlew :app:assembleDebug`；如果本机无法写 `~/.android`，项目会优先使用 `keystore/debug.keystore`（可选，不影响正式包）。

## 签名：所有电脑共用仓库内签名包

正式构建固定读取 `keystore/shared/keystore.properties` 与 `keystore/shared/cardmanager-release.jks`。这套签名与本项目发布的 1.3.3 安装包一致，已按用户要求纳入私有仓库同步。

新电脑拉取最新代码、配置 Android SDK 和 JDK 17 后，直接构建：

```powershell
./gradlew.bat :app:assembleRelease
```

macOS/Linux 使用 `./gradlew :app:assembleRelease`。无需设置签名环境变量或手动复制密钥；旧的 `CARD_MANAGER_SIGNING_DIR` 及用户目录签名不会参与构建。

输出：`app/build/outputs/apk/release/app-release.apk`。当前版本 1.3.4，versionCode 14。发布前会核验证书是否匹配 `keystore/release-cert.sha256`，缺少签名包或指纹不一致会阻止构建。

证书 SHA-256：

```
c981cec13fa168caace01bfef7d1bb662aa3b555d3e821c036465c692a033b91
```

覆盖安装要求已安装应用使用同一签名；版本名称相同并不能证明签名相同。详细说明见 [`keystore/README.md`](keystore/README.md)。

## 数据与备份

- 数据库：`cardmanager.db`（应用私有目录），四张表 `card_codes` / `card_templates` / `delivery_records` / `quick_snippets`。
- 备份入口：发货页或模板页右上角「⋮ → 数据与备份」，也可以点模板页底部「数据与备份」。
- 导出：写 JSON 到系统文件选择器指定的位置，包含卡密、模板、发货记录、快捷文案（备份格式 version 2，旧版备份仍可导入）。
- 恢复：
  - **合并**：保留本机数据，补齐缺失卡密与记录；模板在本机仍是出厂默认时用备份覆盖，已改过的模板保持不动。
  - **覆盖**：清空本机卡密、模板、记录后完全恢复。
- 建议每次大批量导入后导出一次备份，`.jks` 与备份文件分开保存。

## 已知限制

- 不联网、无账号、无云同步（按需求设计）。
- 卡密去重按「去除首尾空白后的完整字符串」判断，大小写不同会被视为两张不同的卡。
- 类型名称只改显示文字，数据库里仍然是 A/B 标识；改名字不会影响已有卡密、模板和历史。
- 导入 TXT 走系统文件选择器，不同 ROM 的文件界面略有差异。
- 小米 HyperOS 首次用 adb 安装需要在开发者选项里打开「USB 安装」，并在手机上确认；普通点击 APK 安装不受影响。
- 本版本未实现应用锁/指纹解锁，知道手机密码的人可以直接打开。

## 验收记录

单元测试 17 项全部通过，模拟器上走通了旧版数据库迁移、导入去重、二次确认发货/标记发货、快捷文案自动保存与搜索、类型名称修改、备份导出/合并恢复（含快捷文案）。详见 [`docs/verification.md`](docs/verification.md)。

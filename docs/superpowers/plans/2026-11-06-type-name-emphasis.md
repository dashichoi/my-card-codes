# 类型名称优先 Implementation Plan

**Goal:** 按 Ethan 已确认方案，使出库与库存的类型名称比张数更醒目，便于快速寻找类型。

**Architecture:** 仅调整既有 Android View 的字号、布局和选中样式，不改变类型排序、选卡、数据或发货流程。

**Tech Stack:** Kotlin、XML、Android instrumentation tests。

## Global Constraints
- 保留现有 master 工作区；完成后推送 Gitee master。
- 只允许同签名 `install -r` 覆盖安装，不卸载或清除数据。
- 发布版本 1.6.1 / versionCode 22，不改变数据库结构。

## Task 1: 类型名称视觉层级
- [ ] 先添加 `TypeNameEmphasisTest`：出库名称至少 20sp 且大于张数；长名称不裁切；库存名称至少 18sp、张数不超过 11sp，选中状态明确。
- [ ] 在模拟器运行测试，确认旧样式不满足要求。
- [ ] 修改 `view_typecard.xml`：名称 20sp 加粗，去除无助识别的内部 key 徽标占位；数量 16sp 常规、单位 12sp、辅助统计 11sp。名称可换行，不省略真实名称。
- [ ] 修改 `TypeCardView.kt`：非选中名称使用正文深色；选中保留类型色底并增加至 2dp 描边；数量使用次要文字色。
- [ ] 修改 `DeliverFragment.kt`：多类型卡宽由 148dp 调至 172dp，给名称留出空间；原来的自动定位逻辑不变。
- [ ] 修改 `InventoryFragment.kt`：名称 18sp 加粗，数量 11sp，类型项至少 48dp；增加选中浅底描边。保留原选中下划线及自动定位。
- [ ] 运行新增测试及既有类型定位、指定发货回归，检查模拟器实际截图。

## Task 2: 发布与安装
- [ ] 更新版本号、README 与发布说明，构建 Release 并运行单元测试。
- [ ] 核对安装包签名与手机现有签名、版本，执行覆盖安装并核对首次安装时间不变、启动正常。
- [ ] 核对 diff 与 Gitee master，提交并推送，确认远端提交一致。

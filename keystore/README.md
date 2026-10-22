# 签名密钥说明

这个目录里有两个文件（都不进 Git）：

| 文件 | 作用 | 是否必须备份 |
| --- | --- | --- |
| `cardmanager-release.jks` | 正式签名密钥，决定 APK 能否覆盖升级 | **必须，丢失无法找回** |
| `keystore.properties` | 密钥路径、密码、Alias | **必须**，和 `.jks` 一起保存 |
| `debug.keystore` | 仅本机调试用，可删 | 不需要 |

> 密码只写在 `keystore.properties` 里，本文档不记录密码。请把它存进密码管理器，不要发到群里或提交到仓库。

## 为什么必须固定一套密钥

Android 只允许「包名相同 + 签名相同 + versionCode 不小于已安装版本」的 APK 覆盖安装。换电脑后如果重新生成密钥，新 APK 会提示签名冲突，只能卸载重装，本地库存和历史会一起丢掉。

## 换到第二台电脑

1. 通过加密 U 盘 / 私有网盘把 **`cardmanager-release.jks`** 和 **`keystore.properties`** 一起拷到新电脑。
2. 放到新电脑项目的 `keystore/` 目录下，保持文件名一致（或在 `keystore.properties` 里改 `storeFile` 路径）。
3. 不要在其他电脑执行 `Create new keystore`，也不要改 Alias。
4. 构建后核对证书指纹，应该与下面一致：

```bash
$ANDROID_HOME/build-tools/35.0.1/apksigner verify --print-certs app/build/outputs/apk/release/app-release.apk
```

期望的 SHA-256：

```
8bb6a4a112202a0959520c233e9a64fe2380998235dfc9e68121d147fe30a765
```

5. 修改 `versionCode` 后打包安装，确认旧数据仍在。

## 备份建议

- 至少两份离线备份（例如两块加密 U 盘），放在不同地方。
- `.jks` 与密码分开保存；密码管理器里记一份，纸质记录一份也可以。
- 备份前先确认能打开：`keytool -list -v -keystore cardmanager-release.jks -alias cardmanager`。
- 不要把 `.jks`、`keystore.properties` 提交到 Git，也不要发到聊天工具里。

## 密钥丢失的后果

- 已安装的 App 无法再升级，只能卸载重装。
- 卸载会清除本地数据库，所以升级前务必用 App 内的「数据与备份」导出一份 JSON。
- Google Play 之外的分发没有找回渠道，因此备份密钥比备份代码更重要。

## 当前密钥参数

| 项 | 值 |
| --- | --- |
| 文件名 | `cardmanager-release.jks` |
| 格式 | JKS |
| Alias | `cardmanager` |
| 算法 | RSA 2048 |
| 有效期 | 10000 天（约 27 年） |
| 证书主体 | `CN=CardManager, OU=Personal, O=CardManager, L=Beijing, ST=Beijing, C=CN` |

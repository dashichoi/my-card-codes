# 多电脑共用正式签名

2026-10-23 经用户授权重新生成正式密钥。新密钥不能覆盖旧证书签名的安装包；旧版须先导出数据备份，再更换新版并恢复。

## 固定签名包

本机密钥目录：`C:/Users/caiwq/.cardmanager/signing`。
迁移包：`C:/Users/caiwq/.cardmanager/CardManager-signing-private.zip`。
包内含私钥和密码，ZIP 本身未加密，请仅通过私人加密存储或可信离线介质转移，不提交 Git、不随 APK 分发。

## 其他电脑

把同一份迁移包解压到用户主目录下 `.cardmanager/signing/`，确保 keystore.properties 和 cardmanager-release.jks 直接位于该目录。无需修改代码即可构建。

也可以将签名包解压至自己的私有同步文件夹，每台 Windows 电脑执行一次：

```powershell
./scripts/set-signing-directory.ps1 -Directory '实际的私有同步目录'
```

随后重启终端和 Android Studio。该脚本只指定目录，文件同步由你的同步软件完成；当前尚未配置云端同步服务。macOS/Linux 设置环境变量 CARD_MANAGER_SIGNING_DIR 指向同一套文件。

## 发布校验

正式构建只读取上述共享目录，不再使用仓库内旧签名配置，不再退回 debug 签名。证书必须匹配版本库中 `keystore/release-cert.sha256` 登记的指纹；缺少文件或证书不匹配会阻止打包。之后各电脑不得重新生成密钥，必须复用这套包。

```powershell
./gradlew.bat :app:testDebugUnitTest :app:assembleRelease
```

密码与密钥都在仓库外；Git 仅记录公开证书指纹和配置脚本。备份签名包后长期保留，丢失仍会造成无法覆盖升级。

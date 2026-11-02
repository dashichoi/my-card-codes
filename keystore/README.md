# 多电脑共用正式签名

自 1.3.4 起，按用户要求将正式私钥与密码配置随私有仓库同步。所有电脑固定读取 `keystore/shared/`，不再依赖本机环境变量或用户目录。

## 已同步文件

- `shared/cardmanager-release.jks`：与此前发布的 1.3.3 APK 匹配的正式私钥。
- `shared/keystore.properties`：相对路径、别名和密码配置，可直接跨电脑使用。
- `release-cert.sha256`：构建时必须匹配的证书指纹。

## 远程电脑构建

拉取最新代码，配置 JDK 17、Android SDK（compileSdk 35）后执行：

```powershell
./gradlew.bat :app:assembleRelease
```

macOS/Linux 使用 `./gradlew :app:assembleRelease`。输出位于 `app/build/outputs/apk/release/app-release.apk`。

不需要运行旧的 set-signing-directory.ps1 脚本，也不需要设置 CARD_MANAGER_SIGNING_DIR。构建固定使用仓库签名，已有本机旧密钥不会覆盖它。

## 证书与升级

SHA-256：`c981cec13fa168caace01bfef7d1bb662aa3b555d3e821c036465c692a033b91`。

1.3.4 使用相同 applicationId、相同正式签名和更高的 versionCode 14，可以覆盖本项目此前发布的正式 1.3.3。若手机安装的是其他电脑用另一套证书签出的同名版本，需要那套原私钥才能覆盖；仅知道版本号无法核实手机证书。

正式构建会校验指纹；不要重新生成私钥或通过修改指纹文件来绕过签名不匹配。

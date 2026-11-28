# 正式签名（仅本机，不入库）

正式私钥和密码配置**不随仓库分发**，只保存在本机的 `keystore/shared/`。仓库里只有证书指纹，用来校验构建产物是不是同一套签名。

## 本机文件

- `shared/cardmanager-release.jks`：正式私钥，与已发布 APK 匹配。
- `shared/keystore.properties`：相对路径、别名和密码配置。
- `release-cert.sha256`：构建时必须匹配的证书指纹（这一份可以公开）。

换电脑时请用安全方式单独拷贝 `shared/` 整个目录，不要通过公开仓库、聊天工具或网盘传播。`.gitignore` 已忽略 `keystore/shared/`，误加进暂存区也不会被提交。

## 构建

配置 JDK 17、Android SDK（compileSdk 35）后执行：

```powershell
./gradlew.bat :app:assembleRelease
```

macOS/Linux 使用 `./gradlew :app:assembleRelease`。输出位于 `app/build/outputs/apk/release/app-release.apk`。

缺少 `keystore/shared/` 时 release 构建会直接失败，不会悄悄生成一个签名不同的包。

## 证书与升级

SHA-256：`c981cec13fa168caace01bfef7d1bb662aa3b555d3e821c036465c692a033b91`。

覆盖安装要求相同 `applicationId`、相同签名和更高的 versionCode。若手机装的是另一套证书签出的同名版本，需要那套原私钥才能覆盖；仅知道版本号无法核实手机证书。

正式构建会校验指纹；不要重新生成私钥或修改指纹文件来绕过签名不匹配。

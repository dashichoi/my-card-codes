# 1.3.4 多电脑共用签名

日期：2026-11-02。versionCode 14，versionName 1.3.4。

- 按用户要求，把匹配既有正式 1.3.3 的私钥和密码配置纳入私有仓库 `keystore/shared/`。
- Release 构建固定使用仓库签名包，不再读取 CARD_MANAGER_SIGNING_DIR 或用户目录中的旧密钥。新电脑拉取代码即可使用同一签名构建，无需手动迁移签名包。
- 保留正式证书指纹校验，更新 README 中过时的签名指纹和构建说明，移除旧的环境变量设置脚本。
- versionCode 从 13 提升至 14，签名与 applicationId 保持一致。

验证：在 CARD_MANAGER_SIGNING_DIR 指向不存在目录的条件下，verifyReleaseSigning 与 assembleRelease 成功。使用 apksigner 分别核验已发布的 1.3.3 APK 和新 1.3.4 APK，SHA-256 均为 `c981cec13fa168caace01bfef7d1bb662aa3b555d3e821c036465c692a033b91`。私钥及其密码也已验证可用，git diff --check 通过。

远程手机未连接本次环境，未直接读取其已安装 APK 的签名；上述比对以此前发布的 1.3.3 正式安装包为准。

安装包：`dist/卡密管家-1.3.4.apk`。

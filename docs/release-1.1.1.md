# TokX v1.1.1 · versionCode 63

## 简体中文

这是 TokX 的正式小版本更新，基于当前 `main` 发布。除版本号与构建元数据外，本版公开变更集中在 **TokX 品牌与启动图标**：更新 Android 启动图标、应用公开名称和仓库品牌展示。保留原有包名 `io.github.meiyongai.toki`、LSPosed 配置兼容性、全部既有功能及 AOSP 公共测试证书签名流程。

- 不重建、不覆盖旧版 v1.1；旧版 Release、标签和 APK 保持不变。
- 需要 Android 9+、LSPosed/libxposed API 102 及官方 TikTok；请按 README 配置作用域。
- 本 APK 使用公开 AOSP testkey 签名。该证书不能证明发布者身份，任何人都可使用对应公开密钥签名。请仅从本仓库下载，并在安装前核对 SHA-256。
- 本次未进行真机安装或运行测试；CI 单元测试和 APK 构建结果见对应 Actions。

## English

TokX v1.1.1 is an official maintenance release based on the current `main`. Apart from version/build metadata, the public-facing changes are limited to the **TokX branding and launcher icon**: the Android launcher icon, application label, and repository branding are updated. The package ID `io.github.meiyongai.toki`, LSPosed configuration compatibility, existing functionality, and the established AOSP public test-key signing workflow are preserved.

- The existing v1.1 release, tag, and APK are not rebuilt or overwritten.
- Requires Android 9+, LSPosed/libxposed API 102, and an official TikTok build; configure the module scope as described in the README.
- This APK is signed with the public AOSP test key. The certificate does not authenticate the publisher, and anyone can sign with the corresponding public key. Download only from this repository and verify the SHA-256 before installation.
- No on-device installation or runtime test was performed; CI unit-test and APK-build evidence is available in the associated Actions run.

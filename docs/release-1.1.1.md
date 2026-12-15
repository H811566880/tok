# TokX v1.1.1 · versionCode 63

- 模块显示名和首页标题统一为 **TokX**，移除桌面图标及其显隐设置，首页 GitHub 项目仓库指向本仓库。
- 简体中文渠道提示调整为：**当前仅测试 APKPure 渠道版本**。
- 保留原包名 `io.github.meiyongai.toki`、Xposed 兼容元数据、配置、主题、作用域及现有功能。不覆盖旧版 v1.1。
- Release 标签为 `v1.1.1`，不采用 Xposed 模块目录要求的 `63-1.1.1` 标签；本版不执行模块目录同步。
- 使用现有公开 AOSP testkey 签名，任何人均可使用此密钥；证书不能认证发布者身份。仅从本仓库下载并核对 SHA-256。
- 构建、单元测试、签名、校验及发布均在 GitHub Actions 完成；未进行真机安装或运行验收。

This maintenance release updates the installed module name and home title to TokX, removes the launcher icon and its visibility setting, points the home GitHub link to this fork, and clarifies the Simplified Chinese APKPure testing notice. Package identity, compatibility metadata, settings, theme, scope, functionality and the existing public AOSP test certificate are preserved. The previous v1.1 release is not replaced. GitHub Actions provides build and unit-test evidence; on-device behavior has not been verified.

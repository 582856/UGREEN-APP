# 第三方说明

原始绿联云 APK、其中的程序、商标、图片及其他资源归各自权利人所有。仓库仅提供独立应用所用的补丁、桥接代码和构建脚本，原版 APK 需自行准备。

项目早期登录协议实现参考了 [UgPort](https://github.com/BlackHolesYvan/ugport)。本版使用原应用的登录流程，仓库不包含早期的独立登录实现。

UgPort 使用 [PolyForm Noncommercial License 1.0.0](https://polyformproject.org/licenses/noncommercial/1.0.0/)。完整许可文本见同目录的 [UgPort-LICENSE](UgPort-LICENSE)。构建相册时，本说明与该许可会一并放入 APK 的 `assets/ugphoto/` 目录。

此分支的排序设置使用 [MIUIX 0.9.4](https://github.com/compose-miuix-ui/miuix) 的界面、偏好设置和图标组件。其他页面沿用原有交互，并参考其明暗配色、卡片和悬浮栏设计。MIUIX 由 compose-miuix-ui 及贡献者提供，使用 Apache License 2.0。完整许可见 [MIUIX-LICENSE](MIUIX-LICENSE)。构建时通过 R8 优化代码，并对独立组件的运行库进行包名重定位和生命周期标记隔离。

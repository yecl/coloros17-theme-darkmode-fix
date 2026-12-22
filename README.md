# ThemeFix

让 OPPO / ColorOS 主题皮肤在深色模式下继续生效的 LSPosed 模块。

ColorOS 在深色模式下会屏蔽 SystemUI 和几个全局样式包的主题皮肤，状态栏图标和全局样式回落成系统默认外观。本模块解除这一限制，原理见 [`ThemeFix.java`](app/src/main/java/com/x8u/themefix/ThemeFix.java) 的注释。

## 前提条件

- OPPO / ColorOS 手机
- 已 root，并装好 LSPosed
- 手机上已经应用了主题皮肤

## 下载与安装

从 [GitHub Releases](https://github.com/yecl/coloros17-theme-darkmode-fix/releases/latest) 下载最新的 `ThemeFix-<版本>.apk` 安装。旧版 1.1 在仓库的 [`release/ThemeFix-1.1.apk`](release/ThemeFix-1.1.apk)。

> **升级提示**：`ThemeFix-1.1.apk` 用临时调试密钥签名，和 GitHub Releases 的正式签名不同。装过 1.1 的，升级到 Releases 版本前要先卸载旧版，装好新版后在 LSPosed 里重新启用。

## 启用与作用范围

1. 在 LSPosed 管理器里启用 **ThemeFix**。
2. 确认作用域勾选了下面 5 个包（启用时会自动预选）：

   | 包名 | 生效内容 |
   |---|---|
   | `com.android.systemui` | 状态栏与快捷设置图标 |
   | `com.android.settings` | 设置图标与全局样式 |
   | `com.android.mms` | 全局样式 |
   | `com.android.contacts` | 全局样式 |
   | `com.android.incallui` | 全局样式 |

3. 重启手机。

## 停用与恢复

- **正常停用**：在 LSPosed 管理器里关闭 ThemeFix，然后重启手机。
- **进不了管理器时**：如果主题包损坏导致 SystemUI 反复崩溃，在已授权 USB 调试的电脑上执行：

  ```sh
  adb uninstall com.x8u.themefix
  adb shell su -c 'setprop ctl.restart zygote'
  ```

  `adb shell` 没有 root 权限时，第二条改用 `adb reboot`。

## 确认是否生效

切到深色模式，看状态栏、快捷设置图标和全局样式是否仍是主题皮肤。

要看日志确认，在手机的 root shell（如 `adb shell su`）里执行：

```sh
# 模块是否改好了深色白名单
grep "ThemeFix: whitelist now" /data/adb/lspd/log/modules_*.log

# SystemUI 是否加载了主题包
grep "/data/theme/com.android.systemui" /proc/$(pidof com.android.systemui)/maps
```

1.1 之后的版本还可以临时打开探针，看深色下的放行结果（1.1 的日志格式不同，不适用）：

```sh
# 打开探针（只对之后启动的进程生效，重启手机后自动关闭）
setprop log.tag.ThemeFix DEBUG

# 先切到深色模式，再重启 SystemUI
kill $(pidof com.android.systemui)

# 只看 night=true 的行，出现 hasValue=true hasDrawable=true 即生效
grep "checkUpdate pkg=com.android.systemui night=true" /data/adb/lspd/log/modules_*.log

# 用完关闭探针，再重启 SystemUI
setprop log.tag.ThemeFix ""
kill $(pidof com.android.systemui)
```

日志里出现 `checkUpdate probe failed`，说明当前系统的内部字段名变了，探针读不到状态，不代表主题没生效。

## 已知限制

- **只对上面 5 个包生效**，并且要在 LSPosed 作用域里保持勾选。
- **跳过主题包校验**：放行深色主题的同时，系统不再校验这些包的主题压缩包。主题包损坏导致异常时，按[停用与恢复](#停用与恢复)处理。
- **深色下图标是否清晰取决于主题包**：状态栏图标由 SystemUI 自动着色，深色下通常清晰；设置等其他界面的图标要看主题包自己的配色。
- **系统更新可能失效**：模块依赖 ColorOS 框架的内部实现，系统更新改动了这部分就会失效。

## 自行构建

需要 JDK 17+ 和 Android SDK（设好 `ANDROID_HOME`，或在项目根目录的 `local.properties` 里写 `sdk.dir`）。

```sh
./gradlew installDebug       # 装到已连接的手机上调试
./gradlew assembleRelease    # 产物在 app/build/outputs/apk/release/
./gradlew lint
```

没配签名密钥时，`assembleRelease` 产出的 `app-release-unsigned.apk` 不能直接安装。要自己签正式包，先生成一次密钥并妥善备份（换了密钥就不能覆盖安装）：

```sh
keytool -genkeypair -keystore themefix-release.jks -alias themefix \
    -keyalg RSA -keysize 4096 -validity 10000
```

再在 `~/.gradle/gradle.properties` 里配置，然后执行 `./gradlew assembleRelease`：

```properties
releaseStoreFile=/绝对路径/themefix-release.jks
releaseStorePassword=...
releaseKeyAlias=themefix
releaseKeyPassword=...
```

## License

[MIT](LICENSE)

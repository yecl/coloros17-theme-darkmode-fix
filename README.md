# ThemeFix — 让 ColorOS 主题皮肤在深色模式下生效

LSPosed 模块。OPPO / ColorOS 深色模式下，SystemUI 及全局样式包的主题皮肤不参与资源查询。

## 系统现状

`oplus-framework.jar` → `android.content.res.OplusBaseFile`：

```java
static ArrayList<String> sNightWhites = new ArrayList();
// <clinit> 里初始化：
sNightWhites.add("icons");
sNightWhites.add("lockscreen");
sNightWhites.add("com.android.launcher");
sNightWhites.add("com.coloros.alarmclock");

public static boolean rejectTheme(IResourcesImplExt res, String packageName) {
    if (isNightMode(res)) {                        // 标准 AOSP uiMode & UI_MODE_NIGHT
        if (!sNightWhites.contains(packageName))
            return true;                           // ← 夜间拒绝该包的主题
    }
    return false;
}
```

调用点 `OplusThemeResources.checkUpdate()`：

```java
boolean rejected = OplusBaseFile.rejectTheme(resources, packageName);
if (!rejected)
    mPackageZipFile = OplusThemeZipFile.getThemeZipFile(mThemePath, packageName, resources);
mHasValue   = (mPackageZipFile != null || mIsHasWrapped) && !rejected;
mHasDrawable = mHasValue;
```

白名单之外的包在夜间得到 `mHasValue/mHasDrawable = false`，`/data/theme/<pkg>` 皮肤
不参与资源查询，资源回落到 APK 自带的 `drawable-night-*`。

## 实现方式

`rejectTheme` 是 18 个 code unit 的 `PUBLIC STATIC` 方法，ART 把它 AOT 编译并内联进
`checkUpdate`（`boot.oat`）。hook 点的选择依据是探针数据：

```
PROBE checkUpdate() called   × 16 次
rejectTheme( ... )            × 0 次
```

内联的 AOT 代码在运行时仍读 `sNightWhites` 这个 ArrayList，所以 hook 点是这个 list 本身。
往里加一项，原厂逻辑走 allow 分支，`setResource` / `shouldReload` 等流程照常执行：

```java
Object list = XposedHelpers.getStaticObjectField(baseFile, "sNightWhites");
((ArrayList<String>) list).add("com.android.systemui");
```

`OplusThemeZipFile` 继承 `OplusBaseFile`，**共用同一个 `sNightWhites` 字段**；它的
`isCutsomZipInValid()` 里 `contains(pkg) == true → return false`（跳过校验），加白名单
让两道闸门一起放行。代价是这些包的主题 zip 不再经过这道校验，主题包损坏时的处理办法见
[停用与恢复](#停用与恢复)。

`isNightMode()` 的调用方有 4 个（`OplusMaterialFile`、`OplusUxColorMasterFile`、
`OplusWallpaperServiceHelper`、`OplusAccessibleFile`），其中包含 Material You 夜间配色，
所以 hook 范围限定在 `sNightWhites`。

## 作用范围

| 包 | 皮肤内容 | 说明 |
|---|---|---|
| `com.android.systemui` | 103 个状态栏/快捷设置图标 | 状态栏图标被 SystemUI tint 成白色，深色下清晰可见 |
| `com.android.settings` | 51 个图标 + `assets/colors.xml` | 全局样式载体，另有设置图标 |
| `com.android.mms` | `assets/colors.xml` | 全局样式载体 |
| `com.android.contacts` | `assets/colors.xml` | 全局样式载体 |
| `com.android.incallui` | `assets/colors.xml` | 全局样式载体 |

后三个包只带 `colors.xml`（`is_immersive_theme`、`coui_blur_enable` 和几个颜色覆盖），
不含 drawable。

## 前提：scope 包含目标包

白名单是 boot classpath 类的**静态字段，每个进程各有一份**。LSPosed scope 里的进程
才会得到修改后的 `sNightWhites`。

三处保持一致：

1. `ThemeFix.java` 里的 `TARGET_PKGS`
2. `app/src/main/res/values/arrays.xml` 里的 `xposed_scope`（管理器据此预选作用域）
3. LSPosed 里实际启用的 scope（`modules_config.db` 的 `scope` 表）

## 构建

标准 Gradle 工程，需要 JDK 17 以上和 Android SDK（`ANDROID_HOME` 或 `local.properties` 的 `sdk.dir`）。
Android Studio 打开仓库根目录即可，命令行：

```sh
./gradlew assembleRelease      # 产物在 app/build/outputs/apk/release/
./gradlew lint
```

Xposed API 以 `compileOnly` 引入，只参与编译，运行时由 LSPosed 提供实现。

`xposedscope` 引用 `@array/xposed_scope`，这个声明让 LSPosed 管理器在启用模块时
自动预选 5 个作用域。

### 签名

没有配置密钥时，`assembleRelease` 产出 `app-release-unsigned.apk`，不能直接安装。
本地试装用 `./gradlew installDebug`。

正式密钥生成一次，在仓库外备份。以后的版本都要用同一把密钥，换了密钥就不能覆盖安装：

```sh
keytool -genkeypair -keystore themefix-release.jks -alias themefix \
    -keyalg RSA -keysize 4096 -validity 10000
```

本地签名在 `~/.gradle/gradle.properties` 里配置：

```properties
releaseStoreFile=/绝对路径/themefix-release.jks
releaseStorePassword=...
releaseKeyAlias=themefix
releaseKeyPassword=...
```

### 发布

GitHub Actions 在推送 `v*` tag 时构建签名包，并发到 GitHub Releases。仓库需要 4 个 Secrets：

| Secret | 内容 |
|---|---|
| `RELEASE_KEYSTORE_BASE64` | `base64 -w0 themefix-release.jks` 的输出 |
| `RELEASE_STORE_PASSWORD` | 密钥库密码 |
| `RELEASE_KEY_ALIAS` | 密钥别名 |
| `RELEASE_KEY_PASSWORD` | 密钥密码 |

发布步骤：在 `app/build.gradle.kts` 里增加 `versionCode`、修改 `versionName`，提交后推送同名 tag
（`versionName` 为 `1.2` 时推 `v1.2`）。两者不一致时发布会失败。

## 安装与启用

1.1 的安装包是 `release/ThemeFix-1.1.apk`，之后的版本发布在 GitHub Releases。LSPosed 管理器 App 位于
`/data/adb/modules/zygisk_lsposed/manager.apk`（包名 `org.lsposed.manager`）。

在管理器里勾选启用模块，作用域自动预选，重启生效。

### 直接改数据库

也可以直接改 `modules_config.db`。WAL 里可能有几百 KB 未合并内容，只取主文件会丢配置，
所以 db、-wal、-shm 三个文件要一起备份、一起取出。

1. 停 lspd，备份并取出数据库。写回之前不要启动 lspd。

   ```sh
   D=/data/adb/lspd/config
   lspctl stop
   mkdir -p /data/adb/lspd-config-backup /data/local/tmp/lspd
   cp -p $D/modules_config.db* /data/adb/lspd-config-backup/
   cp $D/modules_config.db* /data/local/tmp/lspd/
   ```

2. 在有 `sqlite3` 的环境里，把取出的文件放在同一目录，把下面的 SQL 存为 `enable.sql`，
   执行 `sqlite3 modules_config.db < enable.sql`。

   ```sql
   -- modules 表由 lspd 收录新装模块时自动写入
   INSERT OR REPLACE INTO modules_state
       (module_pkg_name, user_id, enabled, scope_request_blocked)
       VALUES ('com.x8u.themefix', 0, 1, 0);

   INSERT OR REPLACE INTO scope (module_pkg_name, app_pkg_name, user_id) VALUES
       ('com.x8u.themefix', 'com.android.systemui', 0),
       ('com.x8u.themefix', 'com.android.settings', 0),
       ('com.x8u.themefix', 'com.android.mms', 0),
       ('com.x8u.themefix', 'com.android.contacts', 0),
       ('com.x8u.themefix', 'com.android.incallui', 0);

   -- 把 WAL 合并进主文件，输出的第一列为 0 表示成功
   PRAGMA wal_checkpoint(TRUNCATE);
   ```

3. 确认合并成功后，把 `modules_config.db` 作为 `new.db` 传回手机，写回并重启。

   ```sh
   D=/data/adb/lspd/config
   cp new.db $D/modules_config.db
   rm -f $D/modules_config.db-wal $D/modules_config.db-shm    # 内容已合并进 new.db
   sh /data/adb/modules/zygisk_lsposed/daemon &    # 重启 lspd
   setprop ctl.restart zygote                        # 软重启让 system_server 重读 bridge token
   ```

需要还原时，停 lspd，删掉现有的三个文件，再把备份复制回去。

### 停用与恢复

平时在 LSPosed 管理器里关闭模块，然后重启即可。

如果 SystemUI 反复崩溃、进不了管理器，用 adb 卸载模块（需要事先开启并授权 USB 调试）：

```sh
adb uninstall com.x8u.themefix
adb shell su -c 'setprop ctl.restart zygote'
```

shell 没有 root 权限时，第二条改用 `adb reboot`。

## 实现要点

### Xposed API 签名

这个 LSPosed 变体的 API 经过混淆，签名从框架 dex 读取：

```sh
cp /data/adb/modules/zygisk_lsposed/framework.dex fw.dex
dexdump -d fw.dex > fwd.txt
grep -oE "findAndHookMethod:\([^)]*\)[^ ]*" fwd.txt
```

签名：

```
findAndHookMethod(Class, String, Object...)  →  XC_MethodHook$Unhook
findClass(String, ClassLoader)                →  Class
XposedBridge.log(String)V / log(Throwable)V
getStaticObjectField(Class, String)           →  Object
getObjectField(Object, String)                →  Object
setBooleanField(Object, String, Z)V
callStaticMethod(Class, String, Class[], Object[])Object
```

`invoke-static` 指令编码完整描述符，返回类型与框架一致才能在运行时解析到方法。

运行时类名混淆为 `epA.sOGeaoG.Z.J.vc.YcG.XposedHelpers`。

### 主题资源的加载时机

入口在 framework-res 资源层：

```
ResourcesImplExt.loadIcon / getValue / getDrawable
  → OplusThemeResourcesPackage.getThemeResources(res, pkg)
      → getTopLevelThemeResources → <init> → checkUpdate()
```

`/data/theme` 按需 mmap：真正查询某个 drawable 时触发加载。
验证方式是 `/proc/<pid>/maps` 里出现 `/data/theme/<pkg>`。

## 验证

```sh
# 1. 白名单内容
grep "ThemeFix: whitelist now" /data/adb/lspd/log/modules_*.log

# 2. 深色下的放行判定：打开探针，切到深色模式，重启 SystemUI
setprop log.tag.ThemeFix DEBUG
kill $(pidof com.android.systemui)
grep "checkUpdate pkg=com.android.systemui night=true" /data/adb/lspd/log/modules_*.log
#   night=true path=/data/theme/ hasValue=true hasDrawable=true   ← 生效
setprop log.tag.ThemeFix ""      # 用完关闭，再重启 SystemUI

# 3. 主题包加载
grep "/data/theme/com.android.systemui" /proc/$(pidof com.android.systemui)/maps
```

探针默认关闭，只对打开之后启动的进程生效，手机重启后自动恢复关闭。判断结果时只看
`night=true` 的行：浅色模式下主题本来就会放行，`hasValue=true` 说明不了问题。
出现 `checkUpdate probe failed` 表示系统字段名变了，此时探针没有结论，不代表主题被拒绝。

## 状态栏图标的呈现

主题包里的状态栏 PNG 是纯黑单色（实测 1 种颜色 `(0,0,0)`，lum=0，文件名带 `black`）。
SystemUI 给状态栏图标上 tint（`updateStatusBarIconColors` / `bindIconColors` /
`StatusBarIconView#updateDrawable()`），黑 PNG 呈现为白色，深色下清晰可见。

该 tint 的覆盖范围是状态栏。Settings 主题包里的 `ic_navbar_back/home/recent`
是近黑（lum=0~9），它们在深色设置界面里的可见性取决于主题包自身的配色。

## 环境约束

本机 BL 未锁，操作范围是 `/data/adb/`、`/data/app/`、`/data/local/tmp/`。

重启方式是 `setprop ctl.restart zygote`。KernelSU / NoMount 是 LKM，
内核不重启就一直加载，root 保留。

`oplus-framework.jar` 同时存在于 ART boot image，`rejectTheme` 已被 AOT 内联，
替换该文件会触发 odrefresh 重新编译。

## License

[MIT](LICENSE)

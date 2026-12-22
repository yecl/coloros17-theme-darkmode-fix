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
让两道闸门一起放行。

`isNightMode()` 的调用方有 4 个（`OplusMaterialFile`、`OplusUxColorMasterFile`、
`OplusWallpaperServiceHelper`、`OplusAccessibleFile`），其中包含 Material You 夜间配色，
所以 hook 范围限定在 `sNightWhites`。

## 作用范围

| 包 | 皮肤内容 | 说明 |
|---|---|---|
| `com.android.systemui` | 103 个状态栏/快捷设置图标 | 状态栏图标被 SystemUI tint 成白色，深色下清晰可见 |
| `com.android.settings` | 51 个图标 + `assets/colors.xml` | 全局样式载体 |
| `com.android.mms` | `assets/colors.xml` | 全局样式载体 |
| `com.android.contacts` | `assets/colors.xml` | 全局样式载体 |
| `com.android.incallui` | `assets/colors.xml` | 全局样式载体 |

后四个包只带 `colors.xml`（`is_immersive_theme`、`coui_blur_enable` 和几个颜色覆盖），
不含 drawable。

## 前提：scope 包含目标包

白名单是 boot classpath 类的**静态字段，每个进程各有一份**。LSPosed scope 里的进程
才会得到修改后的 `sNightWhites`。

两处保持一致：

1. `ThemeFix.java` 里的 `TARGET_PKGS`
2. LSPosed 的 scope（`modules_config.db` 的 `scope` 表）

## 构建

```sh
apk add openjdk11-jdk          # Alpine
sh build.sh
```

JDK 11 的 JIT 能在 PRoot 沙箱内核下运行。

`src/de/robv/**` 是编译期 stub，`classes.dex` 里只有模块自己的 class。

### aapt2

`build-tools` 里的 `aapt2` 是 x86-64 ELF，在 aarch64 沙箱里通过 qemu 运行：

```sh
apk add qemu-x86_64
# Debian x86_64 的 libc6 + libgcc-s1，拷到 /tmp/glibc/x86root/lib{,64}
qemu-x86_64 -L /tmp/glibc/x86root aapt2 version
```

aapt2 依赖 7 个库：libdl / libpthread / libm / librt / libgcc_s / libc + ld-linux。
其中 `libgcc_s.so.1` 来自独立的 `libgcc-s1` 包，URL 里的 `+` 写作 `%2B`。

`xposedscope` 引用 `@array/xposed_scope`，依赖 `resources.arsc` 才能成立。
这个声明让 LSPosed 管理器在启用模块时自动预选 5 个作用域。

`mkapk.py` 是手写二进制 AXML 的方案，适用于没有 aapt2 的环境，它生成的 manifest
不含 `xposedscope`。

## 安装与启用

`release/ThemeFix-1.1.apk` 已签名。LSPosed 管理器 App 位于
`/data/adb/modules/zygisk_lsposed/manager.apk`（包名 `org.lsposed.manager`）。

在管理器里勾选启用模块，作用域自动预选，重启生效。

也可以直接改 `modules_config.db`：

```sql
-- modules 表由 lspd 收录新装模块时自动写入
INSERT OR REPLACE INTO modules_state
    (module_pkg_name, user_id, enabled, scope_request_blocked)
    VALUES ('com.x8u.themefix', 0, 1, 0);

INSERT OR REPLACE INTO scope (module_pkg_name, app_pkg_name, user_id)
    VALUES ('com.x8u.themefix', 'com.android.systemui', 0);
-- ... 其余目标包同理
```

```sh
lspctl stop          # 停 lspd
cp new.db /data/adb/lspd/config/modules_config.db
rm -f /data/adb/lspd/config/modules_config.db-{wal,shm}
sh /data/adb/modules/zygisk_lsposed/daemon &    # 重启 lspd
setprop ctl.restart zygote                        # 软重启让 system_server 重读 bridge token
```

备份范围是 db + -wal + -shm 三个文件，WAL 里有几百 KB 未合并内容。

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

# 2. 深色下的放行判定
grep "checkUpdate pkg=com.android.systemui" /data/adb/lspd/log/modules_*.log
#   path=/data/theme/ hasValue=true hasDrawable=true   ← 生效

# 3. 主题包加载
grep "/data/theme/com.android.systemui" /proc/$(pidof com.android.systemui)/maps
```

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

MIT

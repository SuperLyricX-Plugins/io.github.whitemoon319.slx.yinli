# QQ 音乐本地歌词（音璃）

<img src="icon.png" width="96" alt="QQ 音乐本地歌词插件图标">

**适用于 QQ 音乐 App（`com.tencent.qqmusic`）的 [SuperLyricX](https://github.com/HChenX/SuperLyricX) 歌词插件，不是独立音乐播放器。**

需要安装 QQ 音乐和 SuperLyricX 1.0.0（100，插件 API 1）。当前插件版本 [1.0.3（103）](CHANGELOG.md)，作用域仅限 `com.tencent.qqmusic`。不要求安装音璃 APK，也不会替换音璃；安装后在 QQ 音乐播放歌曲时由 SuperLyricX 显示歌词。

## 功能

- 读取 QQ 音乐已解析的逐行或逐字主歌词，通过 SuperLyricX 插件接口提交；状态栏、灵动岛等接收端仍由 SuperLyricX 发布。
- 切歌时先暂缓核心在线匹配。默认等待 3.5 秒，缺词时保持静默；可在设置中开启超时后交由核心匹配，并调整等待时间。
- 本轮插件不申请网络权限、不调用在线取词，节省重复请求。QQ 自身歌词下载、音璃的联网补词、其他插件和核心未交给插件的曲目不受这项设置控制。
- 插件设置里的「逐行歌词估算逐字」默认开启，独立于音璃应用中的同名开关。收到纯逐行歌词时，按每行起止时间分配字词高亮，保留原文、翻译和音译。有逐字时间的文档保持原样。
- 同时观察 QQ 歌词回调和 SuperLyricX 当前歌曲。媒体时长、歌曲标识或封面等信息延迟更新时重新核对和补交，避免切歌后旧歌词残留或无歌词。
- QQ 未提供主歌词时，默认按当前曲目的精确键读取音璃手动歌词或已有本地缓存，可在设置中关闭。不会枚举其他曲目、生成歌词库或下载未缓存的歌曲。
- 通过运行中的 APK 的 DEX 结构发现歌词加载器、通知方法、歌曲字段和播放环境，不锁定 QQ 安装包哈希；存在冲突或不完整时停用不安全的接入。

## 安装

1. SuperLyricX 的插件页点右上角「+」，选择「本地导入 .slxp」，选择 `io.github.whitemoon319.slx.yinli-v1.0.3.slxp`。
2. 启用插件并同意添加 QQ 音乐作用域。保留系统框架作用域。
3. 在歌曲暂停后强行停止并重新打开 QQ 音乐。首次运行在后台扫描 APK，后续使用宿主缓存。
4. 若同时安装音璃并开启 SuperLyric 同步，想单独验证插件可临时关闭音璃的「SuperLyric 同步」后重启 QQ 音乐。

## 兼容和隐私

现有运行时发现和隔离测试覆盖 QQ 音乐 20.7.5.8、21.0.7.8 arm64。歌词、歌曲信息与播放环境都会动态定位，其他版本在结构匹配时可能启用；新版本仍可能需要规则更新。QQ 主进程中的检查在播放期间会增加少量唤醒。

读取顺序是 QQ 已加载的歌词对象、音璃精确匹配的手动歌词或缓存。发现时会核对歌曲、歌手与已知时长，不读取账号或音频。首次缓存扫描约需数秒。读取不到有效字时间时按插件开关决定是否估算，内容过长时保留逐行歌词。翻译和音译独立映射与跨 QQ 版本的完整验证尚未包含。

日志出现 `QQ lyric listener ready (HookTool 4)` 表示注册成功；`Local lyric accepted, lines=… wordLines=… source=qq` 或 `source=cache` 表示宿主接受了对应的本地歌词，`wordLines` 是本次实际提交的带逐字时间的行数。`Local lyric: waiting for local document` 表示当前尚无可用歌词。必要时停用插件并重启 QQ 音乐即可恢复默认路径。

## 本地构建与验证

源码使用 Java、一个调用官方 HookTool 接口的 Kotlin 桥接文件和普通清单。图标为 512×512 PNG，源程序在 `icon/IconRender.java`，无字体或外部图形依赖。

命令行构建需要 JDK 21（编译）、Android SDK 35、d8、Kotlin CLI 2.1.20 和 Python 3。依赖只用于编译和测试，不打入插件：

- SuperLyricX 插件 API 源文件，基准提交 `c58d561e94ed099d8df640ff819ac5a29ec74bf5`
- HookTool 4.0.0（`hooktool-kt`、`hooktool-xposed`）
- libxposed API 102.0.0 与 DexKit 2.3.1

```bash
export HOST_SRC=/path/to/SuperLyricX
export ANDROID_JAR="$ANDROID_HOME/platforms/android-35/android.jar"
export XPOSED_JAR=/path/to/api-102.0.0.jar
export HOOK_KT=/path/to/hooktool-kt.jar
export HOOK_XP=/path/to/hooktool-xposed.jar
export DEXKIT_JAR=/path/to/dexkit-2.3.1.jar
export KOTLIN_STDLIB=/path/to/kotlin-stdlib.jar
bash sdk.sh
bash test.sh /path/to/qq21.apk /path/to/qq20.apk
```

### 官方模板与同版本依赖刷新

构建脚本和工作流已同步至 [SuperLyricX-Plugin-Template 的 f2f55fa](https://github.com/HChenX/SuperLyricX-Plugin-Template/tree/f2f55fa74f7abf15ffc5af7ee3f98e761dd8a1a3)，保留插件自己的命名空间、GPL 源码头与 [模板 MIT 许可](LICENSE.template)。使用 JDK 21、Gradle Wrapper 9.8 和 Android SDK 36 构建。

```bash
./gradlew --refresh-dependencies checkLicenseHeaders packageSlxp
python3 -B -m unittest discover -s tests -p 'test_*.py'
```

宿主的 `com.github.HChenX:SuperLyricX:1.0.0` 已在版本号不变的情况下重新发布。若以前在 Maven Local 发布过同坐标的旧副本，请先移走该版本目录，或用新源码重新发布到本地。`mavenLocal()` 的解析顺序早于 JitPack。使用 `sdk.sh` 时，`HOST_SRC` 也要指向更新后的宿主源码。宿主提供的 API 只用于编译，不打入插件。

### 更新日志与打包

修改 `slxp-plugin-manifest.json` 中的 `version` 和 `versionCode` 后，请在 [CHANGELOG.md](CHANGELOG.md) 中添加对应的 `## [版本号]` 和非空正文。标题中的版本号与 `version` 一致，例如 `## [1.0.2]`。缺少文件、版本不匹配或正文为空都会阻止打包。

Gradle 在 `build/outputs/slxp/` 输出 `.slxp`、`.slxp.sha256` 和 `release-notes.md`。命令行脚本默认输出到 `build/`，可用 `SLXP_OUT` 指定其他目录。两种方式都只把当前版本正文写入包内 `changelog.md`，并将它列入 `META-INF/SHA256SUMS`。发布工作流读取 `release-notes.md` 作为 GitHub Release 正文。

### 设备隔离测试

`BUILD_DEVICE_TESTS=1 bash sdk.sh` 生成 `build/device.jar`。该隔离程序使用官方源码中的校验器、过滤加载器和手机安装的 SuperLyricX，只在 Android shell（UID 2000）运行。把 `device.jar`、`.slxp` 和两版 QQ 安装包放入临时目录，设置只读后运行：

```sh
slx=$(pm path com.hchen.superlyricx | sed -n '1s/^package://p')
CLASSPATH="$slx:$PWD/device.jar" app_process /system/bin Device \
  "$PWD/io.github.whitemoon319.slx.yinli-v1.0.3.slxp" \
  "$PWD/qq21.apk" "$PWD/qq20.apk"
```

测试目录还需允许 shell 创建 `sample` 子目录。设备测试验证真实 APK 的反射绑定，并用模拟桥接验证监听注册、回声/静音时长、切歌、缺失回调和本地缓存。不会连接真实歌词接收端或修改 QQ 播放队列。

## 许可

插件源码使用 GPL-3.0-only，`LICENSE` 为完整条款。`DexScan.java` 来自 [音璃 v2.5.1](https://github.com/WhiteMoon319/Yinli/tree/v2.5.1)，已迁移包名。SuperLyricX API、HookTool、libxposed、DexKit 和 QQ 音乐安装包不随插件分发。

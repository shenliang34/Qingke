# 晴刻

Android 桌面时钟与天气小组件。默认申请 4 × 2 个桌面格，支持调整大小。项目使用原生 Java、XML 和 RemoteViews，无第三方应用依赖。

[下载最新版 Qingke.apk](https://github.com/shenliang34/Qingke/releases/latest/download/Qingke.apk) · [查看发布记录](https://github.com/shenliang34/Qingke/releases) · Android 8.0 及以上

![小米桌面给出的 340 × 184 dp 布局](design/xiaomi.png)

## 布局与操作

- 左侧显示 24 小时时间。秒数与时分基线对齐，字号约为时分的一半。日期和星期放在下一行。点按时间打开系统闹钟。
- 右侧显示天气图标、摄氏温度、城市和天气状况。点按天气会打开小米天气。小米天气使用自己的城市设置。没有安装小米天气时，会尝试用浏览器查询当前城市的天气。点按组件空白处可以打开晴刻，更换城市、手动更新天气或切换秒数显示。所有实例共用设置。
- 选择[透明](design/transparent.png)后，时间和天气直接叠在壁纸上。预览通过系统窗口显示壁纸，不读取或保存壁纸文件。桌面中没有底图或棋盘格。
- 在「组件设置」中选择「文字颜色」，可点选常用色、拖动色板，或输入六位十六进制色值（如 `#99D4FF`）。点击「完成」保存，「取消」放弃修改，「恢复默认」还原当前主题的配色。四个主题独立保存文字颜色。
- 三套配色分别是[星夜](design/dusk.png)、[江南](design/mist.png)和[晨曦](design/dawn.png)。底部保留风景细节，顶部给数字留出干净背景。[原始插画](app/src/main/res/drawable-nodpi/)由内置图像生成工具生成，[提示词](design/prompts.md)保存在项目中。
- 预览图来自手机上渲染的组件布局，图上的天气与时间代表生成时刻。桌面的最终圆角、间距和占用格数由启动器决定。

## 使用

安装 Qingke.apk 后打开晴刻，允许使用大致位置。可在「天气城市」中切换「使用当前位置」与「手动选择城市」。没有定位权限时可以手动搜索。

长按桌面空白处，选择「添加小部件」，找到「晴刻」并拖到桌面，请预留 4 × 2 格空间。小米桌面可在「安卓小部件」列表中查找。晴刻右上角的问号可以随时查看添加方法。

### 应用更新

1. 点桌面组件空白处打开晴刻，点页面底部的「检查更新」。默认从公开仓库 `shenliang34/Qingke` 获取最新正式版，检查和下载进度会显示在按钮上。
2. 如需更换来源，在「组件设置 → 更新设置」中输入公开仓库网址或 `用户名/仓库名`，点「保存」。网络不便时，可在同一处点「本地 APK」选择已下载的文件。
3. 查看新旧版本。首次更新如提示需要授权，请允许晴刻安装应用，返回后在 Android 系统界面确认。正常覆盖更新会保留设置和桌面组件。

仅在手动检查时访问 GitHub，不使用账号令牌。先读取 `Qingke.json` 确认构建号，已是最新版时无需下载 APK。有新版时，晴刻核对本机安装包中的三张背景图，内容一致就从 GitHub 只下载其余两段数据，在私有缓存中重建完整 APK。若图片已变、服务器不支持分段或重建校验失败，则下载完整包。只发布了 APK 的旧版仓库也可使用，但检查时可能需要下载完整文件。

有版本说明时会校验完整 APK 的 SHA-256。无论从网络还是本地更新，晴刻都会检查包名、签名和版本号，只允许同签名的更新版本。选取本地 APK 只读取这一个文件。安装失败时请先检查版本号和签名，避免卸载导致数据丢失。

时间使用系统 [TextClock](https://developer.android.com/reference/android/widget/TextClock)，按手机的时间与时区显示。桌面可见时走秒，无需常驻服务。

### 定位和天气

- 晴刻只请求前台大致位置。打开应用、点按天气时会按需重新定位。点击「天气更新」可主动刷新。没有后台定位权限，也不保留历史轨迹。后台约每小时更新一次天气，使用最近一次选定或定位的地点。
- 自动模式优先读取[小米天气公开接口](https://zhuti.designer.xiaomi.com/docs/grammar/index.html)的整组有效数据。若系统不提供数据，使用手机定位并通过 Android Geocoder 确定所在区县或城市。系统无法解析时，在 35 公里范围内匹配附近城市，找不到则显示「当前位置」。离线城市中心点来自 [ZhuYifan 的城市坐标表](https://github.com/zhuyf8899/China_City_Geolocation_List)，[MIT 许可](app/src/main/res/raw/cities_license.txt)随应用打包。城市中心点只用于候选地名。
- 定位坐标只保留到小数点后两位。天气来源在设置页标明。使用 [Open-Meteo](https://open-meteo.com/) 时，向[天气接口](https://open-meteo.com/en/docs)发送近似坐标或手选城市的坐标；手动搜索时向[城市搜索接口](https://open-meteo.com/en/docs/geocoding-api)发送搜索词。小米天气应用管理自己的地点和预报，数据来源和更新时间可能不同。
- 切换到新地点时清除旧天气，定位失败则保留上一次地点。组件重新渲染时会将超过六小时的数据标为待刷新。

## 开发

- 组件布局位于 `app/src/main/res/layout/widget.xml`。尺寸、配色和交互由 `ClockWidget.java` 控制。选择页由 `MainActivity.java` 实现。
- 可用 Android Studio 打开项目，或在本机项目目录用 PowerShell 执行 `.\build.ps1`。脚本优先使用环境变量中的 SDK 和 JDK，也支持传入 `-Sdk` 与 `-Jdk`。本机测试使用 Unity 附带的 Android SDK 36、Build Tools 34.0.0、JDK 11。生成的 Qingke.apk 使用本机 Android 调试证书签名，供开发测试使用。
- 常规打包会读取已有的 `Qingke.apk`，在上一次构建号的基础上加一，以 `app/build.gradle` 的 `versionCode` 为下限。换电脑或清理产物后发布前，请提高这个下限，确保构建号大于已发布版本。覆盖更新需要沿用原签名，密钥不要提交到仓库。
- 可选的 `.\build.ps1 -WithChecks` 会另行生成 `build/Qingke-check.apk`。在测试设备安装这个版本后，运行 `adb shell am instrument -w cn.qingke.widget/.RenderCheck`，会按不同尺寸检查时间与天气文字是否截断，并生成各主题的预览图。检查完成后使用常规版 APK 覆盖安装。

### 发布开发测试版

先推送与安装包对应的源码，再在 GitHub Releases 创建正式发布。将同一次 `.\build.ps1` 生成的 `Qingke.apk` 和 `build/Qingke.json` 一起作为附件上传，文件名大小写保持一致，并将此发布标记为 Latest。不要上传签名密钥。草稿和预发布不会用于应用内更新。标签名称不参与版本比较，判断依据是 APK 内的 Android `versionCode`。

在已配置 GitHub CLI 的仓库中，可用下列 PowerShell 命令发布。请先设置新的版本标签，并确认当前提交与安装包对应。

```powershell
$tag = Read-Host '版本标签'
gh release create $tag .\Qingke.apk .\build\Qingke.json --target (git rev-parse HEAD) --latest --title "晴刻 $tag" --generate-notes
```

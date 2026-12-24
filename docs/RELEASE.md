# 晴刻自动构建与应用内更新

晴刻用本机 [build.ps1](../build.ps1) 生成签名包，在 [GitHub Releases](https://github.com/shenliang34/Qingke/releases) 分发。手机离开电脑后，打开晴刻点「检查更新」，在 Android 系统界面确认安装。这个流程不依赖 USB。

| 本次需求 | 做到哪里 |
| --- | --- |
| 只改文档 | 核对说明和链接，不改变版本或安装包 |
| 改功能或修复问题 | 修改源码并验证，默认不升号、不生成 APK、不发布 |
| 明确要求单独打包 | 只生成并核验指定的本地产物，不公开发布 |
| 发布新版供手机更新 | 先取旧版基线，确定版本并提交源码，再构建、核验、推送源码、发布和验收 |

脚本自动编译资源与 Java、生成 DEX、对齐、签名、验签并生成更新清单。它不负责改版本名、执行真机测试、提交代码或发布。发布时在仓库根目录的同一 PowerShell 会话中依次执行下列命令。

## 1. 发布前保留上一版

先用 `git status --short --branch`、`git diff` 和 `git diff --cached` 核对分支、改动与未跟踪的新资源。确认 `origin` 指向 `shenliang34/Qingke`，本机 `gh` 对该仓库有发布权限。发布前确保原签名密钥可用。脚本在密钥缺失时会新建调试密钥，新证书无法覆盖旧版。

下面的示例使用 PowerShell 7.4 或更高版本，原生命令失败即停止。`$sdk` 和 `$jdk` 可指向其他安装位置。SDK 需提供 Android 36 与 Build Tools，本机已验证 Build Tools 34.0.0 和 JDK 11。

```powershell
$ErrorActionPreference = 'Stop'
$PSNativeCommandUseErrorActionPreference = $true
$repo = 'shenliang34/Qingke'
$latest = "https://github.com/$repo/releases/latest/download"
$unity = 'D:\Unity\2022.3.62f3\Editor\Data\PlaybackEngines\AndroidPlayer'
$sdk = "$unity\SDK"
$jdk = "$unity\OpenJDK"
$env:JAVA_HOME = $jdk
$env:Path = "$jdk\bin;$sdk\platform-tools;$env:Path"
$tools = (Get-ChildItem "$sdk\build-tools" -Directory |
    Where-Object Name -Match '^\d+\.\d+\.\d+$' |
    Sort-Object { [version]$_.Name } -Descending | Select-Object -First 1).FullName
if (!(Test-Path "$env:USERPROFILE\.android\debug.keystore")) { throw '请先恢复原签名密钥' }
```

发布前从手机使用的公开地址下载上一版，放进本次独立目录。若网络不通，可以继续本地开发，恢复后再确认线上版本。不要把本地旧包直接当作 Latest。

```powershell
$run = Join-Path $PWD ("build\release-" + [guid]::NewGuid().ToString('N'))
$null = New-Item -ItemType Directory -Path $run
curl.exe -fsSL --retry 2 "$latest/Qingke.json" -o "$run\old.json"
curl.exe -fsSL --retry 2 "$latest/Qingke.apk" -o "$run\old.apk"
$old = Get-Content "$run\old.json" -Raw | ConvertFrom-Json
if ((Get-FileHash "$run\old.apk" -Algorithm SHA256).Hash -ne $old.sha256) {
    throw '旧版 APK 与清单不一致，请重新获取配套文件'
}
```

## 2. 定版本并构建

在 [app/build.gradle](../app/build.gradle) 更新 `versionName`，正式标签使用 `v<versionName>`。把 `versionCode` 设为大于线上版本和目标手机已装版本的整数。若有本地测试包，先在手机「组件设置 → 更新设置」核对括号里的构建号。

| 命令 | 输出位置 | 实际构建号 |
| --- | --- | --- |
| `.\build.ps1 -WithChecks` | `build/Qingke-check.apk` | 取配置值与现有根目录 APK 构建号的较大值 |
| `.\build.ps1` | `Qingke.apk` 和 `build/Qingke.json` | 取配置值与现有根目录 APK 构建号加一的较大值 |

根目录没有 APK 时，两种构建都使用配置值。脚本不会回写 Gradle 文件。连续运行常规构建会继续升号。重打包后要重新核验两份产物。

**可选真机测试**　改动布局或交互时，优先在已授权的测试设备运行。只执行 `-WithChecks` 会生成检查包，测试还需要 ADB。多台设备时用 `adb -s <设备序列号>` 指定目标。

```powershell
.\build.ps1 -Sdk $sdk -Jdk $jdk -WithChecks
adb devices
adb install -r .\build\Qingke-check.apk
adb shell am instrument -w cn.qingke.widget/.RenderCheck
```

检查输出没有 `failure`，结束码为 `INSTRUMENTATION_CODE: -1`。预览图位于设备的 `/sdcard/Android/data/cn.qingke.widget/files/`。没有测试设备时记录未实测项。测试设备装过检查包后，用常规包 `adb install -r .\Qingke.apk` 恢复。保留一台旧版设备用于验证真正的应用内升级。

**常规构建**　拟发布的源码应先在本地提交，确认没有遗漏文件或混入无关改动。记录构建对应的提交，发布前不再改源码。若当前目录有其他任务尚未提交的工作，保留原目录，在独立干净的工作区按发布提交打包。只做本地开发时可以跳过提交检查。

```powershell
if (git status --porcelain) { throw '请核对并提交本次发布范围，保留其他人的工作' }
$commit = git rev-parse HEAD
.\build.ps1 -Sdk $sdk -Jdk $jdk
```

## 3. 验证并固定发布文件

使用 [apksigner](https://developer.android.com/tools/apksigner) 验签。下面的证书指纹已与 [v1.3.2](https://github.com/shenliang34/Qingke/releases/tag/v1.3.2) 的签名核对。它是公开证书的 SHA-256。私钥和口令保留在本机。不要为了让校验通过而修改指纹。

```powershell
$expected = 'eddf96d1543ceae9874af416047e8fe0543c1a17eaa8b8583112a4d9a83f308d'
$apk = "$run\Qingke.apk"
$json = "$run\Qingke.json"
Copy-Item -LiteralPath .\Qingke.apk -Destination $apk
Copy-Item -LiteralPath .\build\Qingke.json -Destination $json
$meta = Get-Content $json -Raw | ConvertFrom-Json
$badging = & "$tools\aapt2.exe" dump badging $apk
if ($badging[0] -notmatch "^package: name='cn\.qingke\.widget' versionCode='(\d+)' versionName='([^']+)'") {
    throw '包名或版本信息异常'
}
$code = [long]$Matches[1]
$name = $Matches[2]
$tag = "v$name"
if ($code -ne $meta.versionCode -or $code -le $old.versionCode) { throw '构建号不匹配或没有升号' }
$size = (Get-Item $apk).Length
if ($size -ne $meta.size -or $size -gt 64MB -or (Get-FileHash $apk -Algorithm SHA256).Hash -ne $meta.sha256) {
    throw '文件大小或 SHA-256 校验失败'
}
$manifest = & "$tools\aapt2.exe" dump xmltree --file AndroidManifest.xml $apk
if ($manifest -match 'E: instrumentation') { throw '禁止发布检查包' }
$cert = & "$tools\apksigner.bat" verify --print-certs $apk
if ($cert -notcontains "Signer #1 certificate SHA-256 digest: $expected") { throw '签名证书不一致' }
"待发布 $tag，构建号 $code，大小 $size 字节，提交 $commit"
```

清单应小于 4096 字节，核心字段为 `versionCode`、`size`、`sha256`。可选的 `artStart`、`artLength`、`artSha256` 描述签名 APK 内的背景图区间。清单由脚本生成，不手改偏移量或哈希。

## 4. 发布源码和 GitHub Release

经用户授权公开发布后执行。再核对远端最新版本、提交和标签是否变化，确认 `main` 上待推送的提交都在授权范围内。若版本已占用或其他人已发新版，先核对现状再决定是否升号。首次发布尝试遇到超时，先用 `gh release view $tag --repo $repo` 和 `git ls-remote --tags origin "refs/tags/$tag"` 确认是否已有发布、草稿或标签，避免重复发布。

```powershell
if ((git rev-parse HEAD) -ne $commit -or (git status --porcelain)) { throw '构建后源码有变化' }
if ((git branch --show-current) -ne 'main') { throw '请先确认发布分支' }
if (git ls-remote --tags origin "refs/tags/$tag") { throw '远端标签已存在，请核对历史发布' }
git push origin main
gh release create $tag $apk $json --repo $repo --target $commit --latest --title "晴刻 $name" --generate-notes
gh release view $tag --repo $repo --json tagName,url,isDraft,isPrerelease,assets
```

[gh release create](https://cli.github.com/manual/gh_release_create) 将新标签指向本次提交。可用 `--notes-file` 附带本次实际更新说明，替换 `--generate-notes`。公开正式版必须是 Latest，并且包含同一次构建的 `Qingke.apk` 和 `Qingke.json`，保留大小写。检查包、`.idsig`、签名密钥和本地配置都不上传。

## 5. 从手机使用的地址验收

先核对 Latest 标签，再从公开地址重新获取两个附件，排除草稿、旧缓存和附件混用。

```powershell
$current = gh release view --repo $repo --json tagName --jq '.tagName'
if ($current -ne $tag) { throw 'Latest 尚未指向本次发布' }
foreach ($file in 'Qingke.json','Qingke.apk') {
    curl.exe -fsSL --retry 2 "$latest/$file" -o "$run\remote-$file"
    if ((Get-FileHash "$run\remote-$file").Hash -ne (Get-FileHash "$run\$file").Hash) {
        throw "线上 $file 与本次产物不一致"
    }
}
```

**验证分段下载**　若新旧清单的背景图区间内容一致，用 [TransferCheck](../checks/TransferCheck.java) 从旧版重建新版。旧包偏移量使用 `$old.artStart`，新包偏移量使用 `$meta.artStart`。二者可能不同。

```powershell
if ($old.artSha256 -and $old.artSha256 -eq $meta.artSha256 -and $old.artLength -eq $meta.artLength) {
    $null = New-Item -ItemType Directory -Force -Path "$run\classes"
    & "$jdk\bin\javac.exe" -encoding UTF-8 -d "$run\classes" .\app\src\main\java\cn\qingke\widget\ApkTransfer.java .\checks\TransferCheck.java
    $transfer = @("$latest/Qingke.apk", "$run\old.apk", "$run\rebuilt.apk", $old.artStart,
        $meta.size, $meta.sha256, $meta.artStart, $meta.artLength, $meta.artSha256)
    & "$jdk\bin\java.exe" -cp "$run\classes" cn.qingke.widget.TransferCheck @transfer
}
```

应看到 `Verified … bytes with … downloaded`。背景变化、资源无法复用或服务器不支持分段时，应用会尝试完整下载。分段失败需单独记录，核对全量路径。若整包哈希、签名或包名不符，停止安装，修正后以更高构建号再发布，保留用户数据。

**手机验收**　旧版晴刻 → 检查更新 → 核对版本和构建号 → 用户确认 Android 安装 → 检查桌面组件、城市和主题设置 → 再点一次应显示「已是最新版本」。离线时可把同一份 `Qingke.apk` 传到手机，在「组件设置 → 更新设置 → 本地 APK」选择。覆盖更新不要卸载旧版。

**交付记录**　报告版本名、实际构建号、源码提交、Release 链接、两个公开附件校验、分段下载结果和真机验证状态。未做的验证明确标注。Paseo 微信任务通知只代表任务结束，发布结果以 GitHub 和手机验收为准。

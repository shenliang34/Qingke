param(
    [string]$UnityAndroid = "D:\Unity\2022.3.62f3\Editor\Data\PlaybackEngines\AndroidPlayer",
    [string]$Sdk = $env:ANDROID_HOME, [string]$Jdk = $env:JAVA_HOME,
    [switch]$WithChecks
)
$ErrorActionPreference = 'Stop'
if (!$Sdk -or !(Test-Path "$Sdk\platforms\android-36\android.jar")) { $Sdk = "$UnityAndroid\SDK" }
if (!$Jdk) { $Jdk = "$UnityAndroid\OpenJDK" }
$env:JAVA_HOME = $Jdk
$env:Path = "$Jdk\bin;" + $env:Path
$tools = (Get-ChildItem "$Sdk\build-tools" -Directory | Where-Object Name -Match '^\d+\.\d+\.\d+$' |
    Sort-Object { [version]$_.Name } -Descending | Select-Object -First 1).FullName
$android = "$Sdk\platforms\android-36\android.jar"
function Invoke-BuildTool([string] $Program, [string[]] $Parameters) {
    & $Program @Parameters
    if ($LASTEXITCODE -ne 0) { throw "Failed to run $Program" }
}
$src = "$PSScriptRoot\app\src\main"
$build = "$PSScriptRoot\build\run-$([guid]::NewGuid().ToString('N').Substring(0,8))"
$output = "$PSScriptRoot\Qingke.apk"
# Keep development builds distinguishable even when the release name stays the same.
$gradle = [IO.File]::ReadAllText("$PSScriptRoot\app\build.gradle")
if ($gradle -notmatch '(?m)^\s*versionCode\s+(\d+)\s*$') { throw 'Missing versionCode in app/build.gradle' }
$versionCode = [int]$Matches[1]
if ($gradle -notmatch "(?m)^\s*versionName\s+'([^']+)'\s*$") { throw 'Missing versionName in app/build.gradle' }
$versionName = $Matches[1]
if (Test-Path -LiteralPath $output) {
    $info = & "$tools\aapt2.exe" dump badging $output
    if ($LASTEXITCODE -ne 0 -or $info[0] -notmatch "^package: name='cn\.qingke\.widget' versionCode='(\d+)'") {
        throw 'Cannot read the previous Qingke.apk version.'
    }
    $versionCode = [Math]::Max($versionCode, [int]$Matches[1] + [int](!$WithChecks))
}
New-Item -ItemType Directory -Force "$build\java","$build\classes","$build\dex" | Out-Null
Invoke-BuildTool "$tools\aapt2.exe" @('compile','--dir',"$src\res",'-o',"$build\res.zip",'--no-crunch')
$manifest = [IO.File]::ReadAllText("$src\AndroidManifest.xml").Replace('<manifest ', '<manifest package="cn.qingke.widget" ')
if ($WithChecks) {
    $manifest = $manifest.Replace('</manifest>', '<instrumentation android:name=".RenderCheck" android:targetPackage="cn.qingke.widget"/></manifest>')
    Copy-Item -LiteralPath "$PSScriptRoot\checks\RenderCheck.java" -Destination "$build\java\RenderCheck.java"
    $output = "$PSScriptRoot\build\Qingke-check.apk"
}
[IO.File]::WriteAllText("$build\AndroidManifest.xml",$manifest)
Invoke-BuildTool "$tools\aapt2.exe" @('link','--manifest',"$build\AndroidManifest.xml",'-I',$android,'-o',"$build\raw.apk",'--java',"$build\java",'--min-sdk-version','26','--target-sdk-version','35','--version-code',"$versionCode",'--version-name',$versionName,"$build\res.zip")
$files = (Get-ChildItem "$src\java","$build\java" -Recurse -Filter *.java).FullName
Invoke-BuildTool "$Jdk\bin\javac.exe" (@('-encoding','UTF-8','-source','8','-target','8','-Xlint:-options','-classpath',$android,'-d',"$build\classes") + $files)
Invoke-BuildTool "$Jdk\bin\jar.exe" @('cf',"$build\classes.jar",'-C',"$build\classes",'.')
Invoke-BuildTool "$tools\d8.bat" @('--min-api','26','--lib',$android,'--output',"$build\dex","$build\classes.jar")
Invoke-BuildTool "$Jdk\bin\jar.exe" @('uf',"$build\raw.apk",'-C',"$build\dex",'classes.dex')
Invoke-BuildTool "$tools\zipalign.exe" @('-f','4',"$build\raw.apk","$build\aligned.apk")
$key = "$env:USERPROFILE\.android\debug.keystore"
if (!(Test-Path $key)) {
    New-Item -ItemType Directory -Force "$env:USERPROFILE\.android" | Out-Null
    Invoke-BuildTool "$Jdk\bin\keytool.exe" @('-genkeypair','-keystore',$key,'-storepass','android','-keypass','android','-alias','androiddebugkey','-keyalg','RSA','-validity','10000','-dname','CN=Android Debug,O=Android,C=US')
}
Invoke-BuildTool "$tools\apksigner.bat" @('sign','--ks',$key,'--ks-key-alias','androiddebugkey','--ks-pass','pass:android','--key-pass','pass:android','--out',"$build\signed.apk","$build\aligned.apk")
Invoke-BuildTool "$tools\apksigner.bat" @('verify',"$build\signed.apk")
if (!$WithChecks) {
    # Byte offsets in the final signed APK. Use a one-to-one encoding only to search binary data.
    $bytes = [IO.File]::ReadAllBytes("$build\signed.apk")
    $encoding = [Text.Encoding]::GetEncoding(28591)
    $binary = $encoding.GetString($bytes)
    $metadata = [ordered]@{
        versionCode = $versionCode
        size = $bytes.Length
        sha256 = (Get-FileHash -LiteralPath "$build\signed.apk" -Algorithm SHA256).Hash.ToLowerInvariant()
    }
    $start = $bytes.Length
    $end = 0
    foreach ($art in 'dawn','dusk','mist') {
        $image = [IO.File]::ReadAllBytes("$src\res\drawable-nodpi\$art.png")
        $at = $binary.IndexOf($encoding.GetString($image),[StringComparison]::Ordinal)
        if ($at -lt 0) { $end = 0; break }
        $start = [Math]::Min($start,$at)
        $end = [Math]::Max($end,$at + $image.Length)
    }
    if ($end -gt $start) {
        $sha = [Security.Cryptography.SHA256]::Create()
        try { $hash = $sha.ComputeHash($bytes,$start,$end-$start) } finally { $sha.Dispose() }
        $metadata.artStart = $start
        $metadata.artLength = $end - $start
        $metadata.artSha256 = [BitConverter]::ToString($hash).Replace('-','').ToLowerInvariant()
    }
    [IO.File]::WriteAllText("$build\Qingke.json", ($metadata | ConvertTo-Json -Compress))
}
Copy-Item -LiteralPath "$build\signed.apk" -Destination $output -Force
if (!$WithChecks) { Copy-Item -LiteralPath "$build\Qingke.json" -Destination "$PSScriptRoot\build\Qingke.json" -Force }
if (Test-Path -LiteralPath "$build\signed.apk.idsig") {
    Copy-Item -LiteralPath "$build\signed.apk.idsig" -Destination "$output.idsig" -Force
}
Write-Host "Verified $output ($versionName, build $versionCode)"

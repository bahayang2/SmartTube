[CmdletBinding()]
param(
    [ValidateSet('Build', 'Package', 'Run', 'Test')]
    [string] $Task = 'Build',
    [string] $ToolCache = (Join-Path $env:LOCALAPPDATA 'SmartTubeTools')
)

$ErrorActionPreference = 'Stop'
Set-StrictMode -Version Latest
if (![Environment]::Is64BitOperatingSystem -or $env:PROCESSOR_ARCHITECTURE -ne 'AMD64') {
    throw 'Run this build under x64 Windows PowerShell.'
}
$build = Join-Path $PSScriptRoot 'build'
$native = Join-Path $build 'native'
$legal = Join-Path $native 'legal'
$stage = Join-Path $build 'stage'
$dist = Join-Path $build 'dist'
$image = Join-Path $build 'image'
$product = 'SmartTube Bilibili'
$desktop = Join-Path $image $product
$version = (Get-Content -LiteralPath "$PSScriptRoot\src\main\resources\smarttube-version.txt" -Raw).Trim()
$icon = Join-Path $build 'SmartTube.ico'
$null = New-Item -ItemType Directory -Force -Path $ToolCache, $build, $legal, $dist, $image

function Get-VerifiedFile([string] $Name, [string] $Url, [string] $Digest) {
    $file = Join-Path $ToolCache $Name
    if (!(Test-Path -LiteralPath $file -PathType Leaf) -or
        (Get-FileHash -LiteralPath $file -Algorithm SHA256).Hash -ne $Digest) {
        Write-Host "Fetching $Name"
        & curl.exe --fail --location --retry 3 --connect-timeout 30 --max-time 1200 --output "$file.part" $Url
        if ($LASTEXITCODE -ne 0) { throw "Download failed for $Name" }
        if ((Get-FileHash -LiteralPath "$file.part" -Algorithm SHA256).Hash -ne $Digest) {
            Remove-Item -LiteralPath "$file.part" -Force
            throw "Unexpected SHA-256 for $Name"
        }
        Move-Item -LiteralPath "$file.part" -Destination $file -Force
    }
    return $file
}

function Expand-Tool([string] $Archive, [string] $Dir, [string] $Check) {
    $path = Join-Path $ToolCache $Dir
    if (!(Test-Path -LiteralPath (Join-Path $path $Check) -PathType Leaf)) {
        $null = New-Item -ItemType Directory -Force -Path $path
        & tar.exe -xf $Archive -C $path
        if ($LASTEXITCODE -ne 0 -or !(Test-Path -LiteralPath (Join-Path $path $Check))) {
            throw "Could not extract $Archive"
        }
    }
    return $path
}

function New-SmartTubeIcon {
    Add-Type -AssemblyName System.Drawing
    $inputPng = Join-Path $PSScriptRoot '..\smarttubetv\src\stfdroid\res\mipmap-nodpi\app_icon.png'
    $src = [Drawing.Image]::FromFile($inputPng)
    $writer = [IO.BinaryWriter]::new([IO.File]::Create($icon))
    try {
        $sizes = @(16, 24, 32, 48, 64, 128, 256)
        $writer.Write([uint16]0)
        $writer.Write([uint16]1)
        $writer.Write([uint16]$sizes.Count)
        $offset = 6 + 16 * $sizes.Count
        $frames = @()
        foreach ($s in $sizes) {
            $img = [Drawing.Bitmap]::new($src, $s, $s)
            $stream = [IO.MemoryStream]::new()
            try {
                $img.Save($stream, [Drawing.Imaging.ImageFormat]::Png)
                $frames += ,$stream.ToArray()
                $writer.Write([byte]($s % 256))
                $writer.Write([byte]($s % 256))
                $writer.Write([uint16]0)
                $writer.Write([uint16]1)
                $writer.Write([uint16]32)
                $writer.Write([uint32]$stream.Length)
                $writer.Write([uint32]$offset)
                $offset += $stream.Length
            } finally { $img.Dispose(); $stream.Dispose() }
        }
        foreach ($frame in $frames) { $writer.Write([byte[]]$frame) }
    } finally { $src.Dispose(); $writer.Dispose() }
}

$archive = Get-VerifiedFile 'jdk21.zip' 'https://github.com/adoptium/temurin21-binaries/releases/download/jdk-21.0.13.1%2B2/OpenJDK21U-jdk_x64_windows_hotspot_21.0.13.1_2.zip' 'bbebea1469996b276683c9299c227b294f85c847039c82633218186a4ad4fbf2'
$jdk = Expand-Tool $archive 'jdk' 'jdk-21.0.13.1+2\bin\jpackage.exe'
$env:JAVA_HOME = Join-Path $jdk 'jdk-21.0.13.1+2'
$gradle = Join-Path $env:USERPROFILE '.gradle\wrapper\dists\gradle-8.9-bin\90cnw93cvbtalezasaz0blq0a\gradle-8.9\bin\gradle.bat'
if (!(Test-Path -LiteralPath $gradle)) {
    $archive = Get-VerifiedFile 'gradle-8.9-bin.zip' 'https://services.gradle.org/distributions/gradle-8.9-bin.zip' 'd725d707bfabd4dfdc958c624003b3c80accc03f7037b5122c4b1d0ef15cecab'
    $gradle = Join-Path (Expand-Tool $archive 'gradle' 'gradle-8.9\bin\gradle.bat') 'gradle-8.9\bin\gradle.bat'
}
$archive = Get-VerifiedFile 'libmpv.7z' 'https://github.com/zhongfly/mpv-winbuild/releases/download/2026-12-27-aa2027d87d/mpv-dev-lgpl-x86_64-20261227-git-aa2027d87d.7z' '79fe4a661ba6fb37abf00f95f7db3ed244584800db45826838719c5f9946bcdc'
$mpv = Expand-Tool $archive 'mpv' 'libmpv-2.dll'
Copy-Item -LiteralPath "$mpv\libmpv-2.dll" -Destination $native -Force
$webVersion = '1.0.4191.47'
$package = "microsoft.web.webview2.$webVersion.nupkg"
$archive = Get-VerifiedFile $package "https://api.nuget.org/v3-flatcontainer/microsoft.web.webview2/$webVersion/$package" 'f492bbf547d0da329553b6727435b677579b1e9f91cc9e4a1ad029366d5f23d0'
$webview = Expand-Tool $archive "webview-$webVersion" 'lib\net462\Microsoft.Web.WebView2.Core.dll'
foreach ($dll in 'Microsoft.Web.WebView2.Core.dll', 'Microsoft.Web.WebView2.WinForms.dll') {
    Copy-Item -LiteralPath "$webview\lib\net462\$dll" -Destination $native -Force
}
Copy-Item -LiteralPath "$webview\runtimes\win-x64\native\WebView2Loader.dll" -Destination $native -Force
Copy-Item -LiteralPath "$webview\LICENSE.txt" -Destination "$legal\WebView2-LICENSE.txt" -Force
Copy-Item -LiteralPath "$webview\NOTICE.txt" -Destination "$legal\WebView2-NOTICE.txt" -Force
Copy-Item -LiteralPath "$PSScriptRoot\..\LICENSE" -Destination "$legal\SmartTube-LICENSE.txt" -Force
Copy-Item -LiteralPath "$PSScriptRoot\THIRD-PARTY.md" -Destination $legal -Force
$licenses = @(
    Get-VerifiedFile 'mpv-Copyright.txt' 'https://raw.githubusercontent.com/mpv-player/mpv/aa2027d87dabf4f7bdb546ba12d207312dc514eb/Copyright' 'bfe9ee4cceabcb8ecbfadf208d04156f73d801e6a57369a5606bb8341e204a23'
    Get-VerifiedFile 'LGPL-2.1.txt' 'https://raw.githubusercontent.com/mpv-player/mpv/aa2027d87dabf4f7bdb546ba12d207312dc514eb/LICENSE.LGPL' '72b672113d642cbb8ef5dcc76938db801983c56e50b1400ab930f1a64d6dc8d9'
    Get-VerifiedFile 'Apache-2.0.txt' 'https://www.apache.org/licenses/LICENSE-2.0.txt' 'cfc7749b96f63bd31c3c42b5c471bf756814053e847c10f3eb003417bc523d30'
    Get-VerifiedFile 'jna-LICENSE.txt' 'https://raw.githubusercontent.com/java-native-access/jna/5.17.0/LICENSE' '07c938b23950ab7d47a24ef35f9f5da3a05ae164278dc959ad6994135ed59ff1'
    Get-VerifiedFile 'Skia-LICENSE.txt' 'https://raw.githubusercontent.com/google/skia/fd05acd188b03cf6b211876b32b9903ab96e5722/LICENSE' '5f787c1dee3c56547f09ccc2906ab5f5293c4d8dd6c8654e573216c38e908dbd'
)
foreach ($file in $licenses) { Copy-Item -LiteralPath $file -Destination $legal -Force }

New-SmartTubeIcon
$csc = "$env:WINDIR\Microsoft.NET\Framework64\v4.0.30319\csc.exe"
& $csc /nologo /target:winexe /platform:x64 /optimize+ /codepage:65001 "/win32icon:$icon" `
    "/out:$native\SmartTubeLogin.exe" /reference:System.Windows.Forms.dll /reference:System.Drawing.dll `
    "/reference:$native\Microsoft.Web.WebView2.Core.dll" "/reference:$native\Microsoft.Web.WebView2.WinForms.dll" `
    "$PSScriptRoot\login\SignIn.cs"
if ($LASTEXITCODE -ne 0) { throw 'Unable to build the WebView2 sign-in application.' }

$tasks = @('stage')
if ($Task -eq 'Test') { $tasks += ':test' }
& $gradle --project-dir $PSScriptRoot --max-workers=8 --console=plain @tasks
if ($LASTEXITCODE -ne 0) { throw 'Desktop Gradle build failed.' }

if ($Task -eq 'Run') {
    & "$env:JAVA_HOME\bin\java.exe" -Xmx512m -XX:MaxDirectMemorySize=256m '-Dfile.encoding=UTF-8' -cp "$stage\*" com.liskovsoft.bilibili.MainKt
    if ($LASTEXITCODE -ne 0) { throw 'SmartTube closed unexpectedly.' }
}
if ($Task -ne 'Package') { return }

$archive = Get-VerifiedFile 'wix.zip' 'https://github.com/wixtoolset/wix3/releases/download/wix3141rtm/wix314-binaries.zip' '6ac824e1642d6f7277d0ed7ea09411a508f6116ba6fae0aa5f2c7daa2ff43d31'
$wix = Expand-Tool $archive 'wix' 'candle.exe'
$env:Path = "$wix;$env:Path"
$pack = "$env:JAVA_HOME\bin\jpackage.exe"
$modules = 'java.base,java.desktop,java.logging,java.management,java.naming,java.net.http,java.sql,java.xml,jdk.charsets,jdk.crypto.ec,jdk.localedata,jdk.unsupported'
$runningJava = @(Get-Process -Name java -ErrorAction SilentlyContinue | ForEach-Object { $_.Path })
if ($runningJava -contains "$desktop\runtime\bin\java.exe") {
    $image = Join-Path $build 'tmp'
    $desktop = Join-Path $image $product
    if ($runningJava -contains "$desktop\runtime\bin\java.exe") {
        throw 'Both application images are in use. Close one before packaging.'
    }
    Write-Warning "The desktop image is running. Packaging from $desktop instead."
}
$release = Join-Path $desktop 'runtime\release'
$metadata = Join-Path $desktop 'app\.jpackage.xml'
$ready = (Test-Path -LiteralPath $release) -and (Test-Path -LiteralPath $metadata) -and
    (Test-Path -LiteralPath "$desktop\runtime\bin\java.exe") -and
    ((Get-Content -LiteralPath $release -Raw).Contains('JAVA_VERSION="21.0.13.1"')) -and
    ((Get-Content -LiteralPath $metadata -Raw).Contains("<app-version>$version</app-version>"))
if ($ready) {
    $runtimeModules = ((Get-Content -LiteralPath $release | Where-Object { $_.StartsWith('MODULES=') }) -split '"')[1] -split ' '
    foreach ($module in ($modules -split ',')) { if ($runtimeModules -notcontains $module) { $ready = $false } }
}
if (!$ready) {
    if (Test-Path -LiteralPath $desktop) { Remove-Item -LiteralPath $desktop -Recurse -Force }
    & $pack --type app-image --name $product --input $stage --dest $image --main-jar SmartTube.jar `
        --main-class com.liskovsoft.bilibili.MainKt --app-version $version --icon $icon `
        --vendor 'SmartTube Bilibili' --description 'SmartTube Bilibili desktop player' `
        --jlink-options '--strip-debug --no-header-files --no-man-pages' --add-modules $modules
    if ($LASTEXITCODE -ne 0) { throw 'jpackage app-image failed.' }
    Remove-Item -LiteralPath "$desktop\app\$product.cfg" -Force
} else {
    & robocopy.exe $stage "$desktop\app" /MIR /XF .jpackage.xml /IS /IT /R:2 /W:1 /NFL /NDL /NJH /NJS /NP
    if ($LASTEXITCODE -ge 8) { throw 'Could not synchronize the packaged application. Close SmartTube before building.' }
}
if (!(Test-Path -LiteralPath "$desktop\runtime\bin\java.exe")) { throw 'Missing bundled Java launcher.' }
if (Test-Path -LiteralPath "$desktop\$product.exe") { Remove-Item -LiteralPath "$desktop\$product.exe" -Force }
& $csc /nologo /target:winexe /platform:x64 /optimize+ /codepage:65001 "/win32icon:$icon" `
    "/out:$desktop\$product.exe" /reference:System.Windows.Forms.dll "$PSScriptRoot\Launcher.cs"
if ($LASTEXITCODE -ne 0) { throw 'Unable to build the Windows launcher.' }
$msi = "$dist\$product-$version.msi"
if (Test-Path -LiteralPath $msi) { Remove-Item -LiteralPath $msi -Force }
& $pack --type msi --app-image $desktop --name $product --dest $dist --app-version $version `
    --vendor 'SmartTube Bilibili' --install-dir 'SmartTube Bilibili' --win-per-user-install `
    --win-menu --win-menu-group 'SmartTube Bilibili' --win-shortcut --win-upgrade-uuid 'f4601ed3-48c5-4c5b-8997-0e1b10088276'
if ($LASTEXITCODE -ne 0) { throw 'jpackage MSI failed.' }
$installer = "$dist\SmartTube-Bilibili-x64.msi"
Move-Item -LiteralPath $msi -Destination $installer -Force
$portable = "$dist\SmartTube-Bilibili-x64.zip"
& tar.exe -a -cf $portable -C $image $product
if ($LASTEXITCODE -ne 0) { throw 'Portable ZIP failed.' }
$hashes = Get-FileHash -LiteralPath $installer, $portable -Algorithm SHA256
$hashes | ForEach-Object { $_.Hash.ToLowerInvariant() + '  ' + [IO.Path]::GetFileName($_.Path) } |
    Set-Content -LiteralPath "$dist\SHA256SUMS.txt" -Encoding ascii
$hashes | Format-Table -AutoSize

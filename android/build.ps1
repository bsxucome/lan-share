param(
    [string]$SdkRoot = $env:ANDROID_SDK_ROOT,
    [string]$JdkRoot = $env:JAVA_HOME,
    [string]$ZxingJar,
    [string]$OutFile = "$PSScriptRoot/build/LanShare-Android.apk"
)

$ErrorActionPreference = 'Stop'
function Invoke-Checked($Executable, $Arguments) {
    & $Executable @Arguments
    if ($LASTEXITCODE -ne 0) { throw "$Executable exited with code $LASTEXITCODE" }
}

if (!$SdkRoot) {
    $SdkRoot = $env:ANDROID_HOME
}
if (!$SdkRoot) {
    $SdkRoot = Join-Path $env:LOCALAPPDATA 'Android/Sdk'
}
$sdkTools = Join-Path $SdkRoot 'build-tools/36.0.0'
$platform = Join-Path $SdkRoot 'platforms/android-35/android.jar'
$java = Join-Path $JdkRoot 'bin'
$output = [IO.Path]::GetFullPath($OutFile)
$releaseVersion = (Get-Content -Raw -LiteralPath (Join-Path $PSScriptRoot '../package.json') | ConvertFrom-Json).version
if ($releaseVersion -notmatch '^(0|[1-9][0-9]{0,2})\.(0|[1-9][0-9]{0,2})\.(0|[1-9][0-9]{0,2})$') {
    throw 'Expected a three-part release version in package.json, with each component below 1000'
}
$versionCode = [int]$Matches[1] * 1000000 + [int]$Matches[2] * 1000 + [int]$Matches[3]
foreach ($required in @($platform, "$sdkTools/aapt2.exe", "$java/javac.exe")) {
    if (!(Test-Path -LiteralPath $required -PathType Leaf)) { throw "Missing Android/JDK build dependency: $required" }
}

$build = (New-Item -ItemType Directory -Force "$PSScriptRoot/build").FullName
$version = (New-Item -ItemType Directory -Force (Join-Path $build ([Guid]::NewGuid().ToString('N')))).FullName
$classes = (New-Item -ItemType Directory -Force "$version/classes").FullName
$dex = (New-Item -ItemType Directory -Force "$version/dex").FullName
$generated = (New-Item -ItemType Directory -Force "$version/generated").FullName
$assets = (New-Item -ItemType Directory -Force "$version/assets").FullName
Copy-Item -Path "$PSScriptRoot/assets/*" -Destination $assets
foreach ($asset in @('index.html', 'join.html', 'join.js', 'app.css', 'app.js', 'qr.js', 'icon.svg')) {
    Copy-Item -LiteralPath (Join-Path "$PSScriptRoot/../web" $asset) -Destination (Join-Path $assets "lan-web-$asset")
}
$hash = '71DE5D89341B5FCF5DD89DA7F44E84D825D0E084CDF3EC77C9ABE26B0F0CEB13'
if (!$ZxingJar) {
    $ZxingJar = "$build/zxing-core-3.5.4.jar"
    if (!(Test-Path -LiteralPath $ZxingJar)) {
        Invoke-WebRequest -Uri 'https://repo.maven.apache.org/maven2/com/google/zxing/core/3.5.4/core-3.5.4.jar' -OutFile $ZxingJar
    }
}
$ZxingJar = (Resolve-Path -LiteralPath $ZxingJar).Path
if ((Get-FileHash -LiteralPath $ZxingJar -Algorithm SHA256).Hash -ne $hash) { throw 'ZXing SHA-256 mismatch' }

Invoke-Checked "$sdkTools/aapt2.exe" @('compile','--dir',"$PSScriptRoot/res",'-o',"$version/resources.zip")
Invoke-Checked "$sdkTools/aapt2.exe" @('link','-I',$platform,'--manifest',"$PSScriptRoot/AndroidManifest.xml",
    '--version-name',$releaseVersion,'--version-code',"$versionCode",
    '--java',$generated,'-A',$assets,'-o',"$version/unsigned.apk","$version/resources.zip")
$sources = Get-ChildItem -LiteralPath "$PSScriptRoot/src",$generated -Recurse -Filter '*.java' | Select-Object -ExpandProperty FullName
Invoke-Checked "$java/javac.exe" (@('--release','8','-encoding','UTF-8','-cp',"$platform;$ZxingJar",'-d',$classes) + $sources)
Invoke-Checked "$java/jar.exe" @('cf',"$version/app.jar",'-C',$classes,'.')
Invoke-Checked "$sdkTools/d8.bat" @('--release','--min-api','23','--lib',$platform,'--output',$dex,"$version/app.jar",$ZxingJar)
Invoke-Checked "$java/jar.exe" @('uf',"$version/unsigned.apk",'-C',$dex,'classes.dex')
Invoke-Checked "$sdkTools/zipalign.exe" @('-f','4',"$version/unsigned.apk","$version/aligned.apk")

$key = "$build/lan-share-local.keystore"
if (!(Test-Path -LiteralPath $key)) {
    Invoke-Checked "$java/keytool.exe" @('-genkeypair','-keystore',$key,'-storetype','PKCS12','-storepass','android',
        '-alias','lan-share-local','-keyalg','RSA','-keysize','2048','-validity','10000','-dname','CN=LAN Share Local Build')
}
$null = New-Item -ItemType Directory -Force (Split-Path -Parent $output)
Invoke-Checked "$sdkTools/apksigner.bat" @('sign','--ks',$key,'--ks-pass','pass:android','--ks-key-alias','lan-share-local',
    '--v4-signing-enabled','false','--out',$output,"$version/aligned.apk")
Invoke-Checked "$sdkTools/apksigner.bat" @('verify','--verbose',$output)
Write-Output $output

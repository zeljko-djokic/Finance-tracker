param(
    [string]$JavaHome = $env:JAVA_HOME,
    [string]$SdkRoot = $env:ANDROID_HOME,
    [switch]$Offline
)
$ErrorActionPreference = 'Stop'
$resources = Join-Path ([Environment]::GetFolderPath('MyDocuments')) 'Codex\Local Assistant\Android'
if (-not $JavaHome) { $JavaHome = Join-Path $resources 'jdk-17' }
if (-not $SdkRoot) { $SdkRoot = Join-Path $resources 'finance-sdk' }
if (-not (Test-Path -LiteralPath (Join-Path $JavaHome 'bin\javac.exe'))) { throw 'Set -JavaHome to an installed JDK 17 directory.' }
if (-not (Test-Path -LiteralPath (Join-Path $SdkRoot 'platforms\android-35\android.jar'))) { throw 'Set -SdkRoot to an Android SDK with platform 35 and build-tools 35.0.0.' }
$env:JAVA_HOME = (Resolve-Path -LiteralPath $JavaHome).Path
$env:ANDROID_HOME = (Resolve-Path -LiteralPath $SdkRoot).Path
$env:GRADLE_USER_HOME = Join-Path $resources 'finance-gradle-cache'
$sdkProperty = $env:ANDROID_HOME.Replace('\','/')
Set-Content -LiteralPath (Join-Path $PSScriptRoot 'local.properties') -Value "sdk.dir=$sdkProperty" -Encoding utf8
$buildArgs = @('-p', $PSScriptRoot, '--no-daemon', 'testDebugUnitTest', 'lintDebug', 'assembleDebug', 'assembleDebugAndroidTest')
if ($Offline) { $buildArgs += '--offline' }
& (Join-Path $PSScriptRoot 'gradlew.bat') @buildArgs
if ($LASTEXITCODE -ne 0) { throw "Android validation failed (exit $LASTEXITCODE)." }
Write-Host (Join-Path $PSScriptRoot 'app\build\outputs\apk\debug\app-debug.apk')

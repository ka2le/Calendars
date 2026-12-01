param([switch]$SkipChecks)
$ErrorActionPreference = 'Stop'
Push-Location -LiteralPath $PSScriptRoot
try {
    if (-not $env:JAVA_HOME) {
        $candidates = @('E:/Codex/BedtimePlayer/.tools/jdk/jdk-21.0.12.1+1', 'C:/Program Files/Android/Android Studio/jbr')
        $env:JAVA_HOME = $candidates | Where-Object { Test-Path -LiteralPath "$_/bin/java.exe" } | Select-Object -First 1
    }
    if (-not $env:JAVA_HOME) { throw 'Set JAVA_HOME to JDK 17 or 21.' }
    if (-not $env:GRADLE_USER_HOME -and (Test-Path 'E:/Codex/BedtimePlayer/.tools/gradle-home')) { $env:GRADLE_USER_HOME = 'E:/Codex/BedtimePlayer/.tools/gradle-home' }
    if (-not (Test-Path 'local.properties') -and $env:ANDROID_HOME) { ('sdk.dir=' + $env:ANDROID_HOME.Replace('\','/')) | Set-Content local.properties }
    New-Item -ItemType Directory -Force '.signing','dist' | Out-Null
    if (-not (Test-Path '.signing/debug.keystore')) {
        & "$env:JAVA_HOME/bin/keytool.exe" -genkeypair -keystore .signing/debug.keystore -storepass android -alias androiddebugkey -keypass android -keyalg RSA -keysize 2048 -validity 10000 -dname 'CN=Calendars Development'
        if ($LASTEXITCODE) { throw 'Could not generate signing key.' }
    }
    $tasks = @(if ($SkipChecks) { 'assembleDebug' } else { 'testDebugUnitTest'; 'assembleDebug'; 'assembleRelease' })
    & ./gradlew.bat @tasks --no-daemon --console=plain
    if ($LASTEXITCODE) { throw 'Build failed.' }
    $apk = if ($SkipChecks) { 'app/build/outputs/apk/debug/app-debug.apk' } else { 'app/build/outputs/apk/release/app-release.apk' }
    Copy-Item -LiteralPath $apk -Destination 'dist/Calendars.apk'
} finally { Pop-Location }


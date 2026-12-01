param([Parameter(Mandatory=$true)][string]$Device)
$ErrorActionPreference = 'Stop'
$adb = if ($env:ANDROID_HOME) { Join-Path $env:ANDROID_HOME 'platform-tools/adb.exe' } else { Join-Path $env:LOCALAPPDATA 'Android/Sdk/platform-tools/adb.exe' }
& $adb -s $Device install -r "$PSScriptRoot/dist/Calendars.apk"
if ($LASTEXITCODE) { throw 'Installation failed.' }

# MN1 Browser on an Android device over adb (Wi-Fi or USB). For development.
#   .\Tools\Device.ps1 connect <ip:port>    adb over Wi-Fi (wireless debugging)
#   .\Tools\Device.ps1 install              installs Build\MN1Browser.apk
#   .\Tools\Device.ps1 start [url]          opens the app (optionally on a page)
#   .\Tools\Device.ps1 stop
#   .\Tools\Device.ps1 log [seconds]        the app's lines from logcat, after waiting that long
#   .\Tools\Device.ps1 shot <file.png>      a picture of the phone's own screen
# $env:MN1_BRIGHTNESS = '0' makes start set the ELF-MN1's backlight to that level once connected.
# adb: $env:ADB, else adb on the PATH, else the one in Unity's Android SDK.
param(
    [Parameter(Mandatory = $true, Position = 0)][string]$Command,
    [Parameter(Position = 1)][string]$A = ""
)
$adb = $env:ADB
if (-not $adb) { $cmd = Get-Command adb -ErrorAction SilentlyContinue; if ($cmd) { $adb = $cmd.Source } }
if (-not $adb) {
    $adb = Get-ChildItem 'C:\Program Files\Unity\Hub\Editor\*\Editor\Data\PlaybackEngines\AndroidPlayer\SDK\platform-tools\adb.exe' -ErrorAction SilentlyContinue |
        Select-Object -Last 1 -ExpandProperty FullName
}
if (-not $adb) { Write-Output 'adb not found: set $env:ADB'; exit 1 }
$package = 'com.ahi.mn1browser'
$root = Split-Path $PSScriptRoot -Parent

switch ($Command) {
    'connect' { & $adb connect $A }
    'install' {
        $apk = Join-Path $root 'Build\MN1Browser.apk'
        Write-Output ("installing {0} ({1:0} MB, {2})" -f $apk, ((Get-Item $apk).Length / 1MB), (Get-Item $apk).LastWriteTime)
        & $adb install -r $apk
    }
    'start' {
        & $adb logcat -c
        $extra = @()
        if ($A -ne '') { $extra += @('--es', 'url', "'$A'") }
        if ($env:MN1_BRIGHTNESS) { $extra += @('--ei', 'mn1_brightness', $env:MN1_BRIGHTNESS) }
        if ($env:MN1_MEASURE_LAG -eq '1') { $extra += @('--ei', 'measure_lag', '1') }
        & $adb shell am start -n "$package/com.unity3d.player.UnityPlayerGameActivity" @extra
    }
    'stop' { & $adb shell am force-stop $package }
    'log' {
        $seconds = if ($A -ne '') { [int]$A } else { 10 }
        Start-Sleep -Seconds $seconds
        & $adb logcat -d -s WebEye:* Unity:* AndroidRuntime:E | Select-String -Pattern 'WebEye|Exception|Error|error|SRD|Mn1Connect' | Select-Object -Last 80 | ForEach-Object { $_.Line }
    }
    'shot' {
        & $adb shell screencap -p /sdcard/mn1browser_shot.png
        & $adb pull /sdcard/mn1browser_shot.png $A | Select-Object -Last 1
        & $adb shell rm /sdcard/mn1browser_shot.png
    }
    default { Write-Output "unknown command: $Command"; exit 1 }
}

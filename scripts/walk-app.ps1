<#
.SYNOPSIS
    Walks the whole patched TikTok on a release phone or an emulator and writes the
    walk-receipt.json the release reads.

.DESCRIPTION
    Patches -Package's app from the bundle being released with patch-for-device.ps1 and installs
    it (or, with -AuditBuild, walks the build already installed from that receipt), then opens
    every screen the patches reach: For You and Following with swipes, the comment and share
    sheets, search, the Friends, Inbox and Profile tabs and Inbox's Activity page. It then opens
    every Hushfeed settings page from the home page, scrolls it to its end and goes Back home,
    folds About open and shut, and runs Search settings.
    For TikTok Lite it checks a 30-second launch at zero media volume, then opens
    Hushfeed settings from the app icon. The receipt marks that shorter check separately.
    Hushfeed opens from Profile's menu, or from a long press on Home when that route has no
    Hushfeed row. After each step
    the app has to still be the foreground app on the same process. Logcat's crash lines for it
    decide the rest.

    The walk only opens screens or inline sections and closes them without changing controls. Every tap targets a node from a dump
    taken after the last swipe, sheet or Back, and Test-WalkTapAllowed refuses anything labeled
    like a follow, like, message, post or quick setup. A playing video blocks uiautomator, so a
    feed dump that fails pauses the video with one tap on its long_press_layout (read from
    dumpsys) and dumps again.

    TikTok shows the language picked in its own settings whatever the phone or per-app locale
    says, so the walk finds the app's screens through its profile's labels (walk-app-core.ps1, in
    English and Italian) and Hushfeed's through its own translation tables.

    A PASS means the installed APK came from -Bundle and reached every planned screen without
    crashing or restarting. Only the Lite shortcut check leaves the app for the launcher.

    One device lease covers the install, the walk and, with -VerifyCleanApk, ART's verifier
    (verify-injected-registers.ps1) after a PASS. Taking a fresh lease for each step let another
    task take the phone in the seconds between them, twice in one release.

.EXAMPLE
    ./scripts/walk-app.ps1 -Serial $env:HUSHFEED_DEVICE_SERIAL -Bundle patches/build/release/patches-0.78.0.mpp `
        -PatchArgs @{ Apk = 'C:/fixtures/tiktok.apk'; Keystore = 'C:/keys/device.keystore'; KeyAlias = 'Morphe' }

.EXAMPLE
    ./scripts/walk-app.ps1 -Serial $env:HUSHFEED_DEVICE_SERIAL -Package com.zhiliaoapp.musically.go `
        -PatchArgs @{ Apk = 'C:/fixtures/lite/tiktok-lite.apk' } -Out build/walk/lite/walk.json

#>
[CmdletBinding()]
param(
    [Parameter(Mandatory = $true)][string]$Serial,
    # The app to walk, one of the packages in walk-app-core.ps1's $WalkProfiles.
    [string]$Package = 'com.zhiliaoapp.musically',
    # The bundle the receipt vouches for.
    [string]$Bundle,
    # Walk the build already installed, described by the .audit-build.json patch-for-device.ps1
    # left beside its APK, instead of patching and installing a new one.
    [string]$AuditBuild,
    # The exact signed APK beside -AuditBuild, or an explicit path if the receipt was renamed.
    [string]$PatchedApk,
    [string]$LeaseDir = $env:HUSHFEED_DEVICE_LEASE_DIR,
    [string]$ChatIdentity = $env:HUSHFEED_CHAT_IDENTITY,
    [string]$Out,
    [string]$Query = 'cats',
    # Passed to patch-for-device.ps1 as they are: Apk, DesktopJar, Java, Keystore, KeyAlias,
    # KeystoreType, KeystorePassword, KeyPassword, Exclude, Option, OutDir.
    [hashtable]$PatchArgs = @{},
    # The clean vendor APK. After a PASS, verify-injected-registers.ps1 compares it with the
    # walked APK and runs ART's verifier on -Serial under the walk's own lease.
    [string]$VerifyCleanApk,
    # The release holds this lease through both apps. A standalone walk takes its own.
    [object]$DeviceLease
)
$ErrorActionPreference = 'Stop'
Set-StrictMode -Version 3.0
[Console]::OutputEncoding = [Text.Encoding]::UTF8

$root = Split-Path -Parent $PSScriptRoot
. (Join-Path $PSScriptRoot 'common.ps1')
. (Join-Path $PSScriptRoot 'device-lease.ps1')
. (Join-Path $PSScriptRoot 'walk-receipt.ps1')
. (Join-Path $PSScriptRoot 'walk-app-core.ps1')

$appProfile = Get-WalkProfile $Package
$WalkPackage = $appProfile.Package
$WalkLabels = $appProfile.Labels
$appName = $appProfile.App
$receiptProfile = Get-WalkProfileName $WalkPackage
$lite = $receiptProfile -ceq 'tiktok-lite-smoke-v1'
if (-not $receiptProfile) { throw "walk-receipt.ps1 has no receipt profile for $WalkPackage." }

if (-not $LeaseDir) { throw '-LeaseDir or HUSHFEED_DEVICE_LEASE_DIR names the shared device lease folder.' }
if (-not $ChatIdentity) { throw '-ChatIdentity or HUSHFEED_CHAT_IDENTITY names who is driving the phone.' }
if (-not $Out) { $Out = Join-Path $root 'build/walk/walk-receipt.json' }
$work = Split-Path -Parent ([IO.Path]::GetFullPath($Out))
$dumps = Join-Path $work 'screens'
if (Test-Path -LiteralPath $dumps) { Remove-Item -LiteralPath $dumps -Recurse -Force }
New-Item -ItemType Directory -Path $dumps -Force | Out-Null
$logPath = Join-Path $work 'walk-log.txt'
Set-Content -LiteralPath $logPath -Value @() -Encoding UTF8
function Write-WalkLog([string]$Message) {
    $line = "[walk] $([DateTime]::Now.ToString('HH:mm:ss')) $Message"
    Write-Host $line
    Add-Content -LiteralPath $logPath -Value $line -Encoding UTF8
}

# The bundle patch-for-device.ps1 patches with is the release bundle; the receipt can only
# vouch for -Bundle when they're the same bytes.
$releaseBundle = Get-ReleaseBundlePath -Root $root
if (-not $Bundle) { $Bundle = $releaseBundle }
foreach ($path in $Bundle, $releaseBundle) {
    if (-not (Test-Path -LiteralPath $path -PathType Leaf)) { throw "There's no bundle at $path. Build it first." }
}
$bundleSha256 = (Get-FileHash -LiteralPath $Bundle -Algorithm SHA256).Hash.ToLowerInvariant()
if ((Get-FileHash -LiteralPath $releaseBundle -Algorithm SHA256).Hash.ToLowerInvariant() -cne $bundleSha256) {
    throw "$Bundle and $releaseBundle differ, so an APK patched now wouldn't be patched from $Bundle."
}

$adb = Resolve-Adb
if ($VerifyCleanApk -and -not (Test-Path -LiteralPath $VerifyCleanApk -PathType Leaf)) { throw "There's no clean APK at $VerifyCleanApk." }

if ($DeviceLease) {
    Assert-DeviceLease -Lease $DeviceLease -Serial $Serial
    $script:lease = $DeviceLease
} else {
    $script:lease = New-DeviceLease -LeaseDir $LeaseDir -Serial $Serial -Project 'hushfeed' -ChatIdentity $ChatIdentity `
        -Purpose "$appName walk" -LeaseMinutes 30
}
$walkExit = 1
try {

if (-not $AuditBuild) {
    $patch = @{} + $PatchArgs
    if ($lite) {
        # The app drawer otherwise has two icons named Hushfeed.
        $patch.Lite = $true
        $patch.Option = @('Change app name|appName=Hushfeed Lite')
        $patch.Exclude = @()
    }
    $patch.Serial = $Serial; $patch.LeaseDir = $LeaseDir; $patch.ChatIdentity = $ChatIdentity; $patch.Lease = $script:lease
    if (-not $patch.ContainsKey('OutDir')) { $patch.OutDir = Join-Path $work 'apk' }
    Write-WalkLog "patching and installing from $releaseBundle"
    & (Join-Path $PSScriptRoot 'patch-for-device.ps1') @patch
    $AuditBuild = Join-Path $patch.OutDir "hushfeed-$(Get-BundleVersion -Root $root)-signed.apk.audit-build.json"
}
if (-not (Test-Path -LiteralPath $AuditBuild -PathType Leaf)) { throw "There's no build receipt at $AuditBuild." }
$build = Get-Content -LiteralPath $AuditBuild -Raw | ConvertFrom-Json
if ([string]$build.bundle.sha256 -ine $bundleSha256) {
    throw "The installed build was patched with bundle $($build.bundle.sha256), not $bundleSha256 ($Bundle)."
}
if ($build.schemaVersion -ne 2) { throw 'The walk needs a schema 2 device-build receipt with complete native APK identity.' }
if (-not $PatchedApk) {
    if (-not $AuditBuild.EndsWith('.audit-build.json', [StringComparison]::OrdinalIgnoreCase)) {
        throw '-PatchedApk is required when the device-build receipt has been renamed.'
    }
    $PatchedApk = $AuditBuild.Substring(0, $AuditBuild.Length - '.audit-build.json'.Length)
}
$identityArgs = @{ ApkPath = $PatchedApk; ReceiptPath = $AuditBuild; BundlePath = $Bundle; GitRoot = $root
    App = [pscustomobject]@{ package = $WalkPackage; version = $build.apk.versionName; versionCode = $build.apk.versionCode } }
# Only the global app has an audit profile. Both check the native build and installed APK.
$walkBuild = if ($lite) { Read-DeviceBuildIdentity @identityArgs } else { Read-AuditBuildIdentity @identityArgs }
if ($walkBuild.status -cne 'verified') { throw 'The walk has no verified native build identity.' }
$apkSha256 = ([string]$walkBuild.apk.sha256).ToLowerInvariant()

$planned = [Collections.Generic.List[string]]::new()
$reached = [Collections.Generic.List[string]]::new()
$faults = [Collections.Generic.List[string]]::new()
$script:dumpCount = 0
$translations = Get-HushfeedTranslations -Root $root
$remoteDump = '/sdcard/hushfeed-walk.xml'

function Invoke-WalkAdb {
    Assert-DeviceLease -Lease $script:lease -Serial $Serial
    $preference = $ErrorActionPreference
    $ErrorActionPreference = 'Continue'
    try { $said = @(& $adb -s $Serial @args 2>&1 | ForEach-Object { [string]$_ }) }
    finally { $ErrorActionPreference = $preference }
    return , $said
}

function Get-WalkForeground {
    $said = (Invoke-WalkAdb shell 'dumpsys activity activities | grep -E "topResumedActivity|ResumedActivity"') -join "`n"
    $m = [regex]::Match($said, 'ActivityRecord\{\S+ \S+ ([\w.]+)/([\w.$]+)')
    if ($m.Success) { return "$($m.Groups[1].Value)/$($m.Groups[2].Value)" }
    return ''
}


function Get-WalkInstalledIdentity {
    $paths = @(Invoke-WalkAdb shell pm path $WalkPackage | Where-Object { $_ -match '^package:' })
    if ($paths.Count -ne 1 -or $paths[0] -notmatch '^package:.*base\.apk$') {
        throw 'The walk needs one unambiguous installed base APK and no split APKs.'
    }
    $hash = ((Invoke-WalkAdb shell sha256sum $paths[0].Substring(8)) -join '').Trim().Split(' ')[0].ToLowerInvariant()
    if ($hash -cnotmatch '^[a-f0-9]{64}$') { throw 'The installed APK hash could not be read.' }
    $facts = ConvertFrom-WalkPackageDump -Text ((Invoke-WalkAdb shell dumpsys package $WalkPackage) -join [string][char]10) -ExpectedPackage $WalkPackage
    $facts | Add-Member -NotePropertyName sha256 -NotePropertyValue $hash
    return $facts
}

function Get-WalkPid {
    # adb can prefix the shell output with its own daemon startup messages.
    $lines = Invoke-WalkAdb shell "pidof $WalkPackage"
    foreach ($line in $lines) {
        if ($line -match '^\s*([1-9]\d*)\s*$') { return $Matches[1] }
    }
    return ''
}

function Assert-LiteMuted {
    $volume = (Invoke-WalkAdb shell cmd media_session volume --stream 3 --get) -join ' '
    if ($volume -notmatch '\bvolume is 0\b') { throw 'Keep media volume at zero during the Lite launch.' }
}

function Test-WalkAlive([string]$Step) {
    Update-DeviceLease -Lease $script:lease -LeaseMinutes 30
    if ($lite) { Assert-LiteMuted }
    $now = Get-WalkPid
    $top = Get-WalkForeground
    if (-not $now) { $faults.Add("$appName's process was gone after $Step"); return $false }
    if ($now -ne $script:appPid) { $faults.Add("$appName's process changed from $($script:appPid) to $now during $Step"); $script:appPid = $now; return $false }
    if (-not $top.StartsWith("$WalkPackage/", [StringComparison]::Ordinal)) { $faults.Add("$appName left the foreground during $Step ($top was on top)"); return $false }
    return $true
}

function Open-LiteShortcut {
    # The settings activity is private. Only the launcher can start the shortcut as Lite.
    Invoke-WalkAdb shell input keyevent KEYCODE_HOME | Out-Null
    Start-Sleep -Seconds 2
    $launcher = (Get-WalkForeground).Split('/')[0]
    if ($launcher -notin 'com.google.android.apps.nexuslauncher','com.android.launcher3','com.sec.android.app.launcher') {
        throw "Unsupported launcher or locked screen ($launcher)."
    }
    $nodes = Get-WalkScreen 'launcher'
    $width = ($nodes | Measure-Object Right -Maximum).Maximum
    $height = ($nodes | Measure-Object Bottom -Maximum).Maximum
    if (-not $width -or -not $height) { throw 'Could not read the launcher bounds.' }
    $icons = @()
    $horizontal = $false
    for ($page = 0; $page -lt 12; $page++) {
        if ((Get-WalkForeground).Split('/')[0] -cne $launcher) { throw 'The launcher lost focus.' }
        $icons = @(Find-UiNode -Nodes $nodes -Label '^Hushfeed Lite$' | Where-Object {
            $_.Package -ceq $launcher -and ($_.Id -ceq 'icon' -or $launcher -ceq 'com.sec.android.app.launcher')
        })
        if ($icons.Count) { break }
        # One UI can page sideways or scroll vertically, depending on the drawer sort.
        $before = Get-UiFingerprint $nodes
        if ($horizontal) {
            $y = [int]($height * 0.5)
            Invoke-WalkAdb shell input swipe ([int]($width * 0.85)) $y ([int]($width * 0.15)) $y 350 | Out-Null
            Start-Sleep -Seconds 1
        } else { Invoke-WalkSwipe $width $height }
        $nodes = Get-WalkScreen 'app drawer'
        if ((Get-UiFingerprint $nodes) -ceq $before) {
            if ($horizontal -or $launcher -cne 'com.sec.android.app.launcher') { break }
            $horizontal = $true
        }
    }
    if ($icons.Count -ne 1 -or (Get-WalkForeground).Split('/')[0] -cne $launcher) {
        throw 'Could not identify one Hushfeed Lite icon in the launcher.'
    }
    $icon = $icons[0]
    Invoke-WalkAdb shell input swipe $icon.X $icon.Y $icon.X $icon.Y 850 | Out-Null
    Start-Sleep -Seconds 1
    $menu = Get-WalkScreen 'Lite shortcut menu'
    $title = Get-WalkTitleLabel 'Open Hushfeed settings' $translations
    $shortcuts = @(Find-UiNode -Nodes $menu -Label "^Hushfeed$|$title" | Where-Object {
        $item = $_
        $item.Package -ceq $launcher -and $item.Id -cne 'icon' -and -not ($nodes | Where-Object {
            $_.X -eq $item.X -and $_.Y -eq $item.Y -and $_.Text -ceq $item.Text
        })
    })
    if ($shortcuts.Count -ne 1 -or (Get-WalkForeground).Split('/')[0] -cne $launcher) {
        throw 'Could not identify one Hushfeed shortcut in the Lite icon menu.'
    }
    Invoke-WalkTap $shortcuts[0] 'Open Hushfeed settings' 3000
    if ((Get-WalkForeground) -cne "$WalkPackage/app.morphe.extension.tiktok.settings.HushfeedSettingsActivity") {
        throw 'The Lite shortcut did not open HushfeedSettingsActivity.'
    }
    Complete-WalkScreen 'settings: launcher shortcut'
}

function Suspend-WalkVideo {
    # One tap on the playing video's own surface pauses it. dumpsys reads the view tree while
    # the video plays, where uiautomator can't.
    $top = Invoke-WalkAdb shell dumpsys activity top
    $layout = $top | Where-Object { $_ -match 'app:id/long_press_layout\}' } | ForEach-Object {
        $m = [regex]::Match($_, ' 0,0-(\d+),(\d+) ')
        if ($m.Success -and [int]$m.Groups[1].Value -gt 400) { [pscustomobject]@{ W = [int]$m.Groups[1].Value; H = [int]$m.Groups[2].Value } }
    } | Select-Object -First 1
    $before = Get-WalkForeground
    if (-not $layout -or -not $before.StartsWith("$WalkPackage/", [StringComparison]::Ordinal)) { return $false }
    Invoke-WalkAdb shell input tap ([int]($layout.W / 2)) ([int]($layout.H / 2)) | Out-Null
    Start-Sleep -Milliseconds 1500
    # On a LIVE preview the same tap opens the LIVE room, which never stops drawing.
    $after = Get-WalkForeground
    if ($after -and $after -ne $before) { Invoke-WalkBack 'the page the pause tap opened'; return $false }
    # uiautomator can't idle while TikTok still draws, and a freshly booted emulator kept drawing
    # after the pause: every dump failed for seven minutes after search in the 0.80.0 release walk.
    for ($i = 0; $i -lt 6; $i++) {
        Invoke-WalkAdb shell dumpsys gfxinfo $WalkPackage reset | Out-Null
        Start-Sleep -Seconds 2
        if (((Invoke-WalkAdb shell dumpsys gfxinfo $WalkPackage) -join ' ') -match 'Total frames rendered: 0\b') { break }
    }
    return $true
}

function Get-WalkScreen([string]$Name, [switch]$AllowPause) {
    # Three quick tries weren't enough on a busy phone: the 0.83.0 walk ended PARTIAL twice on screens
    # uiautomator couldn't read, so the last two wait longer. A crash or a hang still fails the walk.
    $waits = 2, 2, 6, 12, 0
    for ($attempt = 1; $attempt -le $waits.Count; $attempt++) {
        $local = Join-Path $dumps 'last.xml'
        Remove-Item -LiteralPath $local -Force -ErrorAction SilentlyContinue
        Invoke-WalkAdb shell "rm -f $remoteDump; uiautomator dump $remoteDump >/dev/null 2>&1" | Out-Null
        Invoke-WalkAdb pull $remoteDump $local | Out-Null
        if (Test-Path -LiteralPath $local) {
            $xml = [IO.File]::ReadAllText($local, [Text.Encoding]::UTF8)
            if ($xml.Contains('</hierarchy>')) {
                $script:dumpCount++
                $safe = ($Name -replace '[^\w]+', '-').Trim('-')
                Move-Item -LiteralPath $local -Destination (Join-Path $dumps ('{0:d3}-{1}.xml' -f $script:dumpCount, $safe)) -Force
                $nodes = @(ConvertFrom-UiDump -Xml $xml)
                if ($nodes.Count -gt 0) { return , $nodes }
            }
        }
        if ($AllowPause -and $attempt -eq 1) { [void](Suspend-WalkVideo) } else { Start-Sleep -Seconds $waits[$attempt - 1] }
        if ($attempt -eq 3) { Write-WalkLog "$Name can't be read yet, waiting longer" }
    }
    Write-WalkLog "no UI dump for $Name"
    return , @()
}

function Save-WalkShot([string]$Name) {
    $safe = ($Name -replace '[^\w]+', '-').Trim('-')
    $local = Join-Path $dumps ('{0:d3}-{1}.png' -f $script:dumpCount, $safe)
    Invoke-WalkAdb shell 'screencap -p /sdcard/hushfeed-walk.png' | Out-Null
    Invoke-WalkAdb pull /sdcard/hushfeed-walk.png $local | Out-Null
}

function Invoke-WalkTap($Node, [string]$What, [int]$WaitMs = 2000, [string]$Title) {
    if (-not (Test-WalkTapAllowed -Node $Node -Title $Title)) { throw "Refused to tap '$($Node.Text)$($Node.Desc)' for $What." }
    Write-WalkLog "tap $What at $($Node.X),$($Node.Y)"
    Invoke-WalkAdb shell input tap $Node.X $Node.Y | Out-Null
    Start-Sleep -Milliseconds $WaitMs
}

function Invoke-WalkSwipe([int]$Width, [int]$Height, [switch]$Down) {
    # Up starts above the caption block: on a text post the creator's name reaches 0.72 of the
    # height, and a swipe that started there opened the profile on the Login2 emulator.
    $x = [int]($Width / 2)
    $from = [int]($Height * 0.55); $to = [int]($Height * 0.18)
    if ($Down) { $from = [int]($Height * 0.30); $to = [int]($Height * 0.72) }
    Invoke-WalkAdb shell input swipe $x $from $x $to 450 | Out-Null
    Start-Sleep -Milliseconds 1300
}

function Invoke-WalkBack([string]$What) {
    Write-WalkLog "back from $What"
    Invoke-WalkAdb shell input keyevent KEYCODE_BACK | Out-Null
    Start-Sleep -Milliseconds 1500
}

function Close-WalkKeyboard {
    if ((Invoke-WalkAdb shell 'dumpsys input_method | grep -c "mInputShown=true"') -join '' -match '^[1-9]') {
        Invoke-WalkBack 'the keyboard'
    }
}

function Find-WalkNav($Nodes, [string]$Label, [int]$Height) {
    @(Find-UiNode -Nodes $Nodes -Label $Label | Where-Object { $_.Desc -cmatch $Label -and $_.Top -gt $Height * 0.85 }) | Select-Object -First 1
}

# Whether TikTok's view tree still shows a bottom tab the launch dump found, at the same width.
# dumpsys reads the tree when uiautomator can't, so a tap on the tab's old spot never lands on
# a page that covers the tabs.
function Test-WalkTabShown($Node) {
    if (-not $Node -or -not $Node.Id) { return $false }
    [string[]]$tree = Invoke-WalkAdb shell dumpsys activity top
    $pattern = '\{[0-9a-f]+ V\S{8} \S{8} (-?\d+),-?\d+-(-?\d+),-?\d+ #[0-9a-f]+ app:id/' + [regex]::Escape($Node.Id) + '\}'
    $inApp = $false
    foreach ($line in $tree) {
        if ($line.StartsWith('TASK ')) { $inApp = $line.Contains(":$WalkPackage "); continue }
        if (-not $inApp) { continue }
        $m = [regex]::Match($line, $pattern)
        if ($m.Success -and [int]$m.Groups[2].Value - [int]$m.Groups[1].Value -eq $Node.Right - $Node.Left) { return $true }
    }
    return $false
}

# A feed video's own button (comments, share). LIVE previews in the feed have none, so swipe on
# until a video shows one.
function Find-WalkVideoButton([string]$Label, [string]$What, [int]$Width, [int]$Height) {
    for ($i = 0; $i -lt 8; $i++) {
        $nodes = Get-WalkScreen "before $What" -AllowPause
        $button = @(Find-UiNode -Nodes $nodes -Label $Label | Where-Object Clickable) | Select-Object -First 1
        if ($button) { return $button }
        if ($nodes -and -not (Find-WalkNav $nodes $WalkLabels.Home $Height)) {
            # Off the feed (a profile, a LIVE): Back to it, since swipes there never find a button.
            Write-WalkLog "off the feed before $What"
            if (-not (Restore-WalkTabs $What $Height)) { return $null }
            continue
        }
        Invoke-WalkSwipe $Width $Height
        if (-not (Test-WalkAlive "$What swipe")) { return $null }
    }
    return $null
}

# A button in the feed's top bar (Search, another feed's tab). Some feed items never stop drawing
# (a LIVE preview), so uiautomator can't read the screen over them: swipe on to the next video.
# The 0.80.0 release walk lost search when three dumps in a row failed over For You.
function Find-WalkTopNode([string]$Label, [string]$What, [int]$Width, [int]$Height, [scriptblock]$Unlabeled) {
    for ($i = 0; $i -lt 4; $i++) {
        $nodes = Get-WalkScreen "before $What" -AllowPause
        $node = @(Find-UiNode -Nodes $nodes -Label $Label | Where-Object { $_.Top -lt $Height * 0.15 }) | Select-Object -First 1
        if (-not $node -and $Unlabeled -and $nodes -and (Find-WalkNav $nodes $WalkLabels.Home $Height)) { $node = & $Unlabeled $nodes }
        if ($node) { return $node }
        if ($nodes -and -not (Find-WalkNav $nodes $WalkLabels.Home $Height)) {
            Write-WalkLog "off the feed before $What"
            if (-not (Restore-WalkTabs $What $Height)) { return $null }
            continue
        }
        Write-WalkLog "swipe on before $What"
        Invoke-WalkSwipe $Width $Height
        if (-not (Test-WalkAlive "$What swipe")) { return $null }
    }
    return $null
}

function Complete-WalkScreen([string]$Name) {
    if (Test-WalkAlive $Name) {
        $reached.Add($Name)
        Save-WalkShot $Name
        Write-WalkLog "reached $Name"
    } else {
        Write-WalkLog "lost $appName at $Name"
    }
}

# Leaves sheets, pages and the keyboard with Back until the bottom tabs show, never Back from
# a feed tab itself, which would close TikTok.
function Restore-WalkTabs([string]$From, [int]$Height) {
    $standIns = @($script:walkTabNodes); $standIn = 0
    for ($i = 0; $i -lt 6; $i++) {
        Close-WalkKeyboard
        $nodes = Get-WalkScreen "restore-$From" -AllowPause
        if (Find-WalkNav $nodes $WalkLabels.Home $Height) { return $nodes }
        # The comma keeps the empty list a list: a bare @() reaches the caller as $null, and
        # Find-UiNode then stopped the whole walk on $null.Text instead of logging "no Friends tab".
        $foreground = Get-WalkForeground
        if (-not $foreground.StartsWith("$WalkPackage/", [StringComparison]::Ordinal)) { return , @() }
        # The feed itself, where no dump reads and Back can't move it. Back from search, For You
        # kept sending content changes with its video paused and nothing drawing, so uiautomator
        # never went idle: the 0.83.0 release walk pressed Back for 27 minutes, then swiped for 27
        # more, and reached 6 of 27 both times. Another bottom tab ends that. Its spot comes from
        # the launch dump, checked against dumpsys first. A swipe is left for when no tab shows.
        if (-not $nodes -and $script:feedActivity -and $foreground -eq $script:feedActivity) {
            $leaveTab = $null
            while ($standIn -lt $standIns.Count -and -not $leaveTab) {
                $candidate = $standIns[$standIn]; $standIn++
                if (Test-WalkTabShown $candidate) { $leaveTab = $candidate }
            }
            if ($leaveTab) {
                Invoke-WalkTap $leaveTab "the $($leaveTab.Desc) tab, since no dump reads the feed after $From" 3500
                if (-not (Test-WalkAlive "$From tab")) { return , @() }
                continue
            }
            Write-WalkLog "swipe on from the feed after $From"
            Invoke-WalkSwipe $script:walkWidth $Height
            if (-not (Test-WalkAlive "$From swipe")) { return , @() }
            continue
        }
        $decline = @(Find-UiNode -Nodes $nodes -Label $WalkConsentDeclineLabel | Where-Object Clickable) | Select-Object -First 1
        if ($decline) {
            Invoke-WalkTap $decline "decline '$($decline.Text)' after $From"
            continue
        }
        Invoke-WalkBack $From
    }
    return , @()
}

function Select-WalkRow($Nodes, [string]$Label, [string]$Id, [int]$Height) {
    # The band starts under the toolbar, which ends at 0.095 of the height on the S22, where the
    # first row's title (Search settings) sits at 0.117: a 0.12 cutoff never saw it.
    $found = @(Find-UiNode -Nodes $Nodes -Label $Label -Id $Id |
            Where-Object { $_.Top -gt $Height * 0.10 -and $_.Bottom -lt $Height * 0.95 })
    # A section heading can carry its first row's name and the same "title" id (the Privacy
    # heading over the Privacy row since the 12-28 settings redesign), and tapping it opens
    # nothing. A row has its icon or its chevron frame level with its title; a heading has neither.
    $marks = @($Nodes | Where-Object { $_.Id -ceq 'icon' -or $_.Id -ceq 'widget_frame' })
    $rows = @($found | Where-Object {
            $candidate = $_
            @($marks | Where-Object { $_.Y -ge $candidate.Top -and $_.Y -le $candidate.Bottom }).Count -gt 0
        })
    if ($rows.Count -gt 0) { return $rows[0] }
    return $found | Select-Object -First 1
}

function Find-WalkRow([string]$Label, [int]$Width, [int]$Height, [string]$Name, [string]$Id) {
    # Settings rows: scroll the page up until the row shows or the top stops moving, then down
    # until it shows. Hushfeed's page rows carry the id "title", which keeps the walk off
    # Hushfeed home's quick setup buttons (one of them is "Privacy", like the page). The way up
    # reads every screen: a header being collapsed sits above its controls, and an expanded Feed
    # filter runs about twelve screens, so eight blind swipes up left the walk under the header.
    # Feed screen runs about 32 on a 720x1600 emulator, past the old cap of 30.
    $before = ''
    for ($i = 0; $i -lt 80; $i++) {
        $nodes = Get-WalkScreen "$Name-top"
        $row = Select-WalkRow $nodes $Label $Id $Height
        if ($row) { return $row }
        $print = Get-UiFingerprint $nodes
        if ($print -ceq $before) { break }
        $before = $print
        Invoke-WalkSwipe $Width $Height -Down
    }
    $before = ''
    for ($i = 0; $i -lt 12; $i++) {
        $nodes = Get-WalkScreen $Name
        $row = Select-WalkRow $nodes $Label $Id $Height
        if ($row) { return $row }
        $print = Get-UiFingerprint $nodes
        if ($print -ceq $before) { return $null }
        $before = $print
        Invoke-WalkSwipe $Width $Height
    }
    return $null
}

function Get-WalkSectionView([string]$Label, [int]$Width, [int]$Height, [string]$Name) {
    $row = Find-WalkRow $Label $Width $Height $Name 'title'
    if (-not $row) { return $null }
    if ($row.Top -gt $Height * 0.4) {
        # Leave room below the header. Refresh the dump before the next tap. The swipe is slow
        # because a fast one flings on, 1107 px for 711 asked, and carries the row off the top.
        $distance = [int][Math]::Min($row.Top - $Height * 0.25, $Height * 0.45)
        Invoke-WalkAdb shell input swipe ([int]($Width / 2)) ([int]($Height * 0.7)) `
            ([int]($Width / 2)) ([int]($Height * 0.7) - $distance) ($distance * 4) | Out-Null
        Start-Sleep -Milliseconds 1300
    }
    $nodes = Get-WalkScreen $Name
    $row = Select-WalkRow $nodes $Label 'title' $Height
    if (-not $row) { return $null }
    $next = @($nodes | Where-Object { $_.Id -ceq 'title' -and $_.Top -ge $row.Bottom -and
            $_.Bottom -lt $Height * 0.95 -and $_.Text } | Sort-Object Top) | Select-Object -First 1
    return [pscustomobject]@{ Row = $row; Next = $(if ($next) { $next.Text } else { '' }) }
}

function Invoke-WalkScrollToEnd([string]$Name, [int]$Width, [int]$Height, [string]$StopLabel, [string]$StartLabel) {
    $before = ''
    for ($i = 0; $i -lt 80; $i++) {
        $nodes = Get-WalkScreen "$Name-scroll"
        if (-not $nodes) { return $false }
        $cutoff = $Height * 0.12
        if ($StartLabel) {
            $header = @(Find-UiNode -Nodes $nodes -Label $StartLabel -Id 'title') | Select-Object -First 1
            if ($header) { $cutoff = [Math]::Max($cutoff, $header.Bottom) }
        }
        if ($StopLabel -and @(Find-UiNode -Nodes $nodes -Label $StopLabel -Id 'title' |
                Where-Object { $_.Top -ge $cutoff -and $_.Bottom -lt $Height * 0.95 })) { return $true }
        $print = Get-UiFingerprint $nodes
        if ($print -ceq $before) { return -not [bool]$StopLabel }
        $before = $print
        Invoke-WalkSwipe $Width $Height
        if (-not (Test-WalkAlive "$Name scroll")) { return $false }
    }
    return $false
}

function Test-WalkHushfeedHome([string]$HubLabel, [string]$Name) {
    # The settings bar's search button, named by its content description: the search row it
    # replaced (id "title") is folded behind it since the 2026-12-28 look.
    $hub = Get-WalkScreen $Name
    return [bool]@($hub | Where-Object { $_.Desc -match $HubLabel -and $_.Right -gt $_.Left -and $_.Bottom -gt $_.Top })
}

# Opens Hushfeed's home: Profile's menu > Settings and privacy > Hushfeed first, then a long press
# on Home (HomeTabSettingsShortcut) when that route has no Hushfeed row.
function Open-WalkHushfeed([string]$HubLabel, [int]$Width, [int]$Height) {
    $nodes = Get-WalkScreen 'profile'
    $menu = @(Find-UiNode -Nodes $nodes -Label $WalkLabels.ProfileMenu | Where-Object { $_.Top -lt $Height * 0.15 }) | Select-Object -First 1
    if (-not $menu) { Write-WalkLog 'no Profile menu button' }
    else {
        Invoke-WalkTap $menu 'Profile menu' 2500
        $sheet = Get-WalkScreen 'profile menu'
        $settings = @(Find-UiNode -Nodes $sheet -Label $WalkLabels.SettingsAndPrivacy) | Select-Object -First 1
        if (-not $settings) { Write-WalkLog 'no Settings and privacy in the profile menu' }
        else {
            Invoke-WalkTap $settings 'Settings and privacy' 3000
            $row = Find-WalkRow '^Hushfeed$' $Width $Height 'settings and privacy'
            if (-not $row) { Write-WalkLog 'no Hushfeed row in Settings and privacy' }
            else {
                Invoke-WalkTap $row 'Hushfeed' 3000
                if (Test-WalkHushfeedHome $HubLabel 'hushfeed home') { return $true }
                Write-WalkLog 'the Hushfeed row opened no Hushfeed home'
            }
        }
    }
    $nodes = Restore-WalkTabs 'the settings route' $Height
    $homeNav = Find-WalkNav $nodes $WalkLabels.Home $Height
    if (-not $homeNav) { Write-WalkLog 'no Home tab to long press'; return $false }
    if (-not (Test-WalkTapAllowed -Node $homeNav)) { throw "Refused to long press '$($homeNav.Text)$($homeNav.Desc)'." }
    Write-WalkLog "long press Home at $($homeNav.X),$($homeNav.Y)"
    Invoke-WalkAdb shell input swipe $homeNav.X $homeNav.Y $homeNav.X $homeNav.Y 1000 | Out-Null
    Start-Sleep -Seconds 3
    if (Test-WalkHushfeedHome $HubLabel 'hushfeed home from Home') { return $true }
    Write-WalkLog "Home's long press opened no Hushfeed home"
    return $false
}

# The home page's rows in its order (TikTokPreferenceFragment's Group enum). Each opens its own
# page, except About Hushfeed, which folds open under its row.
$hushfeedPages = @('Privacy', 'Region', 'Feed filter', 'Feed tabs', 'Comments', 'Inbox', 'Share sheet', 'Playback',
    'Downloads', 'Feed screen', 'Colors and language', 'App', 'Screen time', 'Pause and diagnostics', 'Backup and restore',
    'About Hushfeed')
foreach ($screen in Get-WalkPlannedScreens -AppProfile $appProfile -HushfeedPages $hushfeedPages) { $planned.Add($screen) }

$started = [DateTimeOffset]::UtcNow
$device = ''; $appVersion = ''; $installedSha256 = ''; $installedPackage = ''; $installedVersionCode = ''
$crashes = @()
$logSince = ''
$savedScales = @{}
Update-DeviceLease -Lease $script:lease -LeaseMinutes 30
try {
    Invoke-WalkAdb shell input keyevent KEYCODE_WAKEUP | Out-Null
    $device = ((Invoke-WalkAdb shell getprop ro.product.model) -join '').Trim()
    $installed = Get-WalkInstalledIdentity
    $installedSha256 = $installed.sha256; $installedPackage = $installed.package
    $appVersion = $installed.versionName; $installedVersionCode = $installed.versionCode
    foreach ($field in @('package','versionName','versionCode','sha256')) {
        if ([string]$installed.$field -cne [string]$walkBuild.apk.$field) {
            throw "The installed app $field does not match the verified walked build."
        }
    }
    Write-WalkLog "$device, $appName $appVersion, APK $installedSha256"
    if ($lite) {
        Assert-LiteMuted
    } elseif ($Serial -like 'emulator-*') {
        # A creator's animated avatar ring kept sending accessibility events over a paused feed, so
        # uiautomator never idled and the 0.80.0 release walk on Login2 lost 22 screens. Zero
        # animation scales stop the ring. Phones keep theirs: a killed walk can't restore them.
        foreach ($key in 'window_animation_scale', 'transition_animation_scale', 'animator_duration_scale') {
            $savedScales[$key] = ((Invoke-WalkAdb shell settings get global $key) -join '').Trim()
            Invoke-WalkAdb shell settings put global $key 0 | Out-Null
        }
    }

    Invoke-WalkAdb shell am force-stop $WalkPackage | Out-Null
    # Other sessions read this phone's logs too, so the walk reads only what follows its start
    # (the phone's own clock, which logcat's -t takes as seconds.millis) and never clears them.
    $logSince = ((Invoke-WalkAdb shell date +%s) -join '').Trim()
    if ($logSince -notmatch '^\d+$') { throw "The phone's clock read '$logSince', not seconds." }
    Invoke-WalkAdb shell monkey -p $WalkPackage -c android.intent.category.LAUNCHER 1 | Out-Null
    $script:appPid = ''
    for ($i = 0; $i -lt 20 -and -not $script:appPid; $i++) { Start-Sleep -Seconds 1; $script:appPid = Get-WalkPid }
    if (-not $script:appPid) { throw "$appName did not start." }
    Start-Sleep -Seconds 8
    if (-not (Get-WalkForeground).StartsWith("$WalkPackage/", [StringComparison]::Ordinal)) {
        $focus = ((Invoke-WalkAdb shell 'dumpsys window | grep mCurrentFocus=Window') -join ' ').Trim()
        throw "$appName isn't in front after launch ($focus). If the phone is locked, unlock $Serial and run the walk again."
    }

    if ($lite) {
        $watch = [Diagnostics.Stopwatch]::StartNew()
        do {
            Start-Sleep -Seconds 2
            if (-not (Test-WalkAlive 'Lite launch')) { throw 'TikTok Lite did not stay up.' }
        } while ($watch.Elapsed.TotalSeconds -lt 30)
        Complete-WalkScreen 'launch'
        Open-LiteShortcut
    } else {
    $feed = @(); $W = 0; $H = 0
    for ($i = 0; $i -lt 8 -and -not $feed; $i++) {
        $nodes = Get-WalkScreen 'launch' -AllowPause
        if ($nodes) {
            $W = ($nodes | Measure-Object -Property Right -Maximum).Maximum
            $H = ($nodes | Measure-Object -Property Bottom -Maximum).Maximum
        }
        if ($nodes -and (Find-WalkNav $nodes $WalkLabels.Home $H)) { $feed = $nodes; break }
        # A fresh install can open on a sign-in sheet or an age question first. Close the sheet
        # and answer the age question; nothing here signs in or touches an account.
        $gate = @(Find-UiNode -Nodes $nodes -Label $WalkLaunchGateLabel) | Select-Object -First 1
        $leaveLocation = $null
        if (@($nodes | Where-Object { $_.Id -like $WalkLocationPromptId })) {
            $leaveLocation = @(Find-UiNode -Nodes $nodes -Label $WalkLocationPromptLeaveLabel | Where-Object Clickable) | Select-Object -First 1
        }
        if ($leaveLocation) {
            Invoke-WalkTap $leaveLocation "Open settings on TikTok's precise location prompt" 3000
            Invoke-WalkBack 'Android settings'
            Start-Sleep -Seconds 1
        } elseif ($gate) { Invoke-WalkTap $gate "launch gate '$($gate.Text)$($gate.Desc)'" 2500 } else { Start-Sleep -Seconds 2 }
    }
    if (-not $feed) { throw "$appName's bottom tabs never showed after launch." }
    # Restore-WalkTabs leaves a feed no dump can read through another bottom tab, or a swipe, so
    # it needs the feed's activity, its tabs and its width.
    $script:feedActivity = Get-WalkForeground
    $script:walkTabNodes = @($appProfile.Tabs | ForEach-Object { Find-WalkNav $feed $WalkLabels[$_] $H } | Where-Object { $_ })
    $script:walkWidth = $W
    Complete-WalkScreen 'launch'

    # The main feed, with swipes.
    $mainName = $appProfile.MainFeedName
    $main = @(Find-UiNode -Nodes $feed -Label $WalkLabels[$appProfile.MainFeed] | Where-Object { $_.Top -lt $H * 0.15 }) | Select-Object -First 1
    if ($main -and -not $main.Selected) { Invoke-WalkTap $main $mainName 3000 }
    $alive = $true
    for ($i = 0; $i -lt 5 -and $alive; $i++) {
        Invoke-WalkSwipe $W $H
        Start-Sleep -Milliseconds 1500
        $alive = Test-WalkAlive "$mainName swipe $($i + 1)"
    }
    if ($alive) { Complete-WalkScreen "feed: $mainName" }

    # The comment and share sheets, opened and closed with Back.
    foreach ($sheet in @(@{ Name = 'sheet: comments'; Button = $WalkLabels.CommentsButton; Marker = $WalkLabels.CommentsSheet },
            @{ Name = 'sheet: share'; Button = $WalkLabels.ShareButton; Marker = $WalkLabels.ShareSheet })) {
        $button = Find-WalkVideoButton $sheet.Button $sheet.Name $W $H
        if (-not $button) { Write-WalkLog "no button for $($sheet.Name)"; continue }
        Invoke-WalkTap $button $sheet.Name 2500
        $open = Get-WalkScreen $sheet.Name
        $marker = @(Find-UiNode -Nodes $open -Label $sheet.Marker | Where-Object { $_.Top -gt $H * 0.25 }) | Select-Object -First 1
        if ($marker -or -not $open) { Complete-WalkScreen $sheet.Name } else { Write-WalkLog "$($sheet.Name) didn't show" }
        Close-WalkKeyboard
        Invoke-WalkBack $sheet.Name
        $null = Restore-WalkTabs $sheet.Name $H
    }

    # The other top feeds, each then back to the main feed.
    foreach ($other in $appProfile.OtherFeeds) {
        $tabNode = Find-WalkTopNode $WalkLabels[$other] $other $W $H
        if (-not $tabNode) { Write-WalkLog "no $other feed tab"; continue }
        Invoke-WalkTap $tabNode $other 3000
        $alive = Test-WalkAlive $other
        for ($i = 0; $i -lt 2 -and $alive; $i++) { Invoke-WalkSwipe $W $H; Start-Sleep -Milliseconds 1500; $alive = Test-WalkAlive "$other swipe $($i + 1)" }
        if ($alive) { Complete-WalkScreen "feed: $other" }
        $nodes = Restore-WalkTabs $other $H
        $main = @(Find-UiNode -Nodes $nodes -Label $WalkLabels[$appProfile.MainFeed] | Where-Object { $_.Top -lt $H * 0.15 }) | Select-Object -First 1
        if ($main) { Invoke-WalkTap $main $mainName 2500 }
    }

    # Search with a harmless query. TikTok 48.2.1 draws the feed's search icon with no label: it's
    # the clickable image at the right end of the top bar (id kfv on the S22). The only "Search"
    # in that dump is the caption's search anchor near the bottom.
    $searchIcon = {
        param($Nodes)
        @($Nodes | Where-Object { $_.Package -eq $Package -and $_.Class -match 'ImageView' -and $_.Clickable -and
                -not $_.Text -and -not $_.Desc -and $_.Left -gt $W * 0.8 -and $_.Top -gt $H * 0.02 -and
                $_.Bottom -lt $H * 0.15 }) | Select-Object -First 1
    }
    $search = Find-WalkTopNode $WalkLabels.Search 'search' $W $H $searchIcon
    if ($search) {
        Invoke-WalkTap $search 'Search' 2500
        $page = Get-WalkScreen 'search page'
        $field = @($page | Where-Object { $_.Class -match 'EditText' }) | Select-Object -First 1
        if ($field) {
            Invoke-WalkAdb shell input text $Query | Out-Null
            Invoke-WalkAdb shell input keyevent KEYCODE_ENTER | Out-Null
            Start-Sleep -Seconds 4
            Complete-WalkScreen 'search'
        }
        $null = Restore-WalkTabs 'search' $H
    }

    # The other tabs, Inbox's Activity page, and Profile.
    foreach ($tab in $appProfile.Tabs) {
        $nodes = Restore-WalkTabs "before $tab" $H
        $nav = Find-WalkNav $nodes $WalkLabels[$tab] $H
        if (-not $nav) { Write-WalkLog "no $tab tab"; continue }
        Invoke-WalkTap $nav $tab 3500
        $page = Get-WalkScreen "tab $tab" -AllowPause
        if ($page) { Complete-WalkScreen "tab: $tab" }
        if ($tab -eq 'Inbox' -and $appProfile.Activity) {
            $activity = @(Find-UiNode -Nodes $page -Label $WalkLabels.ActivityRow | Where-Object { $_.Top -gt $H * 0.1 -and $_.Bottom -lt $H * 0.9 }) | Select-Object -First 1
            if (-not $activity) { Write-WalkLog 'no Activity row in Inbox' }
            if ($activity) {
                Invoke-WalkTap $activity 'Activity' 3000
                $open = Get-WalkScreen 'inbox Activity'
                if (@(Find-UiNode -Nodes $open -Label $WalkLabels.ActivityTitle | Where-Object { $_.Top -lt $H * 0.15 })) { Complete-WalkScreen 'inbox: Activity' }
                else { Write-WalkLog "Activity opened no page titled Activity" }
                Close-WalkKeyboard
                Invoke-WalkBack 'Activity'
            }
        }
    }

    # Hushfeed settings: open each category's page from the home page, scroll it to its end, Back
    # home. About Hushfeed folds open under its own row instead.
    $searchLabel = Get-WalkTitleLabel 'Search settings' $translations
    if (Open-WalkHushfeed $searchLabel $W $H) {
        Complete-WalkScreen 'settings: Hushfeed'
        $pageLabel = (@($hushfeedPages | ForEach-Object { Get-WalkTitleLabel $_ $translations }) -join '|')
        $resetLabel = Get-WalkTitleLabel 'Reset to defaults' $translations
        # A page pins its chips (one per page, by content description) under the bar; home has none.
        $onPage = { param($Nodes) [bool]@($Nodes | Where-Object { $_.Desc -cmatch $pageLabel -and $_.Top -lt $H * 0.3 }) }
        foreach ($title in $hushfeedPages) {
            $label = Get-WalkTitleLabel $title $translations
            if ($title -eq 'About Hushfeed') {
                $closed = Get-WalkSectionView $label $W $H "closed $title"
                if (-not $closed) { $faults.Add("no row for $title on the Hushfeed home"); continue }
                Invoke-WalkTap $closed.Row "unfold $title" 2500 $label
                $expanded = Get-WalkSectionView $label $W $H "unfolded $title"
                if (-not $expanded -or $expanded.Next -ceq $closed.Next) { $faults.Add("$title showed nothing under its row"); continue }
                # The row that followed About while folded marks the end of what it shows. About
                # also has a child named Hushfeed, so the match is exact.
                $stopLabel = if ($closed.Next) { '(?-i)^' + [regex]::Escape($closed.Next) + '$' } else { $null }
                if (-not (Invoke-WalkScrollToEnd $title $W $H $stopLabel $label)) { $faults.Add("$title did not reach its last row"); continue }
                Save-WalkShot "$title unfolded"
                $row = Find-WalkRow $label $W $H "fold $title" 'title'
                if (-not $row) { $faults.Add("$title lost its row"); continue }
                Invoke-WalkTap $row "fold $title" 2000 $label
                $folded = Get-WalkSectionView $label $W $H "folded $title"
                if (-not $folded -or $folded.Next -cne $closed.Next) { $faults.Add("$title did not fold shut"); continue }
                Complete-WalkScreen "settings: $title"
                continue
            }
            $row = Find-WalkRow $label $W $H "home row $title" 'title'
            if (-not $row) { $faults.Add("no row for $title on the Hushfeed home"); continue }
            Invoke-WalkTap $row "open $title" 2500 $label
            $page = Get-WalkScreen "page $title"
            # The page names itself in the bar by Back, above the pinned tabs.
            if (-not (& $onPage $page) -or -not @(Find-UiNode -Nodes $page -Label $label | Where-Object { $_.Text -and $_.Bottom -lt $H * 0.11 })) {
                $faults.Add("$title opened no page of its own"); Invoke-WalkBack $title; continue
            }
            # Every page ends with Reset to defaults but the two with nothing of their own to reset
            # (addResetRow skips them).
            $stopLabel = if ($title -in @('Pause and diagnostics', 'Backup and restore')) { $null } else { $resetLabel }
            if (-not (Invoke-WalkScrollToEnd $title $W $H $stopLabel $null)) { $faults.Add("$title did not reach its final controls"); Invoke-WalkBack $title; continue }
            Save-WalkShot "$title page"
            # Modify bottom bar opens over Feed tabs as a dialog with two tabs of its own: shoot
            # both, then Back leaves it unsaved, as Cancel does.
            if ($title -eq 'Feed tabs') {
                $editorLabel = Get-WalkTitleLabel 'Modify bottom bar' $translations
                $editorRow = Find-WalkRow $editorLabel $W $H 'Modify bottom bar row' 'title'
                if (-not $editorRow) {
                    $faults.Add('Feed tabs has no Modify bottom bar row')
                } else {
                    Invoke-WalkTap $editorRow 'open Modify bottom bar' 2500 $editorLabel
                    Save-WalkShot 'Modify bottom bar'
                    $lookLabel = Get-WalkTitleLabel 'Appearance' $translations
                    $editorNodes = Get-WalkScreen 'Modify bottom bar tabs'
                    $lookTab = @(Find-UiNode -Nodes $editorNodes -Label $lookLabel | Where-Object { $_.Text }) | Select-Object -First 1
                    if (-not $lookTab) {
                        $faults.Add('Modify bottom bar has no Appearance tab')
                    } else {
                        Invoke-WalkTap $lookTab 'open Appearance' 2000 $lookLabel
                        Save-WalkShot 'Modify bottom bar appearance'
                    }
                    Invoke-WalkBack 'Modify bottom bar'
                }
            }
            Invoke-WalkBack $title
            $backHome = Get-WalkScreen "home after $title"
            if ((& $onPage $backHome) -or -not @(Find-UiNode -Nodes $backHome -Label $pageLabel -Id 'title')) { $faults.Add("Back from $title didn't return to the Hushfeed home"); break }
            Complete-WalkScreen "settings: $title"
        }
        # Search opens from the bar's button at the top of the home page. The redesigned bar's
        # button reaches 0.114 of the height on a 1080x2400 emulator, so it's found by its top.
        $homeNodes = Get-WalkScreen 'home for search'
        $row = @($homeNodes | Where-Object { $_.Desc -match $searchLabel -and $_.Top -lt $H * 0.11 -and $_.Right -gt $_.Left }) | Select-Object -First 1
        if (-not $row) { $faults.Add('no search button in the Hushfeed bar') }
        if ($row) {
            Invoke-WalkTap $row 'Search settings' 2500 $searchLabel
            # English words stay searchable beside a translation, so "pause" finds
            # the pause rows in any language; they read "pause" or "pausa".
            Invoke-WalkAdb shell input text 'pause' | Out-Null
            Start-Sleep -Seconds 2
            $results = Get-WalkScreen 'settings search'
            if (@(Find-UiNode -Nodes $results -Label '(?i)paus' | Where-Object { $_.Class -notmatch 'EditText' })) { Complete-WalkScreen 'settings: Search settings' }
            else { Write-WalkLog "settings search for 'pause' found nothing" }
            Close-WalkKeyboard
            Invoke-WalkBack 'Search settings'
        }
    }

    # Back to the feed for the last look at the app's health.
    $nodes = Restore-WalkTabs 'settings' $H
    $nav = Find-WalkNav $nodes $WalkLabels.Home $H
    if ($nav) { Invoke-WalkTap $nav 'Home' 3000 }
    Start-Sleep -Seconds 5
    [void](Test-WalkAlive 'the end of the walk')
    }

    $finishedInstall = Get-WalkInstalledIdentity
    foreach ($field in @('package','versionName','versionCode','sha256')) {
        if ([string]$finishedInstall.$field -cne [string]$installed.$field) { $faults.Add("the installed app $field changed during the walk") }
    }

} catch {
    $faults.Add("the walk stopped: $($_.Exception.Message)")
    Write-WalkLog "stopped: $($_.Exception.Message)"
} finally {
    # Collect the app's crashes even when it died before the first screen.
    if ($logSince -match '^\d+$') {
        try {
            [string[]]$logcat = Invoke-WalkAdb logcat -d -b crash -t "$logSince.000"
            if ($LASTEXITCODE -ne 0) { throw 'Could not read the crash log.' }
            $logcat += (Invoke-WalkAdb logcat -d -b main -b system -t "$logSince.000" -s 'AndroidRuntime:E' 'ActivityManager:E' 'libc:F' 'DEBUG:F')
            if ($LASTEXITCODE -ne 0) { throw 'Could not read the system log.' }
            Set-Content -LiteralPath (Join-Path $work 'logcat-crashes.txt') -Value $logcat -Encoding UTF8
            $crashes = @(Get-WalkCrashes -Lines $logcat -Package $WalkPackage)
        } catch { $faults.Add("logcat: $($_.Exception.Message)") }
    }
    try {
        if ($lite) { Invoke-WalkAdb shell am force-stop $WalkPackage | Out-Null }
        Invoke-WalkAdb shell "rm -f $remoteDump /sdcard/hushfeed-walk.png" | Out-Null
        foreach ($key in @($savedScales.Keys)) {
            if ($savedScales[$key] -match '^\d+(\.\d+)?$') { Invoke-WalkAdb shell settings put global $key $savedScales[$key] | Out-Null }
            else { Invoke-WalkAdb shell settings delete global $key | Out-Null }
        }
    } catch { Write-Warning $_.Exception.Message }
}

$verdict = Get-WalkVerdict -Planned $planned -Reached $reached -Crashes $crashes -Faults $faults
if (-not $device) { $device = 'unknown' }
$receipt = New-WalkReceipt -WalkProfile $receiptProfile -Result $verdict.Result -Full ($verdict.Full -and -not $lite) -Serial $Serial -Device $device -AppVersion $appVersion `
    -InstalledPackage $installedPackage -InstalledVersionCode $installedVersionCode -NativeBuild $walkBuild `
    -BundleSha256 $bundleSha256 -InstalledApkSha256 $installedSha256 -Started $started -Finished ([DateTimeOffset]::UtcNow) `
    -Screens $reached.Count -Crashes $crashes.Count -Problems $verdict.Problems
[IO.File]::WriteAllText($Out, (($receipt | ConvertTo-Json -Depth 20) -replace "`r`n", "`n") + "`n", [Text.UTF8Encoding]::new($false))
foreach ($problem in $verdict.Problems) { Write-WalkLog "problem: $problem" }
Write-WalkLog "$($reached.Count) of $($planned.Count) screens, $($crashes.Count) crashes. Receipt: $Out"
if ($lite) { Write-WalkLog "Lite $($verdict.Result)" } else { Write-WalkLog $verdict.Result }

if ($verdict.Result -eq 'PASS') {
    $walkExit = 0
    if ($VerifyCleanApk) {
        # ART's verifier reads every class, so it sees a bad hook on a screen the walk never opened.
        Update-DeviceLease -Lease $script:lease -LeaseMinutes 30
        & (Join-Path $PSScriptRoot 'verify-injected-registers.ps1') -CleanApk $VerifyCleanApk -PatchedApk $PatchedApk `
            -Serial $Serial -Lease $script:lease
        $walkExit = $LASTEXITCODE
    }
}

} finally {
    if (-not $DeviceLease) { Remove-DeviceLease -Lease $script:lease -WarnOnFailure }
}
exit $walkExit

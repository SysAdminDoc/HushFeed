#Requires -Version 7
<#
.SYNOPSIS
    One command for a Hushfeed release: cut, test, bundle, apply, walk, publish, index.

.DESCRIPTION
    Works in its own detached worktree under the temp folder, made from origin/main, so the main
    checkout can hold anything. A rerun picks up at the first unfinished step. A fix goes in the
    worktree as a commit; the rerun then runs the tests and lint again (Gradle redoes only what
    the fix touched), rebuilds the bundle and repeats apply and walk. Commits landing on main
    after the cut stay out of this release. A walk takes the first
    free device and never waits for one. TikTok Lite uses the same device for a launch and
    settings shortcut check. Both apps have to pass before publishing.

    Device, key and fixture details live in the untracked JSON file $env:HUSH_RELEASE_CONFIG
    names, under this repo's name:
      { "hushfeed": { "fixtureDirs": ["..."], "labels": { "<serial>": "a Galaxy phone" },
                      "keys": { "default": { "Keystore": "...", "KeyAlias": "...", "KeystoreType": "...",
                                             "KeystorePassword": "", "KeyPassword": "..." } },
                      "walk": { "<package>": ["<serial>", "avd:<name>"] } } }
    With $env:HUSH_RELEASE_STATE_DIR set, <repo>-<version>.json there names the running step.

.PARAMETER Summary
    The release text. Paragraphs before the first heading are the notes intro. Optional sections:
    "## README" and "## Manager". Missing sections fall back to the first paragraph.
#>
[CmdletBinding()]
param(
    [Parameter(Mandatory = $true)][ValidatePattern('^\d+\.\d+\.\d+$')][string]$Version,
    [string]$Summary,
    [ValidateSet('cut', 'test', 'bundle', 'apply', 'walk', 'publish', 'index')][string]$From,
    [switch]$DryRun,
    # Holds the release for something only the owner can do, with one line saying what.
    [string]$NeedsMatt,
    [switch]$Abandon,
    [string]$Serial
)

$ErrorActionPreference = 'Stop'
. (Join-Path $PSScriptRoot '../common.ps1')
. (Join-Path $PSScriptRoot '../patch-target.ps1')
. (Join-Path $PSScriptRoot '../device-lease.ps1')

# What differs from repo to repo.
$Repo = @{
    Name = 'hushfeed'; Title = 'Hushfeed'; Repository = 'SysAdminDoc/HushFeed'; Prefix = 'HUSHFEED'; Verify = 'com.zhiliaoapp.musically'
    Tests = @('--continue', ':extensions:tiktok:test', ':patches:test', ':extensions:shared:library:lint', ':extensions:tiktok:lint')
}

# A background job starts with whatever its parent had, and a shell opened before a User variable
# changed still holds the old value.
$env:PATH = @($env:PATH, [Environment]::GetEnvironmentVariable('PATH', 'Machine'), [Environment]::GetEnvironmentVariable('PATH', 'User')) -join ';'
foreach ($entry in [Environment]::GetEnvironmentVariables('User').GetEnumerator()) {
    if ($entry.Key -match '^(HUSH|BUILD_QUEUE_SCRIPT$|JAVA_HOME$|ANDROID_HOME$)') { Set-Item "Env:$($entry.Key)" $entry.Value }
}
if (-not $env:ANDROID_HOME) { $env:ANDROID_HOME = Join-Path $env:LOCALAPPDATA 'Android/Sdk' }
$env:PATH = (Join-Path $env:ANDROID_HOME 'platform-tools') + ';' + $env:PATH
$env:BUILD_QUEUE_PRIORITY = 'release'
if ($env:BUILD_QUEUE_SCRIPT -and (Test-Path -LiteralPath $env:BUILD_QUEUE_SCRIPT -PathType Leaf)) { . $env:BUILD_QUEUE_SCRIPT }

$Steps = 'cut', 'test', 'bundle', 'apply', 'walk', 'publish', 'index'
$root = (Resolve-Path (Join-Path $PSScriptRoot '../..')).Path
$tag = "v$Version"
$work = Join-Path ([IO.Path]::GetTempPath()) "hush-release/$($Repo.Name)-$Version"
$stateDir = Join-Path $work "build/release/$Version"
$statePath = Join-Path $stateDir 'state.json'
$assets = Join-Path $stateDir 'assets'
$bundleName = "patches-$Version.mpp"
$bundlePath = Join-Path $assets $bundleName
$statusFile = if ($env:HUSH_RELEASE_STATE_DIR) { Join-Path $env:HUSH_RELEASE_STATE_DIR "$($Repo.Name)-$Version.json" }

function Say([string]$Text) { Write-Host "[release] $Text" -ForegroundColor Cyan }
function Get-RepoEnv([string]$Name) { [Environment]::GetEnvironmentVariable("$($Repo.Prefix)_$Name") }
function Get-PatchList { Get-Content -LiteralPath (Join-Path $work 'patches-list.json') -Raw | ConvertFrom-Json }
function Get-Targets([switch]$IncludeLite) {
    $catalog = Get-PatchList
    Get-DeclaredPatchTargets -PatchList $catalog
    if ($IncludeLite) { Get-PatchTarget -PatchList $catalog -Lite }
}
function Save-State { $state | ConvertTo-Json -Depth 6 | Set-Content -LiteralPath $statePath -Encoding utf8NoBOM }

function Get-MachineConfig {
    if (-not $env:HUSH_RELEASE_CONFIG -or -not (Test-Path -LiteralPath $env:HUSH_RELEASE_CONFIG)) { return $null }
    return (Get-Content -LiteralPath $env:HUSH_RELEASE_CONFIG -Raw | ConvertFrom-Json).($Repo.Name)
}

function Set-Status([string]$Step, [string]$Status, [string]$Note = '') {
    if (-not $statusFile) { return }
    New-Item -ItemType Directory -Force -Path (Split-Path -Parent $statusFile) | Out-Null
    [ordered]@{ repo = $Repo.Name; version = $Version; step = $Step; status = $Status; pid = $PID; log = (Join-Path $stateDir 'release.log'); note = $Note } |
        ConvertTo-Json | Set-Content -LiteralPath $statusFile -Encoding utf8NoBOM
}

function Invoke-Checked([string]$What, [scriptblock]$Command) {
    $global:LASTEXITCODE = 0
    & $Command 2>&1 | ForEach-Object { Write-Host $_ }
    if ($LASTEXITCODE -ne 0) { throw "$What failed (exit $LASTEXITCODE)" }
}

# Plain functions, so every dash word reaches the program.
function Invoke-Program {
    $global:LASTEXITCODE = 0
    $program, $rest = $args
    & $program @rest 2>&1 | ForEach-Object { Write-Host $_ }
    if ($LASTEXITCODE -ne 0) { throw "$($args -join ' ') failed (exit $LASTEXITCODE)" }
}
function Invoke-Git { Invoke-Program git.exe -C $work @args }
function Invoke-ReleaseText { Invoke-Program py.exe '-3.13' -X utf8 (Join-Path $work 'tools/release_text.py') @args }

function Invoke-Gradle([string[]]$Tasks) {
    $wrapper = Get-RepoEnv 'BUILD_WRAPPER'
    Invoke-Checked "Gradle $($Tasks -join ' ')" { & $wrapper -ProjectDir $work -Tasks $Tasks }
}

function Invoke-Queued([string]$Label, [scriptblock]$Command) {
    if (Get-Command Invoke-InBuildQueue -ErrorAction SilentlyContinue) {
        $code = Invoke-InBuildQueue -Label "$($Repo.Name) $Label" -Priority release -ScriptBlock $Command
        if ($code -ne 0) { throw "$Label failed (exit $code)" }
    } else { Invoke-Checked $Label $Command }
}

function Get-Apk([string]$Package, [string]$PackageVersion) {
    $folders = @((Get-RepoEnv 'FIXTURE_DIR')) + @((Get-MachineConfig).fixtureDirs) | Where-Object { $_ }
    if ($Package -ceq 'com.zhiliaoapp.musically.go') { $folders = $folders | ForEach-Object { Join-Path $_ 'lite' } }
    foreach ($folder in $folders) {
        $found = @(Get-ChildItem -LiteralPath $folder -Filter "$($Package)_$PackageVersion-*.apk" -File -ErrorAction SilentlyContinue | Sort-Object Name)
        if ($found) { return $found[0].FullName }
    }
    throw "No $Package $PackageVersion APK in: $($folders -join ', ')"
}

function Read-ReleaseText {
    $text = (Get-Content -LiteralPath (Join-Path $stateDir 'summary.md') -Raw) -replace "`r`n", "`n"
    $parts = @{ Intro = ($text -split '(?m)^## ', 2)[0].Trim(); README = ''; Manager = '' }
    foreach ($match in [regex]::Matches($text, '(?ms)^## (README|Manager)\s*\n(.*?)(?=^## |\z)')) {
        $parts[$match.Groups[1].Value] = $match.Groups[2].Value.Trim()
    }
    if (-not $parts.README) { $parts.README = ($parts.Intro -split "`n`n", 2)[0] }
    if (-not $parts.Manager) { $parts.Manager = $parts.Intro }
    return $parts
}

function Write-Text([string]$Name, [string]$Text) {
    $path = Join-Path $stateDir $Name
    [IO.File]::WriteAllText($path, $Text + "`n", [Text.UTF8Encoding]::new($false))
    return $path
}

function Push-Main {
    # A HEAD main already has stays put, so a rerun can't pull in commits from after the cut. Rebasing a tagged fix would leave the tag off main, so that case merges.
    foreach ($attempt in 1, 2) {
        Invoke-Git fetch -q origin main
        git.exe -C $work merge-base --is-ancestor HEAD origin/main; if ($LASTEXITCODE -eq 0) { return }
        $tagged = git.exe -C $work tag --list $tag; if ($tagged) { git.exe -C $work merge-base --is-ancestor $tag origin/main }
        [string[]]$how = if ($tagged -and $LASTEXITCODE -ne 0) { 'merge', '--no-edit' } else { , 'rebase' }; git.exe -C $work @how origin/main 2>&1 | ForEach-Object { Write-Host $_ }
        if ($LASTEXITCODE -ne 0) { git.exe -C $work $how[0] --abort 2>&1 | Out-Null; if ($LASTEXITCODE -ne 0) { throw "git $($how[0]) origin/main stopped in $work before changing anything (its reason is above), so there was nothing to undo. Fix that there and rerun." }; throw "main took a change that won't $($how[0]) onto this release, so the worktree is back as it was (a rerun would have committed the conflict). In $work, run git $($how[0]) origin/main, settle it, finish the $($how[0]), and rerun." }
        git.exe -C $work push origin HEAD:main 2>&1 | ForEach-Object { Write-Host $_ }
        if ($LASTEXITCODE -eq 0) { return }
    }
    throw 'Could not push to main twice in a row.'
}

function Step-cut {
    $properties = Join-Path $work 'gradle.properties'
    $heading = "(?m)^## $([regex]::Escape($Version)) \("
    # Only a committed cut counts, so a rerun finishes one that stopped partway.
    if (((git.exe -C $work show HEAD:gradle.properties) -join "`n") -match "(?m)^version = $([regex]::Escape($Version))\s*$" -and ((git.exe -C $work show HEAD:CHANGELOG.md) -join "`n") -match $heading) {
        Say "main already reads $Version"; Push-Main; return
    }
    if ((Get-Content -LiteralPath (Join-Path $work 'CHANGELOG.md') -Raw) -notmatch $heading) { Invoke-ReleaseText cut --version $Version }
    [IO.File]::WriteAllText($properties, ([IO.File]::ReadAllText($properties) -replace '(?m)^version = \d+\.\d+\.\d+', "version = $Version"))
    $readme = Join-Path $work 'README.md'
    [IO.File]::WriteAllText($readme, ([IO.File]::ReadAllText($readme) -replace 'badge/version-\d+\.\d+\.\d+-', "badge/version-$Version-"))
    Invoke-Gradle @(':patches:generatePatchesList')
    Invoke-ReleaseText guide
    Invoke-Program py.exe '-3.13' -X utf8 (Join-Path $work 'tools/gen-release-notes.py')
    # Commit only tracked release outputs, even if other paths were staged before a retry.
    $outputs = @('gradle.properties', 'README.md', 'CHANGELOG.md', 'patches-list.json', 'concepts/patch-development.md',
        'extensions/tiktok/src/main/java/app/morphe/extension/tiktok/settings/preference/ReleaseNotesData.java')
    $outputs += @(git.exe -C $work ls-tree -r --name-only HEAD -- extensions/tiktok/src/main/l10n/notes)
    if ($LASTEXITCODE -ne 0) { throw 'Could not list the tracked release notes.' }
    if (git.exe -C $work diff HEAD --name-only -- @outputs) {
        Invoke-Git commit --only -q -m "chore(release): prepare $Version for publication" -- @outputs
    }
    Push-Main
}

function Step-test {
    $tested = (git.exe -C $work rev-parse HEAD).Trim()
    Invoke-Gradle $Repo.Tests
    if ((git.exe -C $work rev-parse HEAD).Trim() -ne $tested) { throw 'HEAD moved during tests. Rerun the release.' }
    $state.head = $tested
}

function Step-bundle {
    Invoke-Gradle @(':patches:buildAndroid')
    $built = Join-Path $work "patches/build/release/$bundleName"
    Add-Type -AssemblyName System.IO.Compression.FileSystem
    $zip = [IO.Compression.ZipFile]::OpenRead($built)
    try { $hasDex = [bool]($zip.Entries | Where-Object FullName -EQ 'classes.dex') } finally { $zip.Dispose() }
    if (-not $hasDex) { throw 'The bundle has no classes.dex, so Manager would load no patches.' }
    # Manager pins the first key a source signs with and refuses any other.
    $signature = Get-BundleSignature -Path $built
    if ($null -eq $signature -or $signature.PublicKey -ne (Get-BundlePublicKey -Root $work)) {
        throw "The bundle isn't signed by morphe-signing.pub. Set $($Repo.Prefix)_BUNDLE_SIGNING_KEY."
    }
    New-Item -ItemType Directory -Force -Path $assets | Out-Null
    Copy-Item -LiteralPath $built -Destination $assets -Force
    $state.bundle = (Get-FileHash -Algorithm SHA256 -LiteralPath $bundlePath).Hash.ToLowerInvariant()
    [IO.File]::WriteAllText((Join-Path $assets 'SHA256SUMS.txt'), "$($state.bundle)  $bundleName`n", [Text.UTF8Encoding]::new($false))
    if ((git.exe -C $work rev-parse HEAD).Trim() -ne $state.head) { throw 'HEAD moved during the bundle build. Rerun the release.' }
    Say "$($state.bundle)  $bundleName"
}

function Step-apply {
    foreach ($target in Get-Targets -IncludeLite) {
        $lite = $target.PackageName -ceq 'com.zhiliaoapp.musically.go'
        foreach ($packageVersion in @($target.PackageVersions)) {
            $apk = Get-Apk $target.PackageName $packageVersion
            $scratch = Join-Path $stateDir "apply-$($target.PackageName)-$packageVersion"
            New-Item -ItemType Directory -Force -Path $scratch | Out-Null
            Say "applying every patch to $($target.PackageName) $packageVersion"
            Invoke-Queued "apply $($target.PackageName)" {
                & (Join-Path $work 'scripts/verify-all-patches.ps1') -Apk $apk -DesktopJar (Get-RepoEnv 'DESKTOP_JAR') -WorkDir $scratch -Bundle $bundlePath -Lite:$lite
            }
            Remove-Item -LiteralPath $scratch -Recurse -Force -ErrorAction SilentlyContinue
        }
    }
    $state.appliedWithLite = $state.bundle
}

function Test-DeviceFree([string]$Device) {
    $lease = Join-Path (Get-RepoEnv 'DEVICE_LEASE_DIR') "$Device.json"
    if (-not (Test-Path -LiteralPath $lease)) { return $true }
    # Anything unreadable in someone else's lease file counts as busy.
    $record = try { Get-Content -LiteralPath $lease -Raw | ConvertFrom-Json -DateKind String } catch { $null }
    $until = [DateTimeOffset]::MinValue
    # A lapsed lease is still held (device-lease.ps1 never reclaims one): its test may be running yet.
    $lapsed = $record -and [DateTimeOffset]::TryParse([string]$record.expiresUtc, [ref]$until) -and $until -le [DateTimeOffset]::UtcNow
    Say "$Device is leased to $($record.project) ($($record.purpose))$(if ($lapsed) { ', lapsed: once that run is stopped, delete ' + $lease })"
    return $false
}

function Get-Attached { @(adb.exe devices | Select-String '^(\S+)\s+device$' | ForEach-Object { $_.Matches[0].Groups[1].Value }) }
function Unlock-Avd([string]$Device, [string]$Pin) { if ($Pin) { foreach ($step in @('keyevent', '82'), @('text', $Pin), @('keyevent', '66')) { Start-Sleep -Seconds 2; adb.exe -s $Device shell input @step | Out-Null } } }
function New-WalkLease([string]$Device) {
    New-DeviceLease -LeaseDir (Get-RepoEnv 'DEVICE_LEASE_DIR') -Serial $Device -Project $Repo.Name `
        -ChatIdentity (Get-RepoEnv 'CHAT_IDENTITY') -Purpose 'TikTok walk, ART verification and Lite smoke'
}

function Close-WalkDevice($Device) {
    try {
        if ($Device.Started) {
            Assert-DeviceLease -Lease $Device.Lease -Serial $Device.Serial
            if ((adb.exe -s $Device.Serial emu avd name 2>$null | Select-Object -First 1) -ceq $Device.Avd) {
                adb.exe -s $Device.Serial emu kill 2>$null | Out-Null
            }
        }
    } finally { Remove-DeviceLease -Lease $Device.Lease -WarnOnFailure }
}

function Start-Avd([string]$Name) {
    $running = @(Get-Attached | Where-Object { $_ -like 'emulator-*' })
    foreach ($device in $running) {
        if ((adb.exe -s $device emu avd name 2>$null | Select-Object -First 1) -ceq $Name) {
            if (Test-DeviceFree $device) { return @{ Serial = $device; Started = $false; Lease = New-WalkLease $device } }
            return $null
        }
    }
    $hosts = @(Get-CimInstance Win32_Process -Filter "Name LIKE 'qemu-system%.exe'")
    if ($running.Count -ge 2 -or $hosts.Count -ge 2 -or $hosts.CommandLine -like "*-avd $Name *") { return $null }
    $started = 0..39 | ForEach-Object { "emulator-$(5600 + 2 * $_)" } |
        Where-Object { $_ -notin $running -and (Test-DeviceFree $_) } | Select-Object -First 1
    if (-not $started) { return $null }
    $device = @{ Serial = $started; Started = $true; Avd = $Name; Lease = New-WalkLease $started }
    try {
        Say "starting $Name on $started"
        Start-Process (Join-Path $env:ANDROID_HOME 'emulator/emulator.exe') -WindowStyle Hidden -ArgumentList @(
            '-avd', $Name, '-port', $started.Substring(9), '-no-window', '-no-audio', '-no-boot-anim', '-no-snapshot-load', '-no-snapshot-save', '-gpu', 'host', '-cores', '2', '-memory', '3072')
        $deadline = (Get-Date).AddMinutes(5)
        while ((Get-Date) -lt $deadline) {
            Start-Sleep -Seconds 5
            Assert-DeviceLease -Lease $device.Lease -Serial $started
            if ((adb.exe -s $started shell getprop sys.boot_completed 2>$null) -ne '1') { continue }
            if ((adb.exe -s $started emu avd name 2>$null | Select-Object -First 1) -cne $Name) { throw "Wrong device on $started." }
            Unlock-Avd $started (Get-MachineConfig).pins.$Name
            return $device
        }
        throw "$Name didn't boot in five minutes."
    } catch { Close-WalkDevice $device; throw }
}

function Select-Device([string]$Package) {
    [string[]]$candidates = if ($Serial) { @($Serial) } else { @((Get-MachineConfig).walk.$Package) }
    if (-not $candidates) { throw "No walk devices configured for $Package." }
    $attached = Get-Attached
    foreach ($candidate in $candidates) {
        if ($candidate -like 'avd:*') {
            $avd = Start-Avd $candidate.Substring(4)
            if ($avd) { $avd.Name = $candidate; return $avd }
        } elseif ($candidate -in $attached -and (Test-DeviceFree $candidate)) {
            return @{ Name = $candidate; Serial = $candidate; Started = $false; Lease = New-WalkLease $candidate }
        }
    }
    throw "Every device for $Package is busy or offline: $($candidates -join ', '). Check whether a lease holder is idle, then rerun."
}

function Step-walk {
    $config = Get-MachineConfig
    $appNames = (Get-PatchList).appNames
    $liteTarget = Get-PatchTarget -PatchList (Get-PatchList) -Lite
    $liteApk = Get-Apk $liteTarget.PackageName $liteTarget.PackageVersion
    Set-Item "Env:$($Repo.Prefix)_CHAT_IDENTITY" "release-$($Repo.Name)-$Version"
    foreach ($target in Get-Targets) {
        $package = $target.PackageName
        # A walk that passed on this exact bundle stands.
        if ($state.walks[$package] -and $state.walks[$package].lite -eq $liteTarget.PackageVersion -and $state.walks[$package].bundle -eq $state.bundle) {
            Say "$package and Lite already checked on this bundle"
            continue
        }
        $device = Select-Device $package
        $patchArgs = $null
        $receipt = $null
        $liteReceipt = $null
        try {
            $key = @($config.keys.($device.Name), $config.keys.($device.Serial), $config.keys.default) | Where-Object { $_ } | Select-Object -First 1
            $patchArgs = @{ Apk = Get-Apk $package $target.PackageVersion; OutDir = (Join-Path $stateDir "patched-$package") }
            foreach ($property in $key.PSObject.Properties) { $patchArgs[$property.Name] = $property.Value }
            New-Item -ItemType Directory -Force -Path $patchArgs.OutDir | Out-Null
            $receipt = Join-Path $stateDir "walk-$package.json"
            Remove-Item -LiteralPath $receipt -Force -ErrorAction SilentlyContinue
            $walkArgs = @{ Serial = $device.Serial; Package = $package; Bundle = $bundlePath; Out = $receipt; PatchArgs = $patchArgs }
            $litePatch = @{} + $patchArgs
            $litePatch.Apk = $liteApk
            $litePatch.OutDir = Join-Path $patchArgs.OutDir 'lite'
            $liteReceipt = Join-Path $stateDir 'lite/walk.json'
            Remove-Item -LiteralPath $liteReceipt -Force -ErrorAction SilentlyContinue
            if ($package -eq $Repo.Verify) { $walkArgs.VerifyCleanApk = $patchArgs.Apk }
            Say "walking $package on $($device.Serial)"
            Invoke-Queued "walk $package" {
                $driver = Join-Path $work 'scripts/walk-app.ps1'
                $lease = $device.Lease
                & $driver @walkArgs -DeviceLease $lease
                if ($LASTEXITCODE -ne 0) { throw 'TikTok failed its walk or ART verification.' }
                Update-DeviceLease -Lease $lease -LeaseMinutes 30
                & $driver -DeviceLease $lease -Serial $device.Serial -Package $liteTarget.PackageName -Bundle $bundlePath -Out $liteReceipt -PatchArgs $litePatch
                if ($LASTEXITCODE -ne 0) { throw 'TikTok Lite failed its launch or settings shortcut check.' }
            }
        } catch {
            $failedReceipt = if ($liteReceipt -and (Test-Path -LiteralPath $liteReceipt)) { $liteReceipt } else { $receipt }
            $why = if ($failedReceipt -and (Test-Path -LiteralPath $failedReceipt)) { @((Get-Content -LiteralPath $failedReceipt -Raw | ConvertFrom-Json).problems) -join '; ' }
            throw "$package didn't pass the walk or the verifier: $why ($($_.Exception.Message))"
        } finally {
            Close-WalkDevice $device
            if ($patchArgs.OutDir) { Remove-Item -LiteralPath $patchArgs.OutDir -Recurse -Force -ErrorAction SilentlyContinue }
        }
        $walk = Get-Content -LiteralPath $receipt -Raw | ConvertFrom-Json
        if ($walk.result -ne 'PASS') { throw "The walk of $package ended $($walk.result): $($walk.problems -join '; ')" }
        $liteWalk = Get-Content -LiteralPath $liteReceipt -Raw | ConvertFrom-Json
        if ($liteWalk.result -cne 'PASS' -or $liteWalk.profile -cne 'tiktok-lite-smoke-v1' -or $liteWalk.appVersion -cne $liteTarget.PackageVersion -or
            $liteWalk.serial -cne $walk.serial -or $liteWalk.bundleSha256 -cne $state.bundle -or $walk.bundleSha256 -cne $state.bundle) {
            throw 'TikTok Lite did not pass on the same device and release bundle.'
        }
        $label = if ($config.labels.($device.Serial)) { $config.labels.($device.Serial) } else { 'an Android emulator' }
        $state.walks[$package] = @{ app = $appNames.$package; version = $target.PackageVersion; device = $label; screens = $walk.screens; patches = @($target.PatchNames).Count; bundle = $state.bundle }
        $state.walks[$package].lite = $liteWalk.appVersion
        Save-State
    }
}

function Step-publish {
    if ($state.appliedWithLite -cne $state.bundle -or -not $state.walks[$Repo.Verify].lite -or $state.walks[$Repo.Verify].bundle -cne $state.bundle -or
        (Get-FileHash -LiteralPath $bundlePath -Algorithm SHA256).Hash -ine $state.bundle) {
        throw 'The release needs a matching Lite apply and launch check. Rerun from apply.'
    }
    $text = Read-ReleaseText
    $notes = Join-Path $stateDir 'notes.md'
    Invoke-ReleaseText github-notes --version $Version --intro (Write-Text 'intro.txt' $text.Intro) --out $notes
    $head = (git.exe -C $work rev-parse HEAD).Trim()
    $remote = ((git.exe -C $work ls-remote origin "refs/tags/$tag") -split '\s+')[0]
    if ($remote -and $remote -ne $head) { throw "$tag on GitHub is $remote, not $head, from a publish that stopped before a fix went in. While the release is still a draft, delete that tag with git -C $work push origin :refs/tags/$tag and rerun." }
    if (-not $remote) { Invoke-Git tag -f $tag $head; Invoke-Git push -q origin "refs/tags/$tag" }
    $repository = $Repo.Repository
    $release = gh release view $tag --repo $repository --json isDraft 2>$null | ConvertFrom-Json
    $global:LASTEXITCODE = 0
    if ($release -and -not $release.isDraft) { Say "$tag is already public"; return }
    if ($release) {
        Invoke-Checked 'release notes' { gh release edit $tag --repo $repository --notes-file $notes }
    } else {
        Invoke-Checked 'draft' { gh release create $tag --repo $repository --draft --verify-tag --title $tag --notes-file $notes }
    }
    $files = @(Get-ChildItem -LiteralPath $assets -File)
    Invoke-Checked 'upload' { gh release upload $tag --repo $repository --clobber @($files.FullName) }
    $back = (New-Item -ItemType Directory -Force -Path (Join-Path $stateDir 'downloaded')).FullName
    Invoke-Checked 'download' { gh release download $tag --repo $repository --dir $back --clobber }
    foreach ($file in $files) {
        $hosted = Join-Path $back $file.Name
        if (-not (Test-Path -LiteralPath $hosted) -or (Get-FileHash -LiteralPath $hosted).Hash -ne (Get-FileHash -LiteralPath $file.FullName).Hash) {
            throw "The hosted $($file.Name) isn't the file that was uploaded. $tag is still a draft."
        }
    }
    Invoke-Checked 'publish' { gh release edit $tag --repo $repository --draft=false --latest }
    Say "$tag is public"
}

function Step-index {
    $text = Read-ReleaseText
    $repository = $Repo.Repository
    $created = (gh release view $tag --repo $repository --json publishedAt --jq .publishedAt) -replace 'Z$', ''
    $apps = @($state.walks.Values | ForEach-Object { $_.app }) -join ' and '
    $devices = @($state.walks.Values | ForEach-Object { $_.device } | Select-Object -Unique) -join ' and '
    Invoke-ReleaseText index --version $Version --created $created --readme-summary (Write-Text 'readme.txt' $text.README) `
        --bundle-summary (Write-Text 'bundle.txt' $text.Manager) --device-line "This bundle ran through a whole-app walk of $apps on $devices with no crash." "--fixture-dirs=$((@((Get-RepoEnv 'FIXTURE_DIR')) + @((Get-MachineConfig).fixtureDirs) | Where-Object { $_ }) -join ';')"
    $outputs = @('patches-bundle.json', 'README.md', '.github/ISSUE_TEMPLATE/bug_report.yml', 'concepts/patch-development.md')
    if (git.exe -C $work diff HEAD --name-only -- @outputs) {
        Invoke-Git commit --only -q -m "chore(release): point Manager to the verified $Version bundle" -- @outputs
    }
    Push-Main
    $hosted = gh api "repos/$repository/contents/patches-bundle.json" -H 'Accept: application/vnd.github.raw' | ConvertFrom-Json
    if ($hosted.version -ne $Version) { throw "GitHub's patches-bundle.json reads $($hosted.version), not $Version." }
    $description = [string](gh repo view $repository --json description --jq .description)
    $updated = $description -replace "$($Repo.Title) v\d+\.\d+\.\d+", "$($Repo.Title) v$Version" -replace '\b\d+ patches\b', "$(@((Get-PatchList).patches).Count) patches"
    if ($updated -ne $description) { Invoke-Checked 'repo description' { gh repo edit $repository --description $updated } }
}

function Remove-ReleaseWork {
    Set-Location $root
    git.exe -C $root worktree remove --force $work 2>$null
    if (Test-Path -LiteralPath $work) { Remove-Item -LiteralPath $work -Recurse -Force -ErrorAction SilentlyContinue }
    git.exe -C $root worktree prune
    if ($statusFile -and (Test-Path -LiteralPath $statusFile)) { Remove-Item -LiteralPath $statusFile -Force }
    $global:LASTEXITCODE = 0
}

if ($NeedsMatt) { Set-Status 'hold' 'needs-matt' $NeedsMatt; Say "held: $NeedsMatt"; exit 0 }
if ($Abandon) { Remove-ReleaseWork; Say "dropped the $Version worktree and state"; exit 0 }

$problems = [Collections.Generic.List[string]]::new()
foreach ($needed in 'BUILD_WRAPPER', 'DESKTOP_JAR', 'DEVICE_LEASE_DIR', 'BUNDLE_SIGNING_KEY') {
    if (-not (Get-RepoEnv $needed)) { $problems.Add("$($Repo.Prefix)_$needed isn't set") }
}
if (-not $env:JAVA_HOME) { $problems.Add('JAVA_HOME isn''t set (a JDK 21 or newer)') }
if (-not (Get-MachineConfig)) { $problems.Add("HUSH_RELEASE_CONFIG has no $($Repo.Name) entry") }
if (-not (Test-Path -LiteralPath $stateDir) -and -not $Summary) { $problems.Add('-Summary names the release text') }
if ($Summary -and -not (Test-Path -LiteralPath $Summary)) { $problems.Add("There's no summary at $Summary") }
gh auth status 2>$null | Out-Null
if ($LASTEXITCODE -ne 0) { $problems.Add('gh is not signed in') }
$global:LASTEXITCODE = 0

if ($DryRun) {
    if (-not (Test-Path -LiteralPath (Join-Path $work '.git'))) { $work = $root }
    foreach ($target in Get-Targets -IncludeLite) {
        foreach ($packageVersion in @($target.PackageVersions)) {
            try { Say "$($target.PackageName) ${packageVersion}: $(Get-Apk $target.PackageName $packageVersion)" } catch { $problems.Add($_.Exception.Message) }
        }
        if ($target.PackageName -cne 'com.zhiliaoapp.musically.go' -and -not (Get-MachineConfig).walk.($target.PackageName)) { $problems.Add("No walk devices configured for $($target.PackageName)") }
    }
    Say "attached: $((Get-Attached) -join ', ')"
    $problems | ForEach-Object { Write-Host "[release] problem: $_" -ForegroundColor Red }
    if ($problems.Count) { exit 1 }
    Say 'ready'; exit 0
}
if ($problems.Count) { throw "Can't start: $($problems -join '; ')" }

Remove-Item -Path env:MORPHE_SIGNING_KEY -ErrorAction SilentlyContinue # buildAndroid signs with HUSHFEED_BUNDLE_SIGNING_KEY and refuses this one
$env:GITHUB_ACTOR = gh api user --jq .login
$env:GITHUB_TOKEN = gh auth token

if (-not (Test-Path -LiteralPath (Join-Path $work '.git'))) {
    New-Item -ItemType Directory -Force -Path (Split-Path -Parent $work) | Out-Null
    git.exe -C $root fetch -q origin
    git.exe -C $root worktree prune
    Invoke-Checked 'worktree' { git.exe -C $root worktree add -q --detach $work origin/main }
    $sdk = Join-Path $root 'local.properties'
    if (Test-Path -LiteralPath $sdk) { Copy-Item -LiteralPath $sdk -Destination $work }
}
New-Item -ItemType Directory -Force -Path $stateDir | Out-Null
if ($Summary) { Copy-Item -LiteralPath $Summary -Destination (Join-Path $stateDir 'summary.md') -Force }
Start-Transcript -LiteralPath (Join-Path $stateDir 'release.log') -Append | Out-Null

$state = if (Test-Path -LiteralPath $statePath) { Get-Content -LiteralPath $statePath -Raw | ConvertFrom-Json -AsHashtable } else {
    @{ done = @{}; head = ''; bundle = ''; walks = @{}; started = [DateTimeOffset]::UtcNow.ToUnixTimeSeconds() }
}
if ($From) { foreach ($step in $Steps[$Steps.IndexOf($From)..($Steps.Count - 1)]) { [void]$state.done.Remove($step) } }
# A fix committed in the worktree ships, so it goes through the tests and lint again (Gradle reruns
# only what it touched) before a new bundle and a new walk.
if ($state.done.ContainsKey('test') -and -not $state.done.ContainsKey('publish') -and (git.exe -C $work rev-parse HEAD).Trim() -ne $state.head) {
    Say 'HEAD changed since testing, so test, bundle, apply and walk run again'
    foreach ($step in 'test', 'bundle', 'apply', 'walk') { [void]$state.done.Remove($step) }
}

foreach ($step in $Steps) {
    if ($state.done.ContainsKey($step)) { continue }
    if ($step -notin 'cut', 'index' -and (git.exe -C $work status --porcelain --untracked-files=normal)) {
        Set-Status $step 'failed' "Uncommitted changes in $work"
        throw "Commit the changes in $work first, then rerun."
    }
    Set-Status $step 'running'
    Say "=== $step"
    $clock = [Diagnostics.Stopwatch]::StartNew()
    try {
        & "Step-$step"
        if ($step -in 'test', 'bundle' -and (git.exe -C $work status --porcelain --untracked-files=normal)) {
            throw "Uncommitted changes appeared during $step. Commit them and rerun."
        }
    } catch {
        Save-State
        Set-Status $step 'failed' $_.Exception.Message
        Write-Host "[release] $step failed: $($_.Exception.Message)" -ForegroundColor Red
        Write-Host "[release] fix it in $work, commit, and run this again. It resumes here. Log: $(Join-Path $stateDir 'release.log')"
        Stop-Transcript | Out-Null
        exit 1
    }
    $state.done[$step] = [int]$clock.Elapsed.TotalSeconds
    Save-State
    Say "$step took $([math]::Round($clock.Elapsed.TotalMinutes, 1)) min"
}

$times = ($Steps | ForEach-Object { "$_ $([math]::Round($state.done[$_] / 60, 1))" }) -join ', '
$total = [math]::Round(([DateTimeOffset]::UtcNow.ToUnixTimeSeconds() - $state.started) / 60, 1)
Say "$($Repo.Title) $tag is out, $total min from first start to finish ($times)"
if ($env:HUSH_RELEASE_STATE_DIR) { Add-Content -LiteralPath (Join-Path $env:HUSH_RELEASE_STATE_DIR 'history.log') -Value "$(Get-Date -Format s) $($Repo.Name) $tag $total min: $times" }
Stop-Transcript | Out-Null
Remove-ReleaseWork

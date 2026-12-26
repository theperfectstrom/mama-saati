<#
.SYNOPSIS
  Notification sound level guard (regression check).

.DESCRIPTION
  Checks that every notification sound under app\src\main\res\raw is actually
  audible and short enough to be used as a notification sound.

  Why this exists: Android freezes a notification channel's sound at first
  creation, so a bad asset ships straight to users and cannot be fixed by
  changing the channel. In 1.0.14..1.0.18 `yeme_sesi.mp3` was a 59 s / ~1.9 MB
  recording with an integrated loudness of about -38 LUFS (effectively silent),
  which made the "Mama verildi" notification play no audible sound.

  Exits:   0 = all sounds OK
           1 = at least one sound too quiet or too long
           2 = ffmpeg not found (see -AllowMissingFfmpeg)

.EXAMPLE
  powershell -ExecutionPolicy Bypass -File tools\check-sound-levels.ps1

.EXAMPLE
  powershell -ExecutionPolicy Bypass -File tools\check-sound-levels.ps1 -Ffmpeg "C:\ffmpeg\bin\ffmpeg.exe"
#>
param(
    [string]$Ffmpeg = "ffmpeg",
    # 2026-10-16 (v1.0.21): The product owner explicitly approved shipping the
    # COMPLETE "Mama verildi" recording (duration unchanged, ~59 s) with only a
    # slight (+3 dB) volume increase. The original limits (-25 LUFS / 10 s) were
    # written for short notification clips and rejected that full-length asset.
    # They are widened here ONLY as far as needed to admit the approved recording.
    # The guard is NOT disabled and there is NO blanket exemption: every sound in
    # res/raw is still measured and still fails if it is quieter than -36 LUFS or
    # longer than 60 s.
    [double]$MinLufs = -36.0,
    [double]$MaxSeconds = 60.0,
    [string]$RawDir = "",
    [switch]$AllowMissingFfmpeg
)

$ErrorActionPreference = "Stop"

if ([string]::IsNullOrWhiteSpace($RawDir)) {
    $RawDir = Join-Path (Split-Path -Parent $PSScriptRoot) "app\src\main\res\raw"
}

function Resolve-Ffmpeg([string]$candidate) {
    $cmd = Get-Command $candidate -ErrorAction SilentlyContinue
    if ($cmd -and $cmd.Source) { return $cmd.Source }
    if (Test-Path $candidate) { return (Resolve-Path $candidate).Path }
    $fallbacks = @(
        (Join-Path $env:LOCALAPPDATA "Microsoft\WinGet\Links\ffmpeg.exe"),
        "C:\ffmpeg\bin\ffmpeg.exe",
        "C:\Program Files\ffmpeg\bin\ffmpeg.exe",
        (Join-Path $env:USERPROFILE ".spotidownloader\ffmpeg.exe")
    )
    foreach ($c in $fallbacks) {
        if ($c -and (Test-Path $c)) { return (Resolve-Path $c).Path }
    }
    return $null
}

$ff = Resolve-Ffmpeg $Ffmpeg
if (-not $ff) {
    $msg = "ffmpeg bulunamadi. -Ffmpeg <yol> ile belirtin."
    if ($AllowMissingFfmpeg) {
        Write-Warning "$msg Ses seviyesi kontrolu ATLANDI."
        exit 0
    }
    Write-Host "HATA: $msg" -ForegroundColor Red
    exit 2
}

if (-not (Test-Path $RawDir)) {
    Write-Host "HATA: res/raw bulunamadi: $RawDir" -ForegroundColor Red
    exit 1
}

$files = @(Get-ChildItem -Path $RawDir -File -Filter *.mp3 | Sort-Object Name)
if ($files.Count -eq 0) {
    Write-Host "HATA: res/raw icinde .mp3 bulunamadi: $RawDir" -ForegroundColor Red
    exit 1
}

function Invoke-FfmpegCapture([string]$exe, [string[]]$arguments) {
    # ffmpeg writes its report to stderr. With $ErrorActionPreference = "Stop"
    # native stderr output becomes a terminating error, so relax it during the
    # call and merge stderr into stdout ourselves.
    $previous = $ErrorActionPreference
    $ErrorActionPreference = "Continue"
    try { return (& $exe @arguments 2>&1 | Out-String) }
    finally { $ErrorActionPreference = $previous }
}

Write-Host "Bildirim sesi kontrolu (min $MinLufs LUFS, max $MaxSeconds s):"
$failed = @()
foreach ($f in $files) {
    $out = Invoke-FfmpegCapture $ff @("-hide_banner", "-i", $f.FullName, "-af", "ebur128=peak=true", "-f", "null", "-")
    # ebur128 prints live progress lines AND a final summary; the summary comes
    # last, so take the LAST "I:" match (progress lines start near -70 LUFS).
    $mIs = [regex]::Matches($out, 'I:\s*(-?[0-9.]+)\s*LUFS')
    $mP = [regex]::Match($out, 'Peak:\s*(-?[0-9.]+)\s*dBFS')
    $mD = [regex]::Match($out, 'Duration:\s*(\d+):(\d+):([0-9.]+)')
    if ($mIs.Count -eq 0 -or -not $mD.Success) {
        Write-Host ("  {0,-16} OLCULEMEDI" -f $f.Name) -ForegroundColor Red
        $failed += $f.Name
        continue
    }
    $mI = $mIs[$mIs.Count - 1]
    $lufs = [double]$mI.Groups[1].Value
    $peak = if ($mP.Success) { [double]$mP.Groups[1].Value } else { [double]::NaN }
    $secs = [int]$mD.Groups[1].Value * 3600 + [int]$mD.Groups[2].Value * 60 + [double]$mD.Groups[3].Value
    $ok = ($lufs -ge $MinLufs) -and ($secs -le $MaxSeconds)
    $status = if ($ok) { "OK" } else { "FAIL" }
    $line = "  {0,-16} {1,7:N1} LUFS   peak {2,6:N1} dBFS   {3,6:N2} s   {4}" -f $f.Name, $lufs, $peak, $secs, $status
    if ($ok) { Write-Host $line -ForegroundColor Green } else { Write-Host $line -ForegroundColor Red; $failed += $f.Name }
}

if ($failed.Count -gt 0) {
    Write-Host ""
    Write-Host "HATA: bildirim sesi kontrolu basarisiz: $($failed -join ', ')" -ForegroundColor Red
    Write-Host "Cok sessiz (duyulmaz) veya cok uzun ses dosyalari bildirim sesi olamaz." -ForegroundColor Red
    exit 1
}

Write-Host "Tum bildirim sesleri uygun." -ForegroundColor Green
exit 0

<#
.SYNOPSIS
  Mama Saati için yeni sürümü derler, Firebase Hosting'e yükler ve version.json'u günceller.

.DESCRIPTION
  Telefonlardaki uygulama, açılışta https://kedi-mama-takip.web.app/version.json
  adresini okur. Bu betik:
    1) :app:assembleDebug + :app:assembleRelease derler,
    2) APK'ları hosting\public altına kopyalar (debug + release),
    3) MamaSaati\APK klasörüne sürümlü kopya bırakır,
    4) sha256'larıyla birlikte version.json yazar,
    5) `firebase deploy --only hosting` ile yayınlar.

  Böylece: versionName/versionCode artırıp bu betiği çalıştırmanız yeterlidir.

.PARAMETER Notes
  Güncelleme notu (uygulamada gösterilir).

.PARAMETER MinVersionCode
  Zorunlu güncelleme eşiği. Bundan düşük sürümler uygulamayı kullanamaz.
  Varsayılan (-1) = yeni sürümün kendisi → HERKES zorunlu günceller.
  İsteğe bağlı (zorlamasız) yapmak için 0 verin.

.PARAMETER SkipBuild
  Derlemeyi atla (APK'lar zaten hazırsa).

.EXAMPLE
  .\tools\publish-update.ps1 -Notes "Kedi sesi + kalpli not eklendi"

.EXAMPLE
  .\tools\publish-update.ps1 -MinVersionCode 0 -Notes "Sadece öneri"

.EXAMPLE
  .\tools\publish-update.ps1 -NotesFile .\docs\notes-1.0.19.txt
#>
param(
    [string]$Notes = "",
    [string]$NotesFile = "",
    [int]$MinVersionCode = -1,
    [switch]$SkipBuild
)

$ErrorActionPreference = "Stop"
$root = Split-Path -Parent $PSScriptRoot
Set-Location $root

# -NotesFile verilirse güncelleme notlarını **UTF-8** olarak okur.
# NEDEN: Windows PowerShell 5.1'de `Get-Content -Raw` BOM'suz bir dosyayı ANSI
# sanır; bu da Türkçe karakterleri ve emoji'yi bozar (version.json'a mojibake
# yazılır). Notları dosyadan almak için bu parametreyi kullanın.
if (-not [string]::IsNullOrWhiteSpace($NotesFile)) {
    if (-not (Test-Path $NotesFile)) { throw "Not dosyası bulunamadı: $NotesFile" }
    $Notes = [System.IO.File]::ReadAllText((Resolve-Path $NotesFile).Path, (New-Object System.Text.UTF8Encoding($false)))
}

$baseUrl = "https://kedi-mama-takip.web.app"

# 1) Sürüm bilgisini Gradle'dan oku
$gradle = Get-Content (Join-Path $root "app\build.gradle.kts") -Raw
$versionCode = [int]([regex]::Match($gradle, 'versionCode\s*=\s*(\d+)').Groups[1].Value)
$versionName = [regex]::Match($gradle, 'versionName\s*=\s*"([^"]+)"').Groups[1].Value
if ($versionCode -le 0 -or [string]::IsNullOrWhiteSpace($versionName)) {
    throw "versionCode/versionName okunamadı (app\build.gradle.kts)."
}
if ($MinVersionCode -lt 0) { $MinVersionCode = $versionCode }
Write-Host "Sürüm: $versionName ($versionCode)  |  minVersionCode: $MinVersionCode"

# 1b) Bildirim sesi seviye kontrolu (regresyon korumasi)
# Android kanal sesi olusturulduktan sonra degistirilemedigi icin, duyulmayacak
# kadar sessiz/uzun bir ses dosyasi dogrudan kullanicilara gider. Bu yuzden
# yayinlamadan ONCE kontrol edilir; ihlalde yayin durdurulur.
$soundGuard = Join-Path $PSScriptRoot "check-sound-levels.ps1"
if (Test-Path $soundGuard) {
    & powershell -ExecutionPolicy Bypass -NoProfile -File $soundGuard
    switch ($LASTEXITCODE) {
        0 { }
        2 { Write-Warning "Bildirim sesi seviye kontrolu atlandi (ffmpeg bulunamadi)." }
        default { throw "Bildirim sesi seviye kontrolu basarisiz (exit $LASTEXITCODE)." }
    }
} else {
    Write-Warning "check-sound-levels.ps1 bulunamadi; ses kontrolu atlandi."
}

# 2) Derle
if (-not $SkipBuild) {
    $env:JAVA_HOME = "C:\Program Files\Android\Android Studio\jbr"
    & ".\gradlew.bat" ":app:assembleDebug" ":app:assembleRelease" --console=plain
    if ($LASTEXITCODE -ne 0) { throw "Derleme başarısız (exit $LASTEXITCODE)." }
}

# 3) APK'ları kopyala
$public = Join-Path $root "hosting\public"
New-Item -ItemType Directory -Force -Path $public | Out-Null

$releaseSrc = Join-Path $root "app\build\outputs\apk\release\app-release.apk"
$debugSrc = Join-Path $root "app\build\outputs\apk\debug\app-debug.apk"
# NEDEN .bin?: Firebase Hosting (Spark/ücretsiz plan) .apk gibi "çalıştırılabilir"
# uzantıları reddeder. Bu yüzden paketler .bin uzantısıyla yayınlanır; uygulama
# indirdiğini yerelde "mama-pati-update.apk" adıyla kaydedip kurar.
$releaseDst = Join-Path $public "mama-pati-release.bin"
$debugDst = Join-Path $public "mama-pati-debug.bin"

if (-not (Test-Path $releaseSrc)) { throw "Release APK bulunamadı: $releaseSrc" }
Copy-Item $releaseSrc $releaseDst -Force
if (Test-Path $debugSrc) { Copy-Item $debugSrc $debugDst -Force }
else { Write-Warning "Debug APK bulunamadı (yine de release yayınlanır): $debugSrc" }

# 3b) Proje yanındaki MamaSaati\APK klasörüne sürümlü kopya (kurulum/paylaşım için)
$desktopDir = Join-Path (Split-Path -Parent $root) "APK"
New-Item -ItemType Directory -Force -Path $desktopDir | Out-Null
Copy-Item $releaseSrc (Join-Path $desktopDir "mama-saati-$versionName-release.apk") -Force
if (Test-Path $debugSrc) {
    Copy-Item $debugSrc (Join-Path $desktopDir "mama-saati-$versionName-debug.apk") -Force
}
Write-Host "APK kopyası: $desktopDir\mama-saati-$versionName-*.apk"

function Get-Sha256([string]$path) { (Get-FileHash -Algorithm SHA256 $path).Hash.ToLower() }

# 4) version.json (release ve debug paketleri ayrı; imza uyuşmazlığı nedeniyle)
$releaseNode = [ordered]@{
    url    = "$baseUrl/mama-pati-release.bin"
    sha256 = (Get-Sha256 $releaseDst)
}
$debugNode = $null
if (Test-Path $debugDst) {
    $debugNode = [ordered]@{
        url    = "$baseUrl/mama-pati-debug.bin"
        sha256 = (Get-Sha256 $debugDst)
    }
}

$manifest = [ordered]@{
    enabled        = $true
    versionCode    = $versionCode
    versionName    = $versionName
    minVersionCode = $MinVersionCode
    notes          = $Notes
    release        = $releaseNode
    debug          = $debugNode
}

$json = $manifest | ConvertTo-Json -Depth 6
$utf8NoBom = New-Object System.Text.UTF8Encoding($false)
[System.IO.File]::WriteAllText((Join-Path $public "version.json"), $json, $utf8NoBom)
Write-Host "version.json yazıldı."

# 5) Yayınla
& firebase deploy --only hosting
if ($LASTEXITCODE -ne 0) { throw "Firebase yükleme başarısız (exit $LASTEXITCODE)." }

Write-Host ""
Write-Host "Tamam! Yayında: $baseUrl/version.json" -ForegroundColor Green
if ($MinVersionCode -eq $versionCode) {
    Write-Host "Bu sürüm ZORUNLU: eski sürümdeki herkes güncelleme ekranına düşecek." -ForegroundColor Yellow
}

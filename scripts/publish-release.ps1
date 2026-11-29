param(
    [Parameter(Mandatory = $true)][int]$VersionCode,
    [Parameter(Mandatory = $true)][string]$VersionName,
    [Parameter(Mandatory = $true)][string]$Repo, # e.g. "yourname/cristalina-releases"
    [string]$Notes = "Bug fixes and improvements",
    [bool]$Force = $false,
    [string]$KeystorePath = "C:\keys\my-upload-key.jks"
)

$ErrorActionPreference = "Stop"

if (-not (Test-Path $KeystorePath)) {
    throw "Keystore not found at $KeystorePath. Generate once with: keytool -genkeypair -v -keystore C:\keys\my-upload-key.jks -alias upload -keyalg RSA -keysize 2048 -validity 10000"
}

$storePass = Read-Host "Enter Keystore Password" -AsSecureString
$plainPass = [Runtime.InteropServices.Marshal]::PtrToStringAuto(
    [Runtime.InteropServices.Marshal]::SecureStringToBSTR($storePass)
)

$env:KEYSTORE_PATH = $KeystorePath
$env:STORE_PASSWORD = $plainPass
$env:KEY_PASSWORD = $plainPass

$manifestUrl = "https://raw.githubusercontent.com/$Repo/main/version.json"
$stringsFile = "app\src\main\res\values\strings.xml"
$stringsContent = Get-Content $stringsFile -Raw
$stringsContent = [regex]::Replace(
    $stringsContent,
    '<string name="default_update_manifest_url"[^>]*>.*?</string>',
    "<string name=`"default_update_manifest_url`" translatable=`"false`">$manifestUrl</string>"
)
Set-Content $stringsFile $stringsContent -NoNewline -Encoding UTF8

# Update versionCode and versionName in app/build.gradle.kts
$gradleFile = "app\build.gradle.kts"
$content = Get-Content $gradleFile -Raw
$content = [regex]::Replace($content, 'versionCode = \d+', "versionCode = $VersionCode")
$content = [regex]::Replace($content, 'versionName = "[^"]+"', "versionName = `"$VersionName`"")
Set-Content $gradleFile $content -NoNewline -Encoding UTF8

# Build signed release APK (requires Gradle installed or Android Studio terminal)
if (Test-Path ".\gradlew.bat") {
    .\gradlew.bat assembleRelease
} else {
    gradle assembleRelease
}

New-Item -ItemType Directory -Path "release" -Force | Out-Null
Copy-Item "app\build\outputs\apk\release\app-release.apk" "release\app.apk" -Force

$hash = (Get-FileHash "release\app.apk" -Algorithm SHA256).Hash.ToLower()
Write-Host "SHA-256: $hash"

$jsonObj = [ordered]@{
    versionCode = $VersionCode
    versionName = $VersionName
    apkUrl      = "https://github.com/$Repo/releases/latest/download/app.apk"
    sha256      = $hash
    force       = $Force
    notes       = $Notes
}
$jsonObj | ConvertTo-Json -Depth 3 | Set-Content "version.json" -Encoding UTF8
Copy-Item "version.json" "release\version.json" -Force

gh release create "v$VersionCode" "release\app.apk" "release\version.json" --repo $Repo --title "Version $VersionName" --notes $Notes

git add version.json app/build.gradle.kts
git commit -m "Release v$VersionCode ($VersionName)"
git push -u origin main

Write-Host "Published! Check manifest URL: $manifestUrl"

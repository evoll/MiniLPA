param(
    [ValidateSet("arm64-v8a", "x86_64")]
    [string[]]$Abi = @("arm64-v8a", "x86_64"),
    [string]$NdkVersion = "30.0.16248370",
    [string]$CMakeVersion = "3.31.6"
)

$ErrorActionPreference = "Stop"

$lpacRevision = "c2fcf5e4b21c712d54e35a11da2ad9ad134fb821"
$lpacRepository = "https://github.com/estkme-group/lpac.git"
$projectRoot = (Resolve-Path (Join-Path $PSScriptRoot "..")).Path
$buildRoot = Join-Path $projectRoot "build/android-lpac"
$sourceDirectory = Join-Path $buildRoot "lpac-$($lpacRevision.Substring(0, 12))"
$sdkRoot = $env:ANDROID_SDK_ROOT
if ([string]::IsNullOrWhiteSpace($sdkRoot)) { $sdkRoot = $env:ANDROID_HOME }
if ([string]::IsNullOrWhiteSpace($sdkRoot) -and $env:LOCALAPPDATA) {
    $candidate = Join-Path $env:LOCALAPPDATA "Android/Sdk"
    if (Test-Path $candidate) { $sdkRoot = $candidate }
}
if ([string]::IsNullOrWhiteSpace($sdkRoot)) {
    throw "Set ANDROID_SDK_ROOT (or ANDROID_HOME) and install Android NDK $NdkVersion plus CMake $CMakeVersion."
}

$ndkRoot = $env:ANDROID_NDK_ROOT
if ([string]::IsNullOrWhiteSpace($ndkRoot)) { $ndkRoot = Join-Path $sdkRoot "ndk/$NdkVersion" }
$toolchainFile = Join-Path $ndkRoot "build/cmake/android.toolchain.cmake"
if (-not (Test-Path $toolchainFile)) { throw "Android NDK toolchain not found: $toolchainFile" }

$cmakeDirectory = Join-Path $sdkRoot "cmake/$CMakeVersion/bin"
$isWindowsHost = $env:OS -eq "Windows_NT" -or $PSVersionTable.PSVersion.Major -lt 6
$cmakeName = if ($isWindowsHost) { "cmake.exe" } else { "cmake" }
$ninjaName = if ($isWindowsHost) { "ninja.exe" } else { "ninja" }
$cmakePath = Join-Path $cmakeDirectory $cmakeName
if (-not (Test-Path $cmakePath)) {
    $cmakeCommand = Get-Command cmake -ErrorAction SilentlyContinue
    if ($null -eq $cmakeCommand) { throw "CMake $CMakeVersion was not found in the Android SDK or PATH." }
    $cmakePath = $cmakeCommand.Source
}
$ninjaPath = Join-Path $cmakeDirectory $ninjaName
if (-not (Test-Path $ninjaPath)) {
    $ninjaCommand = Get-Command ninja -ErrorAction SilentlyContinue
    if ($null -eq $ninjaCommand) { throw "Ninja was not found in Android SDK CMake $CMakeVersion or PATH." }
    $ninjaPath = $ninjaCommand.Source
}

$gitCommand = Get-Command git -ErrorAction SilentlyContinue
if ($null -eq $gitCommand) { throw "Git is required to fetch the pinned LPAC source." }
New-Item -ItemType Directory -Force -Path $buildRoot | Out-Null

if (-not (Test-Path (Join-Path $sourceDirectory ".git"))) {
    if (Test-Path $sourceDirectory) {
        throw "The preserved LPAC source path exists but is not a Git checkout: $sourceDirectory"
    }
    & $gitCommand.Source clone --filter=blob:none --no-checkout $lpacRepository $sourceDirectory
    if ($LASTEXITCODE -ne 0) { throw "Could not clone LPAC source (exit $LASTEXITCODE)." }
}

$sourceHead = (& $gitCommand.Source -C $sourceDirectory rev-parse HEAD).Trim()
if ($LASTEXITCODE -ne 0) { throw "Could not read the LPAC source revision." }
if ($sourceHead -ne $lpacRevision) {
    & $gitCommand.Source -C $sourceDirectory checkout --detach $lpacRevision
    if ($LASTEXITCODE -ne 0) { throw "Could not check out pinned LPAC revision $lpacRevision." }
}
$dirtySource = & $gitCommand.Source -C $sourceDirectory status --porcelain
if ($LASTEXITCODE -ne 0) { throw "Could not inspect the LPAC source checkout." }
$sourceChanges = @($dirtySource | Where-Object { -not [string]::IsNullOrWhiteSpace($_) })
$stdioPath = Join-Path $sourceDirectory "driver/apdu/stdio.c"
if ($sourceChanges.Count -eq 0) {
    $stdioSource = [System.IO.File]::ReadAllText($stdioPath)
    $legacyChecks = [regex]::Matches($stdioSource, 'if\s*\(\s*json_request\(').Count
    if ($legacyChecks -ne 3) {
        throw "Expected three LPAC 2.3.0 checked stdio json_request() conditions, found $legacyChecks; refusing an unreviewed patch."
    }
    $stdioSource = [regex]::Replace($stdioSource, 'if\s*\(\s*json_request\(', 'if (!json_request(')
    [System.IO.File]::WriteAllText($stdioPath, $stdioSource, [System.Text.UTF8Encoding]::new($false))
} else {
    $changedPaths = @(& $gitCommand.Source -C $sourceDirectory diff --name-only)
    if ($LASTEXITCODE -ne 0 -or $sourceChanges.Count -ne 1 -or $sourceChanges[0].Trim() -ne "M driver/apdu/stdio.c" -or
        $changedPaths.Count -ne 1 -or $changedPaths[0] -ne "driver/apdu/stdio.c") {
        throw "The preserved LPAC checkout has unexpected local changes; inspect $sourceDirectory before building."
    }
    $stdioSource = [System.IO.File]::ReadAllText($stdioPath)
    $patchedChecks = [regex]::Matches($stdioSource, 'if\s*\(\s*!json_request\(').Count
    $legacyChecks = [regex]::Matches($stdioSource, 'if\s*\(\s*json_request\(').Count
    if ($patchedChecks -ne 3 -or $legacyChecks -ne 0) {
        throw "The preserved LPAC stdio patch is not the expected three-condition fix; inspect $sourceDirectory."
    }
}

foreach ($targetAbi in $Abi) {
    $nativeBuild = Join-Path $buildRoot "build-$targetAbi"
    $assetDirectory = Join-Path $projectRoot "android-client/src/main/assets/lpac/$targetAbi"
    New-Item -ItemType Directory -Force -Path $nativeBuild, $assetDirectory | Out-Null

    $configureArgs = @(
        "-S", $sourceDirectory,
        "-B", $nativeBuild,
        "-G", "Ninja",
        "-DCMAKE_MAKE_PROGRAM=$ninjaPath",
        "-DCMAKE_TOOLCHAIN_FILE=$toolchainFile",
        "-DANDROID_ABI=$targetAbi",
        "-DANDROID_PLATFORM=android-26",
        "-DANDROID_STL=c++_static",
        "-DCMAKE_BUILD_TYPE=Release",
        "-DCMAKE_POSITION_INDEPENDENT_CODE=ON",
        "-DCMAKE_INSTALL_BINDIR=executables",
        "-DLPAC_DYNAMIC_DRIVERS=OFF",
        "-DLPAC_WITH_APDU_PCSC=OFF",
        "-DLPAC_WITH_APDU_AT=OFF",
        "-DLPAC_WITH_APDU_GBINDER=OFF",
        "-DLPAC_WITH_APDU_QMI=OFF",
        "-DLPAC_WITH_APDU_QMI_QRTR=OFF",
        "-DLPAC_WITH_APDU_UQMI=OFF",
        "-DLPAC_WITH_APDU_MBIM=OFF",
        "-DLPAC_WITH_HTTP_CURL=OFF"
    )

    & $cmakePath @configureArgs
    if ($LASTEXITCODE -ne 0) { throw "LPAC CMake configuration failed for $targetAbi (exit $LASTEXITCODE)." }
    & $cmakePath --build $nativeBuild --parallel 2
    if ($LASTEXITCODE -ne 0) { throw "LPAC build failed for $targetAbi (exit $LASTEXITCODE)." }
    & $cmakePath --install $nativeBuild --prefix $assetDirectory
    if ($LASTEXITCODE -ne 0) { throw "LPAC install failed for $targetAbi (exit $LASTEXITCODE)." }

    $runtimeDirectory = Join-Path $assetDirectory "executables"
    $requiredFiles = @(
        (Join-Path $runtimeDirectory "lpac")
    )
    foreach ($requiredFile in $requiredFiles) {
        if (-not (Test-Path $requiredFile -PathType Leaf)) {
            throw "LPAC build did not produce the required runtime file: $requiredFile"
        }
    }

    $licenseDirectory = Join-Path $assetDirectory "licenses"
    New-Item -ItemType Directory -Force -Path $licenseDirectory | Out-Null
    foreach ($license in @("AGPL-3.0-only.txt", "LGPL-2.1-only.txt", "MIT.txt")) {
        $licenseSource = Join-Path $sourceDirectory "LICENSES/$license"
        if (-not (Test-Path $licenseSource -PathType Leaf)) {
            throw "Pinned LPAC source is missing its declared license text: $licenseSource"
        }
        Copy-Item -LiteralPath $licenseSource -Destination (Join-Path $licenseDirectory $license) -Force
    }

    $manifest = [ordered]@{
        lpacVersion = "2.3.0"
        sourceRevision = $lpacRevision
        abi = $targetAbi
        minAndroidApi = 26
        apduDriver = "stdio"
        httpDriver = "stdio"
    }
    $manifestJson = $manifest | ConvertTo-Json
    [System.IO.File]::WriteAllText((Join-Path $assetDirectory "runtime-manifest.json"), $manifestJson, [System.Text.UTF8Encoding]::new($false))
    Write-Host "Built patched LPAC 2.3.0 for $targetAbi at $assetDirectory"
}

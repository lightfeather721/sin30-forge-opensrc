# Verifies the shipped payload JAR and injectable DLL.
#
# Checks (all of them fail the build, none of them need the internet):
#   1. dist\sin30(dll/jar name).jar and dist\sin30(dll/jar name).dll exist and are non-trivial.
#   2. The module inventory lists 67 modules.
#   3. The JAR exposes the agent manifest.
#   4. The DLL contains no plaintext copy of the payload (it ships encrypted).
#   5. The JAR that CMake encrypted into the DLL is byte-identical to the shipped
#      JAR (native/build/dll/<name>.jar.plain is written by the cipher tool).
#   6. Nothing in the distribution is an executable injector.
param([Parameter(Mandatory = $true)][string]$Dist)

$ErrorActionPreference = 'Stop'
$ProjectRoot = $PSScriptRoot
$artifactName = 'sin30' + [char]0x00b0
$jarPath = Join-Path $Dist "$artifactName.jar"
$dllPath = Join-Path $Dist "$artifactName.dll"
$inventoryPath = Join-Path $Dist 'module-inventory.json'
$problems = New-Object System.Collections.Generic.List[string]

function Fail([string]$message) { $script:problems.Add($message) }

foreach ($file in @($jarPath, $dllPath)) {
    if (-not (Test-Path -LiteralPath $file)) { Fail "missing artifact: $file"; continue }
    $length = (Get-Item -LiteralPath $file).Length
    if ($length -lt 100000) { Fail ("{0} is only {1} bytes" -f (Split-Path $file -Leaf), $length) }
}

# --- 2. module inventory --------------------------------------------------
$moduleCount = 0
if (Test-Path -LiteralPath $inventoryPath) {
    $inventory = Get-Content -LiteralPath $inventoryPath -Raw -Encoding UTF8 | ConvertFrom-Json
    $moduleCount = [int]$inventory.count
    if ($moduleCount -ne 67) { Fail "module inventory count is $moduleCount, expected 67" }
} else {
    Fail "missing module inventory: $inventoryPath"
}

# --- 3. JAR payload -------------------------------------------------------
$sha = [Security.Cryptography.SHA256]::Create()
function Get-Sha256([string]$path) {
    $stream = [IO.File]::OpenRead($path)
    try {
        return -join ($sha.ComputeHash($stream) | ForEach-Object { $_.ToString('x2') })
    } finally { $stream.Dispose() }
}

if (Test-Path -LiteralPath $jarPath) {
    Add-Type -AssemblyName System.IO.Compression.FileSystem
    $zip = [IO.Compression.ZipFile]::OpenRead($jarPath)
    try {
        $entries = $zip.Entries
        $manifestEntry = $entries | Where-Object { $_.FullName -eq 'META-INF/MANIFEST.MF' } | Select-Object -First 1
        if (-not $manifestEntry) {
            Fail 'JAR has no META-INF/MANIFEST.MF'
        } else {
            $reader = New-Object IO.StreamReader($manifestEntry.Open())
            try { $manifest = $reader.ReadToEnd() } finally { $reader.Dispose() }
            foreach ($key in @('Premain-Class:', 'Agent-Class:', 'Can-Retransform-Classes: true')) {
                if ($manifest -notlike "*$key*") { Fail "JAR manifest is missing '$key'" }
            }
        }
    } finally { $zip.Dispose() }
}

# --- 4/5. DLL payload -----------------------------------------------------
$jarSha = if (Test-Path -LiteralPath $jarPath) { Get-Sha256 $jarPath } else { '' }
if (Test-Path -LiteralPath $dllPath) {
    $bytes = [IO.File]::ReadAllBytes($dllPath)
    $text = [Text.Encoding]::ASCII.GetString($bytes)
    if ($text.Contains('PK' + [char]3 + [char]4) -and $text.Contains('META-INF/MANIFEST.MF')) {
        Fail 'DLL appears to embed a plaintext JAR (expected a ChaCha20 blob)'
    }
    $plain = Join-Path $ProjectRoot (Join-Path 'native/build/dll' ("$artifactName.jar.plain"))
    if (Test-Path -LiteralPath $plain) {
        $plainSha = Get-Sha256 $plain
        if ($plainSha -ne $jarSha) {
            Fail "the JAR encrypted into the DLL ($plainSha) is not the shipped JAR ($jarSha)"
        }
    } else {
        Fail "missing $plain - rebuild with Build.ps1 so the cipher tool can prove the round trip"
    }
}

# --- 6. no injector in the distribution -----------------------------------
$executables = @(Get-ChildItem -LiteralPath $Dist -Filter '*.exe' -File -ErrorAction SilentlyContinue)
if ($executables.Count -gt 0) { Fail "distribution contains an executable: $($executables[0].Name)" }

$report = [ordered]@{
    Dist          = (Resolve-Path -LiteralPath $Dist).Path
    Jar           = if (Test-Path -LiteralPath $jarPath) { [ordered]@{ Name = (Split-Path $jarPath -Leaf); Bytes = (Get-Item $jarPath).Length; Sha256 = $jarSha } } else { $null }
    Dll           = if (Test-Path -LiteralPath $dllPath) { [ordered]@{ Name = (Split-Path $dllPath -Leaf); Bytes = (Get-Item $dllPath).Length; Sha256 = (Get-Sha256 $dllPath) } } else { $null }
    Modules       = $moduleCount
    Problems      = @($problems)
    Ok            = ($problems.Count -eq 0)
}
$report | ConvertTo-Json -Depth 6
foreach ($problem in $problems) { Write-Error $problem -ErrorAction Continue }
if ($problems.Count -gt 0) { exit 1 }

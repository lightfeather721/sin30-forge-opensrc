# Generates build/verification/module-inventory.json without the Java test source set.
# The inventory used to be written by ModulePortTest; the test tree was removed,
# so this script reproduces the same content from source statically:
#   - module registration order and class names from ModuleManager#initModules
#   - module names and categories from each module's super("<name>", Category.X) call
# Verify-Artifacts.ps1 consumes only "modules.<name>.{category,class}".
param(
    [string]$ProjectRoot = (Split-Path $PSScriptRoot -Parent),
    # Release payloads compile a rewritten copy of the tree (build/release/java).
    # Point the scan there so the inventory matches the classes that actually ship.
    [string]$SourceRoot = ''
)

$ErrorActionPreference = 'Stop'

try {
    $srcRoot = if ($SourceRoot) { $SourceRoot } else { Join-Path $ProjectRoot 'src/sin30/java' }
    $managerPath = Join-Path $srcRoot 'client/sin30/manager/ModuleManager.java'
    if (-not (Test-Path -LiteralPath $managerPath)) { throw "ModuleManager not found: $managerPath" }

    $categoryDisplay = @{}
    $categoryPath = Join-Path $srcRoot 'client/sin30/modules/Category.java'
    foreach ($match in [regex]::Matches((Get-Content -Raw -Encoding UTF8 $categoryPath), '([A-Z]+)\("([^"]+)"\)')) {
        $categoryDisplay[$match.Groups[1].Value] = $match.Groups[2].Value
    }
    if ($categoryDisplay.Count -eq 0) { throw 'No Category constants parsed' }

    $registered = [System.Collections.Generic.List[string]]::new()
    foreach ($line in Get-Content -LiteralPath $managerPath -Encoding UTF8) {
        $m = [regex]::Match($line, 'register\(new\s+([A-Za-z0-9_]+)\s*\(\s*\)\s*\)')
        if ($m.Success) { $registered.Add($m.Groups[1].Value) }
    }
    if ($registered.Count -eq 0) { throw 'No register(new X()) calls found in ModuleManager' }

    $modules = [ordered]@{}
    foreach ($simpleName in $registered) {
        $files = @(Get-ChildItem $srcRoot -Recurse -File -Filter "$simpleName.java")
        if ($files.Count -ne 1) { throw "Expected exactly one source for $simpleName, found $($files.Count)" }
        $text = Get-Content -Raw -Encoding UTF8 $files[0].FullName
        $package = [regex]::Match($text, '(?m)^\s*package\s+([\w\.]+)\s*;').Groups[1].Value
        if (-not $package) { throw "No package declaration in $($files[0].FullName)" }
        $sup = [regex]::Match($text, 'super\(\s*"([^"]+)"\s*,\s*Category\.([A-Z]+)')
        if (-not $sup.Success) { throw "No super(`"<name>`", Category.X) in $($files[0].FullName)" }
        $name = $sup.Groups[1].Value
        $category = $sup.Groups[2].Value
        if (-not $categoryDisplay.ContainsKey($category)) { throw "Unknown category $category in $simpleName" }
        if ($modules.Contains($name)) { throw "Duplicate module name: $name" }
        $modules[$name] = [ordered]@{
            category = $categoryDisplay[$category]
            class    = "$package.$simpleName"
        }
    }

    $outDir = Join-Path $ProjectRoot 'build/verification'
    New-Item -ItemType Directory -Force -Path $outDir | Out-Null
    $outFile = Join-Path $outDir 'module-inventory.json'
    $inventory = [ordered]@{
        version = 2
        source  = 'tools/Generate-ModuleInventory.ps1'
        count   = $modules.Count
        modules = $modules
    }
    ($inventory | ConvertTo-Json -Depth 6) | Set-Content -LiteralPath $outFile -Encoding UTF8
    Write-Output "module-inventory: $($modules.Count) modules -> $outFile"
} catch {
    Write-Error $_.Exception.Message
    exit 1
}

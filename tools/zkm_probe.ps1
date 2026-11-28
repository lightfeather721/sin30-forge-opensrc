$ErrorActionPreference = 'Stop'
if (-not $env:JAVA_HOME) { throw 'Set JAVA_HOME to a JDK 17 before running this probe' }
$java = Join-Path $env:JAVA_HOME 'bin\java.exe'
$cache = Join-Path $env:USERPROFILE '.gradle\caches'
$jars = @()
$jars += Get-ChildItem (Join-Path $cache 'forge_gradle\maven_downloader') -Recurse -File -Filter '*.jar' |
  Where-Object { $_.Name -notmatch '(-sources|-javadoc|natives-|universal|userdev)' } |
  Select-Object -ExpandProperty FullName
$jars += Get-ChildItem (Join-Path $cache 'modules-2\files-2.1') -Recurse -File -Filter '*.jar' |
  Where-Object { $_.FullName -notmatch '\\transforms\\' -and $_.Name -notmatch '(-sources|-javadoc|natives-)' } |
  Select-Object -ExpandProperty FullName
$jars += Get-ChildItem (Join-Path $cache 'forge_gradle\minecraft_user_repo\net\minecraftforge\forge\1.20.1-47.4.20') -File -Filter '*-srg.jar' |
  Select-Object -ExpandProperty FullName
$jars = $jars | Sort-Object -Unique
$out = Join-Path $PSScriptRoot '..\build\obf-probe-raw2'
Remove-Item $out -Recurse -Force -ErrorAction SilentlyContinue
New-Item -ItemType Directory -Force $out | Out-Null
$cp = ($jars | ForEach-Object { '"' + $_.Replace('\','/') + '"' }) -join ' '
$script = @(
  "classpath $cp;"
  'open "build/reobfJar/output.jar";'
  'fixedClasses client.sin30.dll.ModuleInit;'
  'fixedClasses client.sin30.dll.ClientInit;'
  'fixedClasses asm.patchify.loader.PatchAgent;'
  'fixedClasses asm.patchify.loader.ClassAgent;'
  'obfuscate encryptStringLiterals=normal obfuscateFlow=none;'
  'saveAll "build/obf-probe-raw2/output.jar";'
)
Set-Content -Encoding UTF8 (Join-Path $out 'test.zkm') ($script -join "`n")
& $java -jar (Join-Path $PSScriptRoot '..\..\obf\ZelixKlassMaster-27-main\build\libs\zkm27.jar') (Join-Path $out 'test.zkm') *> (Join-Path $out 'ZKM_log.txt')
Write-Output "exit=$LASTEXITCODE jars=$($jars.Count)"
Get-Content (Join-Path $out 'ZKM_log.txt') -Tail 80
Get-Item (Join-Path $out 'output.jar') -ErrorAction SilentlyContinue | Select-Object FullName,Length

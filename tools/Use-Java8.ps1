param([string]$JdkPath = '')
$ErrorActionPreference = 'Stop'
function Test-ProjectJava8([string]$Candidate) {
    if ([string]::IsNullOrWhiteSpace($Candidate)) { return $false }
    $taskRelease = Join-Path $Candidate 'release'
    if (-not (Test-Path -LiteralPath (Join-Path $Candidate 'bin\javac.exe')) -or -not (Test-Path -LiteralPath $taskRelease)) { return $false }
    return [bool]((Get-Content -LiteralPath $taskRelease -Raw) -match '(?m)^JAVA_VERSION="1\.8\.')
}
if ($JdkPath -and -not (Test-ProjectJava8 $JdkPath)) { throw 'JdkPath must point to a JDK 8 installation.' }
$taskSelectedJdk = $JdkPath
if (-not $taskSelectedJdk -and (Test-ProjectJava8 $env:JAVA_HOME)) { $taskSelectedJdk = $env:JAVA_HOME }
if (-not $taskSelectedJdk) {
    $taskJdkRoot = Join-Path ([Environment]::GetFolderPath('UserProfile')) '.jdks'
    $taskSelectedJdk = Get-ChildItem -LiteralPath $taskJdkRoot -Directory -ErrorAction SilentlyContinue |
        Sort-Object Name -Descending | Where-Object { Test-ProjectJava8 $_.FullName } |
        Select-Object -First 1 -ExpandProperty FullName
}
if (-not $taskSelectedJdk) { throw 'Install JDK 8, then pass -JdkPath or set JAVA_HOME. This script does not change machine-wide Java settings.' }
$env:JAVA_HOME = $taskSelectedJdk
$taskJavaBin = Join-Path $taskSelectedJdk 'bin'
$env:Path = $taskJavaBin + ';' + $env:Path
Write-Host ('JDK 8 selected for this terminal: ' + $env:JAVA_HOME)

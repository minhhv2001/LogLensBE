param([ValidateRange(0,65535)][int]$Port = 0, [switch]$SkipBuild)
$ErrorActionPreference = 'Stop'
$taskProject = Split-Path $PSScriptRoot -Parent
. (Join-Path $PSScriptRoot 'Use-Java8.ps1')
$taskEnvFile = Join-Path $taskProject '.env'
$taskAllowed = @('SERVER_PORT','AI_MODE','OPENAI_MODEL','OPENAI_API_KEY','LOGLENS_INGEST_KEY','LOGLENS_DEV_KEY','FIREBASE_CREDENTIALS','ORACLE_JDBC_URL','ORACLE_USERNAME','ORACLE_PASSWORD')
if (Test-Path -LiteralPath $taskEnvFile) {
    foreach ($taskLine in Get-Content -LiteralPath $taskEnvFile) {
        $taskLine = $taskLine.Trim()
        if (-not $taskLine -or $taskLine.StartsWith('#')) { continue }
        $taskPair = $taskLine.Split(@('='), 2)
        if ($taskPair.Count -ne 2 -or $taskPair[0].Trim() -notin $taskAllowed) { throw 'Invalid .env entry; only documented app variables are accepted.' }
        $taskValue = $taskPair[1].Trim()
        if ($taskValue.Length -ge 2 -and (($taskValue.StartsWith('"') -and $taskValue.EndsWith('"')) -or ($taskValue.StartsWith("'") -and $taskValue.EndsWith("'")))) { $taskValue = $taskValue.Substring(1, $taskValue.Length - 2) }
        [Environment]::SetEnvironmentVariable($taskPair[0].Trim(), $taskValue, 'Process')
    }
}
Push-Location $taskProject
try {
    if (-not $SkipBuild) {
        & (Join-Path $taskProject 'mvnw.cmd') -B -ntp verify
        if ($LASTEXITCODE -ne 0) { throw 'Backend build/test failed.' }
    }
    $taskJar = Join-Path $taskProject 'target\loglensbe-1.0.0.jar'
    if (-not (Test-Path -LiteralPath $taskJar)) { throw 'Build JAR first or omit -SkipBuild.' }
    $taskOptions = @()
    if ($Port -gt 0) { $taskOptions += '--server.port=' + $Port }
    & (Join-Path $env:JAVA_HOME 'bin\java.exe') -jar $taskJar @taskOptions
    if ($LASTEXITCODE -ne 0) { throw 'Server exited with an error.' }
} finally { Pop-Location }

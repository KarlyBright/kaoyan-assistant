$ErrorActionPreference = 'Stop'

$backendDir = Split-Path -Parent $MyInvocation.MyCommand.Path
$repoRoot = Split-Path -Parent $backendDir
$bundledMaven = Join-Path $repoRoot '.tools\apache-maven-3.9.9\bin\mvn.cmd'

$mavenCommand = if (Test-Path $bundledMaven) {
    $bundledMaven
} else {
    'mvn'
}

$arguments = @('spring-boot:run')
if ($args.Count -gt 0) {
    $arguments += $args
}

Write-Host "Starting backend from $backendDir"
Write-Host "Using Maven: $mavenCommand"

Push-Location $backendDir
try {
    & $mavenCommand @arguments
} finally {
    Pop-Location
}

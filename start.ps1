$ErrorActionPreference = "Stop"

$projectRoot = Split-Path -Parent $MyInvocation.MyCommand.Path
Set-Location $projectRoot

$javaHome = "C:\Program Files\Java\jdk-26.0.1"
if (Test-Path $javaHome) {
    $env:JAVA_HOME = $javaHome
    $env:Path = "$env:JAVA_HOME\bin;$env:Path"
} elseif (-not $env:JAVA_HOME) {
    Write-Host "JAVA_HOME is not set and Java was not found at $javaHome" -ForegroundColor Red
    Write-Host "Install JDK or update JAVA_HOME path in start.ps1." -ForegroundColor Yellow
    exit 1
}

Write-Host "Checking Docker..." -ForegroundColor Cyan
docker info *> $null

$composeExecutable = "docker"
$composePrefixArgs = @("compose")
try {
    docker compose version *> $null
} catch {
    $legacyCompose = Get-Command docker-compose -ErrorAction SilentlyContinue
    if (-not $legacyCompose) {
        Write-Host "Neither 'docker compose' nor 'docker-compose' was found." -ForegroundColor Red
        exit 1
    }
    $composeExecutable = "docker-compose"
    $composePrefixArgs = @()
}

Write-Host "Starting PostgreSQL from docker-compose.yml..." -ForegroundColor Cyan
& $composeExecutable @composePrefixArgs up -d postgres

Write-Host "Waiting for PostgreSQL to become ready..." -ForegroundColor Cyan
$postgresReady = $false
for ($attempt = 1; $attempt -le 30; $attempt++) {
    docker exec fishing-knowledge-postgres pg_isready -U fishing -d fishing_knowledge *> $null
    if ($LASTEXITCODE -eq 0) {
        $postgresReady = $true
        break
    }
    Start-Sleep -Seconds 1
}

if (-not $postgresReady) {
    Write-Host "PostgreSQL did not start within 30 seconds. Check Docker Desktop." -ForegroundColor Red
    & $composeExecutable @composePrefixArgs ps
    exit 1
}

$serverConnection = Get-NetTCPConnection -LocalPort 8080 -State Listen -ErrorAction SilentlyContinue | Select-Object -First 1
if ($serverConnection) {
    $process = Get-Process -Id $serverConnection.OwningProcess -ErrorAction SilentlyContinue
    if ($process -and $process.ProcessName -eq "java") {
        Write-Host "Stopping old Java process on port 8080..." -ForegroundColor Yellow
        Stop-Process -Id $serverConnection.OwningProcess -Force
        Start-Sleep -Seconds 2
    } else {
        Write-Host "Port 8080 is occupied by a non-Java process. PID: $($serverConnection.OwningProcess)" -ForegroundColor Red
        Write-Host "Stop that process or change SERVER_PORT." -ForegroundColor Yellow
        exit 1
    }
}

Write-Host "Starting FishMind..." -ForegroundColor Green
Write-Host "After 'Started FishingKnowledgeApplication', open http://localhost:8080" -ForegroundColor Green
.\mvnw.cmd spring-boot:run

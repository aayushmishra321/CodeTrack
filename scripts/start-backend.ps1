# Starts the backend with the settings from ../.env. Run from anywhere:  powershell -File scripts\start-backend.ps1
$root = Split-Path -Parent $PSScriptRoot
$envFile = Join-Path $root ".env"
if (-not (Test-Path $envFile)) { throw ".env not found at $envFile (copy .env.example to .env and fill it in)" }
Get-Content $envFile | ForEach-Object { if ($_ -match '^\s*([^#=\s]+)\s*=\s*([^#]*?)\s*(#.*)?$') { Set-Item "env:$($matches[1])" $matches[2] } }
foreach ($k in "POSTGRES_PASSWORD", "JWT_SECRET") { if (-not (Get-Item "env:$k" -ErrorAction SilentlyContinue)) { throw "$k is missing in .env" } }
$port = if ($env:POSTGRES_PORT) { $env:POSTGRES_PORT } else { "5432" }
$env:DB_URL = "jdbc:postgresql://localhost:$port/codetrack?reWriteBatchedInserts=true"
$env:DB_PASSWORD = $env:POSTGRES_PASSWORD
$env:AUTH_COOKIE_SECURE = "false"
# absolute path: a relative ../.. path fails to bind in Spring on Windows
$env:DATASET_DIR = (Resolve-Path (Join-Path $root "..\leetcode-company-wise-problems")).Path.Replace("\", "/")
$jar = Join-Path $root "backend\target\codetrack-backend-0.1.0-SNAPSHOT.jar"
if (-not (Test-Path $jar)) { throw "Jar not found. Build it: cd backend; mvn -DskipTests package" }
Write-Host "Postgres port $port, execution enabled: $($env:EXECUTION_ENABLED), dataset: $($env:DATASET_DIR)"
$java = if (Test-Path "C:\Program Files\Java\jdk-23\bin\java.exe") { "C:\Program Files\Java\jdk-23\bin\java.exe" } else { "java" }
& $java -jar $jar

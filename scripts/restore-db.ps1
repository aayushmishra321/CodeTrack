# Restore a backup into a NEW database (codetrack_restore) for inspection; -Replace drops and recreates the live one.
# Usage: powershell -File scripts\restore-db.ps1 backups\codetrack-....dump [-Replace]
param([Parameter(Mandatory)][string]$File, [switch]$Replace)
$root = Split-Path -Parent $PSScriptRoot; Set-Location $root
Get-Content .env -ErrorAction SilentlyContinue | ForEach-Object { if ($_ -match '^\s*([^#=\s]+)\s*=\s*([^#]*?)\s*(#.*)?$') { Set-Item "env:$($matches[1])" $matches[2] } }
$db = if ($env:POSTGRES_DB) { $env:POSTGRES_DB } else { "codetrack" }; $u = if ($env:POSTGRES_USER) { $env:POSTGRES_USER } else { "codetrack" }
$target = "${db}_restore"
if ($Replace) { $a = Read-Host "This DROPS database '$db'. Stop the backend first. Type the database name to confirm"; if ($a -ne $db) { throw "aborted" }; $target = $db }
if (-not (Test-Path $File)) { throw "file not found: $File" }
docker compose cp $File postgres:/tmp/restore.dump ; if ($LASTEXITCODE) { throw "copy failed" }
docker compose exec -T postgres psql -U $u -d postgres -v ON_ERROR_STOP=1 -c "DROP DATABASE IF EXISTS `"$target`" WITH (FORCE)" -c "CREATE DATABASE `"$target`"" ; if ($LASTEXITCODE) { throw "could not create $target" }
docker compose exec -T postgres pg_restore -U $u -d $target --no-owner --exit-on-error /tmp/restore.dump ; if ($LASTEXITCODE) { throw "pg_restore failed" }
docker compose exec -T postgres rm -f /tmp/restore.dump | Out-Null
"restored into database '$target'"
docker compose exec -T postgres psql -U $u -d $target -tAc "select 'users', count(*) from users union all select 'problems', count(*) from problems union all select 'submissions', count(*) from submissions"

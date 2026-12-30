# Windows equivalent of backup-db.sh. Usage: powershell -File scripts\backup-db.ps1 [-Keep 14]
param([int]$Keep = 14)
$root = Split-Path -Parent $PSScriptRoot; Set-Location $root
Get-Content .env -ErrorAction SilentlyContinue | ForEach-Object { if ($_ -match '^\s*([^#=\s]+)\s*=\s*([^#]*?)\s*(#.*)?$') { Set-Item "env:$($matches[1])" $matches[2] } }
$db = if ($env:POSTGRES_DB) { $env:POSTGRES_DB } else { "codetrack" }; $u = if ($env:POSTGRES_USER) { $env:POSTGRES_USER } else { "codetrack" }
New-Item -ItemType Directory -Force backups | Out-Null
$name = "$db-$(Get-Date -Format yyyyMMdd-HHmmss).dump"
# dump inside the container and copy the file out: PowerShell 5.1 would corrupt a binary stream piped through stdout
docker compose exec -T postgres sh -c "pg_dump -U $u -d $db -Fc --no-owner -f /tmp/backup.dump" ; if ($LASTEXITCODE) { throw "pg_dump failed" }
docker compose cp postgres:/tmp/backup.dump "backups/$name" ; if ($LASTEXITCODE) { throw "copy failed" }
docker compose exec -T postgres rm -f /tmp/backup.dump | Out-Null
$f = Get-Item "backups/$name"; if ($f.Length -eq 0) { Remove-Item $f; throw "backup is empty" }
"wrote backups/$name ($([math]::Round($f.Length/1KB)) KB)"
Get-ChildItem "backups/$db-*.dump" | Sort-Object LastWriteTime -Descending | Select-Object -Skip $Keep | Remove-Item

param([string]$BaseUrl = 'http://localhost:3000')
$ErrorActionPreference = 'Stop'
Push-Location (Split-Path $PSScriptRoot -Parent)
$testId = -[int](Get-Random -Minimum 1000000 -Maximum 2000000000)
function Assert-True($condition, $message) { if (-not $condition) { throw $message } }
function Sql($service, $query) {
    $result = docker compose exec -T $service psql -U uch -d uch -v ON_ERROR_STOP=1 -tAc $query
    if ($LASTEXITCODE -ne 0) { throw "SQL failed on $service" }
    return ($result -join '').Trim()
}
function Catalog { Invoke-WebRequest "$BaseUrl/api/articulos" -Headers $headers -UseBasicParsing -TimeoutSec 12 }
function Wait-Primary {
    for ($attempt = 0; $attempt -lt 30; $attempt++) {
        try { $response = Catalog; if ($response.Headers['X-Catalog-Mode'] -eq 'primary') { return $response } } catch {}
        Start-Sleep -Seconds 1
    }
    throw 'Primary catalog did not recover'
}
try {
    $login = Invoke-RestMethod "$BaseUrl/auth/sesiones" -Method Post -ContentType 'application/json' -Body '{"email":"admin@uch.local","password":"admin123"}'
    $headers = @{ Authorization = 'Bearer ' + $login.token }
    $initial = Wait-Primary
    Assert-True ($initial.StatusCode -eq 200) 'Primary catalog failed'
    Sql postgres "INSERT INTO products(id,name,price,stock,version) VALUES ($testId,'Replica integration test',1,1,0)" | Out-Null
    $replicated = $false
    for ($attempt = 0; $attempt -lt 15; $attempt++) {
        if ((Sql postgres-replica "SELECT count(*) FROM products WHERE id=$testId") -eq '1') { $replicated = $true; break }
        Start-Sleep -Seconds 1
    }
    Assert-True $replicated 'New product was not replicated'
    Assert-True ((Sql postgres-replica 'SELECT pg_is_in_recovery()') -eq 't') 'Replica is not a standby'
    $ErrorActionPreference = 'Continue'
    $writeResult = docker compose exec -T postgres-replica psql -U uch -d uch -v ON_ERROR_STOP=1 -c 'UPDATE products SET stock=stock WHERE false' 2>&1
    $writeExitCode = $LASTEXITCODE
    $ErrorActionPreference = 'Stop'
    Assert-True ($writeExitCode -ne 0 -and ($writeResult -join '') -match 'read-only') 'Replica accepted a write'
    docker compose stop postgres
    Assert-True ($LASTEXITCODE -eq 0) 'Could not stop primary'
    $fallback = Catalog
    Assert-True ($fallback.StatusCode -eq 200 -and $fallback.Headers['X-Catalog-Mode'] -eq 'read-only') 'Fallback did not return read-only catalog'
    $fallbackProducts = $fallback.Content | ConvertFrom-Json
    Assert-True (@($fallbackProducts | Where-Object id -eq $testId).Count -eq 1) 'Replicated product missing during outage'
    $orderStatus = 0
    try {
        Invoke-WebRequest "$BaseUrl/api/pedidos" -Method Post -Headers (@{ Authorization=$headers.Authorization; 'Idempotency-Key'=[guid]::NewGuid().ToString() }) -ContentType 'application/json' -Body ('{"items":[{"productId":' + $testId + ',"quantity":1}]}') -UseBasicParsing | Out-Null
    } catch { $orderStatus = [int]$_.Exception.Response.StatusCode }
    Assert-True ($orderStatus -eq 503) 'Order was not rejected during primary outage'
    docker compose stop postgres-replica
    $bothDownStatus = 0
    try { Catalog | Out-Null } catch { $bothDownStatus = [int]$_.Exception.Response.StatusCode }
    Assert-True ($bothDownStatus -eq 503) 'Expected 503 with both databases down'
    docker compose start postgres postgres-replica
    $recovered = Wait-Primary
    Assert-True ($recovered.StatusCode -eq 200) 'Catalog did not return to primary'
    Write-Output 'PASS: replication, standby write rejection, read-only fallback, order rejection, both-down 503, primary recovery.'
} finally {
    docker compose start postgres postgres-replica
    for ($attempt = 0; $attempt -lt 15; $attempt++) {
        try { Sql postgres "DELETE FROM products WHERE id=$testId" | Out-Null; break } catch { Start-Sleep -Seconds 1 }
    }
    Pop-Location
}

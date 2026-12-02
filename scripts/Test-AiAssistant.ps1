param(
    [string]$BaseUrl = 'http://localhost:3000',
    [string]$Email = 'admin@uch.local',
    [string]$Password = 'admin123'
)
$ErrorActionPreference = 'Stop'
# Two real assistant requests, at most four provider calls. Never print JWTs or API keys.
$sessionBody = @{ email = $Email; password = $Password } | ConvertTo-Json
$sessionResult = Invoke-RestMethod -Method Post -Uri "$BaseUrl/auth/sesiones" -ContentType 'application/json' -Body $sessionBody
$authHeaders = @{ Authorization = "Bearer $($sessionResult.token)" }
$catalog = Invoke-RestMethod -Uri "$BaseUrl/api/articulos" -Headers $authHeaders
$question = @{ message = 'Mostrame productos disponibles por menos de $20.000'; history = @() } | ConvertTo-Json
$response = Invoke-WebRequest -UseBasicParsing -Method Post -Uri "$BaseUrl/api/ai/chat" -Headers $authHeaders -ContentType 'application/json; charset=utf-8' -Body ([Text.Encoding]::UTF8.GetBytes($question)) -TimeoutSec 70
$answer = $response.Content | ConvertFrom-Json
if (-not $response.Headers['X-Trace-Id']) { throw 'El Gateway no devolvió un Trace ID.' }
if (-not $answer.answer -or -not $answer.toolsUsed) { throw 'Respuesta incompleta del asistente.' }
if (@($answer.toolsUsed | Where-Object { $_ -in @('listarProductos', 'buscarProductos', 'consultarPrecio', 'consultarStock') }).Count -eq 0) { throw 'El modelo no consultó una herramienta comercial.' }
foreach ($product in $answer.products) {
    $actual = $catalog | Where-Object { $_.id -eq $product.id } | Select-Object -First 1
    if (-not $actual -or [decimal]$actual.price -ne [decimal]$product.price -or $actual.stock -ne $product.stock) {
        throw 'El producto no coincide con Business Service. Verificar que no hubo compras concurrentes y repetir.'
    }
    if ([decimal]$product.price -ge 20000 -or $product.stock -le 0) { throw 'No se respetaron los filtros solicitados.' }
}
if (@($catalog | Where-Object { [decimal]$_.price -lt 20000 -and $_.stock -gt 0 }).Count -gt 0 -and @($answer.products).Count -eq 0) {
    throw 'El catálogo tiene coincidencias pero el asistente no devolvió productos.'
}
Write-Output "Consulta comercial OK. Herramientas: $($answer.toolsUsed -join ', '). Trace ID: $($response.Headers['X-Trace-Id'])"
$helpBody = @{ message = '¿Cómo puedo comprar?'; history = @() } | ConvertTo-Json
$help = Invoke-RestMethod -Method Post -Uri "$BaseUrl/api/ai/chat" -Headers $authHeaders -ContentType 'application/json; charset=utf-8' -Body ([Text.Encoding]::UTF8.GetBytes($helpBody)) -TimeoutSec 70
if ($help.toolsUsed -notcontains 'ayudaTienda' -or $help.answer -notmatch 'Confirmar pedido') { throw 'No se obtuvo la ayuda verificada.' }
Write-Output 'Consulta general OK. Integración externa real verificada.'

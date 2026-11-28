# 并发验证：两个请求同时 resolve，应该只有一个成功（200），另一个 409。
#
# 兼容 PowerShell 5.1（不用 ForEach-Object -Parallel）。
# 用法：.\verify-ticket-concurrency.ps1

param(
    [string]$Base = "http://localhost:8080",
    [string]$Customer = "2"
)

$ErrorActionPreference = "Stop"
Add-Type -AssemblyName System.Net.Http

$customerHeaders = @{ "X-User-Id" = $Customer; "X-Role" = "CUSTOMER"; "X-Dept-Id" = "1" }

# 1. 建一张新单（clientToken 每次不同，避免命中幂等返回旧单）
$body = @{
    title       = "并发测试 $(Get-Date -Format 'HHmmss')"
    content     = "验证两个人同时点解决，只应该有一个成功"
    priority    = "P2"
    clientToken = [guid]::NewGuid().ToString()
} | ConvertTo-Json -Compress

$ticket = Invoke-RestMethod -Method Post -Uri "$Base/api/tickets" `
    -Headers $customerHeaders -ContentType "application/json" -Body $body
$no = $ticket.ticketNo

# ★ 自动分配可能落到任意一个在线客服，接单人必须取响应里的 assigneeId
$Agent = [string]$ticket.assigneeId
$agentHeaders = @{ "X-User-Id" = $Agent; "X-Role" = "AGENT"; "X-Dept-Id" = "1" }
Write-Host "建单：$no  状态=$($ticket.status)  处理人=$Agent" -ForegroundColor Cyan

if (-not $Agent -or $Agent -eq "") {
    Write-Host "没有可用客服，工单留在 NEW，无法测试并发 resolve" -ForegroundColor Red
    exit 1
}

# 2. 客服接单，进入 PROCESSING
Invoke-RestMethod -Method Post -Uri "$Base/api/tickets/$no/accept" -Headers $agentHeaders | Out-Null
Write-Host "接单完成，状态进入 PROCESSING" -ForegroundColor Cyan

# 3. 同时发两个 resolve（两个 HttpClient = 两条连接，避免被串行化）
$json = '{"resolution":"并发测试：两个人同时点解决，只应该有一个成功"}'

function Send-Resolve {
    $client = New-Object System.Net.Http.HttpClient
    $req = New-Object System.Net.Http.HttpRequestMessage ([System.Net.Http.HttpMethod]::Post), "$Base/api/tickets/$no/resolve"
    $req.Headers.Add("X-User-Id", $Agent)
    $req.Headers.Add("X-Role", "AGENT")
    $req.Headers.Add("X-Dept-Id", "1")
    $req.Content = New-Object System.Net.Http.StringContent ($json), ([System.Text.Encoding]::UTF8), "application/json"
    return $client.SendAsync($req)
}

$t1 = Send-Resolve
$t2 = Send-Resolve
[System.Threading.Tasks.Task]::WaitAll(@($t1, $t2))

$s1 = [int]$t1.Result.StatusCode
$s2 = [int]$t2.Result.StatusCode
Write-Host "请求 1 -> $s1" -ForegroundColor Yellow
Write-Host "请求 2 -> $s2" -ForegroundColor Yellow

if (($s1 -eq 200 -and $s2 -eq 409) -or ($s1 -eq 409 -and $s2 -eq 200)) {
    Write-Host "PASS：只有一个请求改动了状态，另一个拿到 409" -ForegroundColor Green
} else {
    Write-Host "FAIL：预期 200 + 409，实际 $s1 + $s2" -ForegroundColor Red
}

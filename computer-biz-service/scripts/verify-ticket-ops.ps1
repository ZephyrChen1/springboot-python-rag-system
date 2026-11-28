# 运营接口验证：列表 / 事件时间线 / 统计
# 用法：.\verify-ticket-ops.ps1 [-Base http://localhost:8080]

param(
    [string]$Base = "http://localhost:8080"
)

$ErrorActionPreference = "Stop"

$customer = @{ "X-User-Id" = "2"; "X-Role" = "CUSTOMER"; "X-Dept-Id" = "1" }
$agent    = @{ "X-User-Id" = "4"; "X-Role" = "AGENT";    "X-Dept-Id" = "1" }
$admin    = @{ "X-User-Id" = "1"; "X-Role" = "ADMIN";    "X-Dept-Id" = "1" }

function Show-Table($title, $rows, $props) {
    Write-Host "`n== $title ==" -ForegroundColor Cyan
    # 用 Out-String 把格式化结果变成字符串，避免和 Write-Host 抢管道（PS 5.1 会报 out-lineoutput 冲突）
    $text = ($rows | Select-Object $props | Format-Table -AutoSize | Out-String)
    Write-Host $text
}

Write-Host "== 1. 客户 2 的工单列表 ==" -ForegroundColor Cyan
$mine = Invoke-RestMethod -Uri "$Base/api/tickets?page=1&size=5" -Headers $customer
Write-Host "total=$($mine.total)  本页=$($mine.items.Count)"
Show-Table "客户 2" $mine.items @("ticketNo", "status", "priority", "assigneeId")

Write-Host "`n== 2. 客服 4 的列表（只应看到分配给自己的） ==" -ForegroundColor Cyan
$agentList = Invoke-RestMethod -Uri "$Base/api/tickets?page=1&size=5" -Headers $agent
Write-Host "total=$($agentList.total)"
Show-Table "客服 4" $agentList.items @("ticketNo", "status", "assigneeId")

Write-Host "`n== 3. 客服 4 看不到别人名下的单 ==" -ForegroundColor Cyan
$others = $mine.items | Where-Object { $_.assigneeId -ne 4 }
if ($others) {
    $no = $others[0].ticketNo
    try {
        Invoke-RestMethod -Uri "$Base/api/tickets/$no" -Headers $agent | Out-Null
        Write-Host "FAIL：$no 不属于客服 4，却查到了" -ForegroundColor Red
    } catch {
        Write-Host "PASS：$no 返回 $($_.Exception.Response.StatusCode.value__)（应为 404）" -ForegroundColor Green
    }
}

if ($agentList.items.Count -gt 0) {
    $no = $agentList.items[0].ticketNo
    Write-Host "`n== 4. $no 的事件时间线 ==" -ForegroundColor Cyan
    $events = Invoke-RestMethod -Uri "$Base/api/tickets/$no/events" -Headers $agent
    Show-Table "事件" $events @("action", "fromStatus", "toStatus", "operatorRole", "createdAt")
}

Write-Host "`n== 5. 运营概览（管理员） ==" -ForegroundColor Cyan
$stats = Invoke-RestMethod -Uri "$Base/api/stats/overview" -Headers $admin
$stats | Format-List | Out-String | Write-Host

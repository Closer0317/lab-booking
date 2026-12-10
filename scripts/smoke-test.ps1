$ErrorActionPreference = "Stop"
$base = "http://127.0.0.1:8081"
$tmp = Join-Path $PSScriptRoot "tmp"
New-Item -ItemType Directory -Force -Path $tmp | Out-Null
$utf8NoBom = New-Object System.Text.UTF8Encoding $false
$utf8Bom = New-Object System.Text.UTF8Encoding $true

$script:pass = 0
$script:fail = 0
$script:failNames = @()

function Check($name, $cond, $extra) {
  if ($cond) { $script:pass++; Write-Host ("  PASS  " + $name) -ForegroundColor Green }
  else {
    $script:fail++; $script:failNames += $name
    Write-Host ("  FAIL  " + $name + $(if ($extra) { "  >> " + $extra } else { "" })) -ForegroundColor Red
  }
}

function Call($method, $path, $bodyJson, $token) {
  $out = Join-Path $tmp "resp.json"
  if (Test-Path $out) { Remove-Item $out -Force }
  $a = @("-s", "-o", $out, "-w", "%{http_code}", "-X", $method, ($base + $path))
  if ($token) { $a += @("-H", "Authorization: Bearer $token") }
  if ($bodyJson) {
    $bp = Join-Path $tmp "req.json"
    [IO.File]::WriteAllText($bp, $bodyJson, $utf8NoBom)
    $a += @("-H", "Content-Type: application/json; charset=utf-8", "--data-binary", "@$bp")
  }
  $code = & curl.exe @a
  $text = ""
  if (Test-Path $out) { $text = [IO.File]::ReadAllText($out, [Text.Encoding]::UTF8) }
  $obj = $null
  if ($text) { try { $obj = $text | ConvertFrom-Json } catch { $obj = $null } }
  return @{ status = [int]$code; text = $text; json = $obj }
}

function Login($u, $p) {
  $b = "{""username"":""$u"",""password"":""$p""}"
  $r = Call "POST" "/api/auth/login" $b $null
  if ($r.status -eq 200) { return $r.json.data }
  return $null
}

function Iso($d) { return $d.ToString("yyyy-MM-ddTHH:mm:ss") }

$tomorrow = (Get-Date).Date.AddDays(1)
$d1 = $tomorrow.ToString("yyyy-MM-dd")
$d20 = (Get-Date).Date.AddDays(20).ToString("yyyy-MM-dd")
$yesterday = (Get-Date).Date.AddDays(-1).ToString("yyyy-MM-dd")

Write-Host "`n=== 1. 认证 ===" -ForegroundColor Cyan
$alice = Login "alice" "123456"
$bob = Login "bob" "123456"
$admin = Login "admin" "admin123"
Check "alice 登录拿到 token" ($null -ne $alice.token)
Check "alice 角色 STUDENT" ($alice.role -eq "STUDENT") $alice.role
Check "alice 初始信用分 100" ($alice.creditScore -eq 100) $alice.creditScore
Check "admin 角色 ADMIN" ($admin.role -eq "ADMIN") $admin.role

$bad = Call "POST" "/api/auth/login" '{"username":"alice","password":"wrong"}' $null
Check "错误密码 401" ($bad.status -eq 401) $bad.status
$noTok = Call "GET" "/api/equipments" $null $null
Check "无 token 401" ($noTok.status -eq 401) $noTok.status
$me = Call "GET" "/api/auth/me" $null $alice.token
Check "me 返回 200" ($me.status -eq 200)
Check "me 是 alice" ($me.json.data.username -eq "alice") $me.json.data.username

Write-Host "`n=== 1.5 清场（用管理员取消所有进行中的预约，避免上一次跑的数据干扰）===" -ForegroundColor Cyan
$canceled = 0
foreach ($u in @($alice, $bob)) {
  $mineAll = Call "GET" "/api/bookings/my?page=1&size=100" $null $u.token
  foreach ($x in $mineAll.json.data.items) {
    if ($x.status -eq "PENDING" -or $x.status -eq "APPROVED") {
      $cr0 = Call "POST" "/api/bookings/$($x.id)/cancel" $null $admin.token
      if ($cr0.status -eq 200) { $canceled++ }
    } elseif ($x.status -eq "CHECKED_IN") {
      $cr0 = Call "POST" "/api/bookings/$($x.id)/complete" $null $u.token
      if ($cr0.status -eq 200) { $canceled++ }
    }
  }
}
foreach ($e in (Call "GET" "/api/equipments" $null $alice.token).json.data) {
  if ($e.status -eq "FROZEN") { Call "POST" "/api/admin/equipments/$($e.id)/status" '{"status":"AVAILABLE"}' $admin.token | Out-Null }
}
Write-Host ("  清理了 " + $canceled + " 条进行中预约")
Write-Host "`n=== 2. 设备 ===" -ForegroundColor Cyan
$eqs = Call "GET" "/api/equipments" $null $alice.token
Check "设备列表 200" ($eqs.status -eq 200)
$list = $eqs.json.data
Check "种子 5 台设备" ($list.Count -eq 5) $list.Count
$mx = $list | Where-Object { $_.code -eq "MX-1001" }
$up = $list | Where-Object { $_.code -eq "UP-300" }
$ds = $list | Where-Object { $_.code -eq "DS-2012" }
Check "MX-1001 需要审批" ($mx.requiresApproval -eq $true)
Check "UP-300 不需要审批" ($up.requiresApproval -eq $false)
Check "状态文案 可预约" ($mx.statusText -eq "可预约") $mx.statusText
$kw = Call "GET" "/api/equipments?keyword=%E6%98%BE%E5%BE%AE%E9%95%9C" $null $alice.token
Check "关键字搜「显微镜」命中 1" ($kw.json.data.Count -eq 1) $kw.json.data.Count

Write-Host "`n=== 3. 排期视图 ===" -ForegroundColor Cyan
$sch = Call "GET" "/api/bookings/schedule?equipmentId=$($mx.id)&date=$d1" $null $alice.token
Check "排期 200" ($sch.status -eq 200)
Check "一天 28 格" ($sch.json.data.slots.Count -eq 28) $sch.json.data.slots.Count
$free0 = @($sch.json.data.slots | Where-Object { $_.state -eq "FREE" }).Count
Check "初始 28 格全空闲" ($free0 -eq 28) $free0
Check "首格 08:00" ($sch.json.data.slots[0].start.EndsWith("T08:00:00")) $sch.json.data.slots[0].start

Write-Host "`n=== 4. 需审批设备：提交 -> 待审批 ===" -ForegroundColor Cyan
$b1 = "{""equipmentId"":$($mx.id),""start"":""${d1}T09:00:00"",""end"":""${d1}T10:00:00"",""purpose"":""细胞荧光成像""}"
$r = Call "POST" "/api/bookings" $b1 $alice.token
Check "提交预约 200" ($r.status -eq 200) $r.text
$bk1 = $r.json.data
Check "需审批设备 -> PENDING" ($bk1.status -eq "PENDING") $bk1.status
Check "中文 statusText 待审批" ($bk1.statusText -eq "待审批") $bk1.statusText
Check "中文用途原样回显" ($bk1.purpose -eq "细胞荧光成像") $bk1.purpose
Check "开始时间 09:00" ($bk1.startTime.EndsWith("T09:00:00")) $bk1.startTime

$sch2 = Call "GET" "/api/bookings/schedule?equipmentId=$($mx.id)&date=$d1" $null $bob.token
$occ = @($sch2.json.data.slots | Where-Object { $_.state -ne "FREE" }).Count
Check "bob 视角看到 2 格被占" ($occ -eq 2) $occ
$cell9 = $sch2.json.data.slots | Where-Object { $_.start.EndsWith("T09:00:00") }
Check "bob 视角 09:00 是 PENDING_OTHER" ($cell9.state -eq "PENDING_OTHER") $cell9.state

$mine = Call "GET" "/api/bookings/schedule?equipmentId=$($mx.id)&date=$d1" $null $alice.token
$cell9m = $mine.json.data.slots | Where-Object { $_.start.EndsWith("T09:00:00") }
Check "alice 视角 09:00 是 MINE" ($cell9m.state -eq "MINE") $cell9m.state

Write-Host "`n=== 5. 冲突检测 ===" -ForegroundColor Cyan
$dup = "{""equipmentId"":$($mx.id),""start"":""${d1}T09:30:00"",""end"":""${d1}T10:30:00"",""purpose"":""抢同一台""}"
$r = Call "POST" "/api/bookings" $dup $bob.token
Check "别人抢同时段 409" ($r.status -eq 409) $r.status
Check "冲突提示含「抢走/占用」" ($r.json.message -match "抢走|占用|刚被别人") $r.json.message

$self = "{""equipmentId"":$($mx.id),""start"":""${d1}T09:00:00"",""end"":""${d1}T10:00:00"",""purpose"":""自己重复""}"
$r = Call "POST" "/api/bookings" $self $alice.token
Check "自己重复占同时段 409" ($r.status -eq 409) $r.status

$other = "{""equipmentId"":$($up.id),""start"":""${d1}T09:00:00"",""end"":""${d1}T10:00:00"",""purpose"":""换一台设备""}"
$r = Call "POST" "/api/bookings" $other $alice.token
Check "同一时间只能占一台 409" ($r.status -eq 409) $r.status
Check "提示「同一时间只能占一台」" ($r.json.message -match "同一时间") $r.json.message

Write-Host "`n=== 6. 免审批设备：直接通过 ===" -ForegroundColor Cyan
$b2 = "{""equipmentId"":$($up.id),""start"":""${d1}T09:00:00"",""end"":""${d1}T10:00:00"",""purpose"":""打印外壳""}"
$r = Call "POST" "/api/bookings" $b2 $bob.token
Check "bob 约免审批设备 200" ($r.status -eq 200) $r.text
$bk2 = $r.json.data
Check "免审批 -> APPROVED" ($bk2.status -eq "APPROVED") $bk2.status

Write-Host "`n=== 7. 签到规则 ===" -ForegroundColor Cyan
$r = Call "POST" "/api/bookings/$($bk2.id)/check-in" $null $bob.token
Check "未到开始时间签到 400" ($r.status -eq 400) $r.status
Check "提示还没到时间" ($r.json.message -match "还没到") $r.json.message

$r = Call "POST" "/api/bookings/$($bk1.id)/check-in" $null $alice.token
Check "PENDING 不能签到 409" ($r.status -eq 409) $r.status

Write-Host "`n=== 8. 取消释放格 ===" -ForegroundColor Cyan
$r = Call "POST" "/api/bookings/$($bk2.id)/cancel" $null $bob.token
Check "bob 取消 200" ($r.status -eq 200) $r.text
$sch3 = Call "GET" "/api/bookings/schedule?equipmentId=$($up.id)&date=$d1" $null $bob.token
$occUp = @($sch3.json.data.slots | Where-Object { $_.state -ne "FREE" }).Count
Check "取消后 UP-300 格全释放" ($occUp -eq 0) $occUp

Write-Host "`n=== 9. 管理员审批 ===" -ForegroundColor Cyan
$pend = Call "GET" "/api/admin/bookings/pending?page=1&size=20" $null $admin.token
Check "待审批列表 200" ($pend.status -eq 200)
Write-Host ("  [diag] bk1id=" + $bk1.id + " total=" + $pend.json.data.total + " items=" + $pend.text)
Check "待审批含 alice 那条" (@($pend.json.data.items | Where-Object { $_.id -eq $bk1.id }).Count -eq 1)

$r = Call "POST" "/api/admin/bookings/$($bk1.id)/approve" $null $admin.token
Check "审批通过 200" ($r.status -eq 200) $r.text
$chk = Call "GET" "/api/bookings/my?page=1&size=50" $null $alice.token
$st1 = ($chk.json.data.items | Where-Object { $_.id -eq $bk1.id }).status
Check "通过后 APPROVED" ($st1 -eq "APPROVED") $st1

$r = Call "POST" "/api/admin/bookings/$($bk1.id)/approve" $null $admin.token
Check "重复审批 409" ($r.status -eq 409) $r.status

$r = Call "POST" "/api/admin/bookings/$($bk1.id)/approve" $null $alice.token
Check "学生调管理员接口 403" ($r.status -eq 403) $r.status

Write-Host "`n=== 10. 越权与状态机 ===" -ForegroundColor Cyan
$r = Call "POST" "/api/bookings/$($bk1.id)/cancel" $null $bob.token
Check "bob 取消 alice 的预约 403/404" ($r.status -eq 403 -or $r.status -eq 404) $r.status

$r = Call "POST" "/api/bookings/$($bk1.id)/complete" $null $alice.token
Check "未签到直接完成 409" ($r.status -eq 409) $r.status

Write-Host "`n=== 11. 参数校验（7 种非法请求）===" -ForegroundColor Cyan
$cases = @(
  @{ n = "结束早于开始"; b = "{""equipmentId"":$($ds.id),""start"":""${d1}T11:00:00"",""end"":""${d1}T10:00:00"",""purpose"":""a""}" },
  @{ n = "未按 30 分钟对齐"; b = "{""equipmentId"":$($ds.id),""start"":""${d1}T11:10:00"",""end"":""${d1}T12:00:00"",""purpose"":""a""}" },
  @{ n = "早于开放时间"; b = "{""equipmentId"":$($ds.id),""start"":""${d1}T07:00:00"",""end"":""${d1}T08:00:00"",""purpose"":""a""}" },
  @{ n = "超过关门时间"; b = "{""equipmentId"":$($ds.id),""start"":""${d1}T21:30:00"",""end"":""${d1}T22:30:00"",""purpose"":""a""}" },
  @{ n = "超过 4 小时"; b = "{""equipmentId"":$($ds.id),""start"":""${d1}T11:00:00"",""end"":""${d1}T15:30:00"",""purpose"":""a""}" },
  @{ n = "早于当前时间"; b = "{""equipmentId"":$($ds.id),""start"":""${yesterday}T09:00:00"",""end"":""${yesterday}T10:00:00"",""purpose"":""a""}" },
  @{ n = "超过 14 天"; b = "{""equipmentId"":$($ds.id),""start"":""${d20}T09:00:00"",""end"":""${d20}T10:00:00"",""purpose"":""a""}" }
)
foreach ($c in $cases) {
  $r = Call "POST" "/api/bookings" $c.b $alice.token
  Check ("非法请求被拒 -> " + $c.n) ($r.status -eq 400 -or $r.status -eq 409) $r.status
}
$r = Call "POST" "/api/bookings" "{""equipmentId"":$($ds.id),""start"":""${d1}T09:00:00"",""end"":""${d1}T10:00:00"",""purpose"":""""}" $alice.token
Check "空用途 400" ($r.status -eq 400) $r.status

Write-Host "`n=== 12. 设备维护 ===" -ForegroundColor Cyan
$r = Call "POST" "/api/admin/equipments/$($ds.id)/status" '{"status":"FROZEN"}' $admin.token
Check "冻结设备 200" ($r.status -eq 200) $r.text
$r = Call "POST" "/api/bookings" "{""equipmentId"":$($ds.id),""start"":""${d1}T14:00:00"",""end"":""${d1}T15:00:00"",""purpose"":""维护中""}" $alice.token
Check "维护中不可约 409" ($r.status -eq 409) $r.status
$r = Call "POST" "/api/admin/equipments/$($ds.id)/status" '{"status":"AVAILABLE"}' $admin.token
Check "恢复可预约 200" ($r.status -eq 200)

Write-Host "`n=== 13. 并发抢同一时段 ===" -ForegroundColor Cyan
$bodyA = "{""equipmentId"":$($ds.id),""start"":""${d1}T16:00:00"",""end"":""${d1}T17:00:00"",""purpose"":""并发 A""}"
$bodyB = "{""equipmentId"":$($ds.id),""start"":""${d1}T16:00:00"",""end"":""${d1}T17:00:00"",""purpose"":""并发 B""}"
$fileA = Join-Path $tmp "a.json"; $fileB = Join-Path $tmp "b.json"
[IO.File]::WriteAllText($fileA, $bodyA, $utf8NoBom)
[IO.File]::WriteAllText($fileB, $bodyB, $utf8NoBom)

Add-Type -Path (Join-Path $PSScriptRoot "Par.cs")
$codes = [Par]::PostBoth("http://127.0.0.1:8081/api/bookings", $bodyA, $bodyB, $alice.token)
$c1 = $codes[0]
$c2 = $codes[1]
$okCount = @($c1, $c2) | Where-Object { $_ -eq 200 } | Measure-Object | Select-Object -ExpandProperty Count
$conflictCount = @($c1, $c2) | Where-Object { $_ -eq 409 } | Measure-Object | Select-Object -ExpandProperty Count
Check "并发两请求只有一个成功" ($okCount -eq 1) "codes=$c1,$c2"
Check "另一个拿到 409" ($conflictCount -eq 1) "codes=$c1,$c2"
Write-Host ("  [diag] 并发状态码 " + $c1 + " / " + $c2)

Write-Host "`n=== 14. 统计与信用分 ===" -ForegroundColor Cyan
$st = Call "GET" "/api/stats" $null $alice.token
Check "统计 200" ($st.status -eq 200)
Check "设备数 5" ($st.json.data.equipmentCount -eq 5) $st.json.data.equipmentCount
Check "本周容量 = 5*28*7" ($st.json.data.weekCapacitySlots -eq 980) $st.json.data.weekCapacitySlots
Check "使用率是数字" ($st.json.data.utilizationPercent -ge 0 -and $st.json.data.utilizationPercent -le 100) $st.json.data.utilizationPercent

$cr = Call "GET" "/api/credits/me" $null $alice.token
Check "信用分 200" ($cr.status -eq 200)
Check "可预约" ($cr.json.data.canBook -eq $true) $cr.json.data.canBook
Check "信用分 100" ($cr.json.data.creditScore -eq 100) $cr.json.data.creditScore

Write-Host "`n=== 15. 我的预约列表与清理 ===" -ForegroundColor Cyan
$my = Call "GET" "/api/bookings/my?page=1&size=20" $null $alice.token
Check "我的预约 200" ($my.status -eq 200)
Check "total >= 1" ($my.json.data.total -ge 1) $my.json.data.total
$r = Call "GET" "/api/bookings/my?status=PENDING&page=1&size=20" $null $alice.token
Check "按状态过滤 200" ($r.status -eq 200)
$r = Call "GET" "/api/bookings/my?status=NOT_A_STATUS" $null $alice.token
Check "非法状态 400" ($r.status -eq 400) $r.status

$all = $my.json.data.items
foreach ($x in $all) {
  if ($x.status -eq "APPROVED" -or $x.status -eq "PENDING" -or $x.status -eq "CHECKED_IN") {
    Call "POST" "/api/bookings/$($x.id)/cancel" $null $alice.token | Out-Null
  }
}
$my2 = Call "GET" "/api/bookings/my?page=1&size=20" $null $alice.token
$live = @($my2.json.data.items | Where-Object { $_.status -eq "APPROVED" -or $_.status -eq "PENDING" -or $_.status -eq "CHECKED_IN" }).Count
Check "清理后无进行中预约" ($live -eq 0) $live

$schEnd = Call "GET" "/api/bookings/schedule?equipmentId=$($ds.id)&date=$d1" $null $alice.token
$occEnd = @($schEnd.json.data.slots | Where-Object { $_.state -ne "FREE" }).Count
Check "DS-2012 格位已全部释放" ($occEnd -eq 0) $occEnd

Write-Host "`n=== 结果 ===" -ForegroundColor Cyan
Write-Host ("PASS=" + $script:pass + "  FAIL=" + $script:fail) -ForegroundColor $(if ($script:fail -eq 0) { "Green" } else { "Red" })
if ($script:fail -gt 0) {
  Write-Host "失败项：" -ForegroundColor Red
  $script:failNames | ForEach-Object { Write-Host ("  - " + $_) -ForegroundColor Red }
  exit 1
}
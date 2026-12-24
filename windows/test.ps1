# Санҷиши «ёвар» дар Windows-и ҳақиқӣ: чопи хом ба ду принтер, сурат тавассути драйвер, тарозу (хатоҳо), якто будан, браузер
param([string]$Exe = "build\AtlasKassa.exe")
$ErrorActionPreference = "Stop"; $bad = 0
function Ok($c, $m, $x) { if ($c) { Write-Host "ok   $m" } else { Write-Host "FAIL $m  $x"; $script:bad++ } }
$H = @{ Origin = "https://atlas-kassa.vercel.app" }; $U = "http://127.0.0.1:47611"
function Call($m, $p, $b) { try { $r = Invoke-WebRequest "$U$p" -Method $m -Headers $H -Body $b -ContentType "application/octet-stream" -TimeoutSec 20; return @{ s = [int]$r.StatusCode; b = $r.Content } } catch { $e = $_; return @{ s = [int]$e.Exception.Response.StatusCode; b = "$($e.ErrorDetails.Message)" } } }
New-Item -ItemType Directory -Force C:\prn | Out-Null
foreach ($n in "Receipt POS-58", "Label XP-360B") { $f = "C:\prn\" + $n.Split(" ")[0] + ".bin"; New-Item -ItemType File -Force $f | Out-Null; try { Add-PrinterDriver -Name "Generic / Text Only" -ErrorAction SilentlyContinue } catch {}; Add-PrinterPort -Name $f; Add-Printer -Name $n -DriverName "Generic / Text Only" -PortName $f }
$p1 = Start-Process $Exe -ArgumentList "--bridge" -PassThru; Start-Sleep 3
$i = Call GET "/v1/info"; Write-Host $i.b; $j = $i.b | ConvertFrom-Json
Ok ($i.s -eq 200 -and $j.ver -eq "2.0") "info"; Ok (($j.printers | Where-Object { $_.name -eq "Receipt POS-58" }).port -like "*Receipt.bin") "printer list"
$p2 = Start-Process $Exe -ArgumentList "--bridge" -PassThru; Start-Sleep 2; Ok ($p2.HasExited -and -not $p1.HasExited) "one helper only"
[byte[]]$d = [byte[]](27, 64) + [Text.Encoding]::ASCII.GetBytes("ATLAS 12.50") + [byte[]](10, 29, 86, 66, 0, 27, 112, 0, 25, 250, 0, 255, 128)
$r = Call POST "/v1/raw?printer=Receipt%20POS-58" $d; Ok ($r.s -eq 200) "raw receipt" $r.b
[byte[]]$t = [Text.Encoding]::ASCII.GetBytes("SIZE 40 mm,30 mm`r`nCLS`r`nPRINT 1,1`r`n"); $r = Call POST "/v1/raw?printer=Label%20XP-360B" $t; Ok ($r.s -eq 200) "raw label" $r.b
Start-Sleep 5
$a = [IO.File]::ReadAllBytes("C:\prn\Receipt.bin"); Ok ([Convert]::ToBase64String($a) -eq [Convert]::ToBase64String($d)) "receipt bytes identical" ("got " + $a.Length + " " + [BitConverter]::ToString($a))
$a = [IO.File]::ReadAllBytes("C:\prn\Label.bin"); Ok ([Convert]::ToBase64String($a) -eq [Convert]::ToBase64String($t)) "label bytes identical" ("got " + $a.Length)
$r = Call POST "/v1/raw?printer=Nope" $t; Ok ($r.s -eq 400 -and $r.b -like "*NO_PRINTER*") "missing printer" $r.b
$r = Call POST "/v1/serial/open?port=COM99&baud=9600" ([byte[]]@()); Ok ($r.b -like "*NO_PORT*") "missing COM" $r.b
$r = Call GET "/v1/status?printer=Receipt%20POS-58"; Ok (($r.b | ConvertFrom-Json).jobs -eq 0) "queue empty" $r.b
$r = Call POST "/v1/purge?printer=Receipt%20POS-58" ([byte[]]@()); Ok ($r.s -eq 200) "purge" $r.b
try { Invoke-WebRequest "$U/v1/info" -TimeoutSec 5 | Out-Null; Ok $false "no origin" } catch { Ok ([int]$_.Exception.Response.StatusCode -eq 403) "no origin -> 403" }
# сурат тавассути драйвер (PDF)
Add-Type -AssemblyName System.Drawing; $bm = New-Object Drawing.Bitmap 320, 240; $g = [Drawing.Graphics]::FromImage($bm); $g.Clear([Drawing.Color]::White); $g.FillRectangle([Drawing.Brushes]::Black, 40, 40, 160, 80); $g.Dispose(); $ms = New-Object IO.MemoryStream; $bm.Save($ms, [Drawing.Imaging.ImageFormat]::Png)
$pdf = Get-PrinterDriver | Where-Object Name -like "Microsoft Print*PDF*" | Select-Object -First 1
if ($pdf) {
  New-Item -ItemType File -Force C:\prn\img.pdf | Out-Null; Add-PrinterPort -Name C:\prn\img.pdf; Add-Printer -Name "PdfTest" -DriverName $pdf.Name -PortName C:\prn\img.pdf
  $r = Call POST "/v1/image?printer=PdfTest&pw=148&ph=210&w=40&h=30&copies=2" $ms.ToArray(); Ok ($r.s -eq 200) "driver image" $r.b; Start-Sleep 6
  $tx = [Text.Encoding]::ASCII.GetString([IO.File]::ReadAllBytes("C:\prn\img.pdf")); $box = [regex]::Matches($tx, "/MediaBox\s*\[[^\]]*\]") | ForEach-Object Value; Write-Host "pdf" $tx.Length ($box -join " "); Ok ($tx.Length -gt 500 -and @($box).Count -eq 2) "driver image printed, 2 copies" $tx.Length; Ok ("$box" -match "\b(419|420)(\.\d+)? 59[56]") "paper size from the request (A5)" "$box"
} else { Write-Host "skip driver image (no PDF driver)" }
# Edge бо ҳамон парчамҳо: сайт бояд ёварро бе пурсиш ёбад
node windows/test-edge.mjs; if ($LASTEXITCODE -ne 0) { $bad++ }
Stop-Process -Id $p1.Id -Force
if ($bad) { Write-Host "$bad FAILED"; exit 1 } else { Write-Host "ALL OK" }

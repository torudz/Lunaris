param(
    [string]$Path,
    [int]$IconId = 0,
    [int]$SourceZoom = 0,
    [int]$BaseSize = 0
)

Add-Type -AssemblyName System.Drawing

if (-not $Path) {
    $Path = Read-Host "Nhap duong dan file PNG hoac thu muc (vd: C:\Users\PC\Pictures\x2)"
}
$Path = $Path.Trim('"').Trim("'")
if (-not (Test-Path $Path)) {
    Write-Host "Khong tim thay: $Path" -ForegroundColor Red
    exit 1
}

# Tự nhận biết zoom gốc từ tên thư mục (x1..x4)
if ($SourceZoom -le 0) {
    if ($Path -match '(^|[\\/])x([1-4])([\\/]|$)') {
        $SourceZoom = [int]$matches[2]
        Write-Host "Tu nhan dien nguon: x$SourceZoom" -ForegroundColor Cyan
    } elseif ($BaseSize -le 0) {
        $BaseSize = 24
    }
}

$rootDir = Split-Path -Parent $PSScriptRoot
$isDir = (Get-Item $Path).PSIsContainer
$files = if ($isDir) { Get-ChildItem -Path $Path -Filter "*.png" -File } else { @(Get-Item $Path) }

foreach ($f in $files) {
    $id = if (-not $isDir -and $IconId -gt 0) {
        $IconId
    } elseif ($f.BaseName -match '^\d+$') {
        [int]$f.BaseName
    } else {
        [int](Read-Host "Nhap icon_id cho $($f.Name)")
    }

    $src = [System.Drawing.Image]::FromFile($f.FullName)
    $mem = New-Object System.Drawing.Bitmap($src)
    $src.Dispose()

    if ($BaseSize -gt 0) {
        $scale = [double]$BaseSize / [Math]::Max($mem.Width, $mem.Height)
        $baseW = [Math]::Max(1, [int][Math]::Round($mem.Width * $scale))
        $baseH = [Math]::Max(1, [int][Math]::Round($mem.Height * $scale))
    } else {
        $baseW = [Math]::Max(1, [int][Math]::Round($mem.Width / $SourceZoom))
        $baseH = [Math]::Max(1, [int][Math]::Round($mem.Height / $SourceZoom))
    }

    foreach ($z in @(@("x1", 1), @("x2", 2), @("x3", 3), @("x4", 4))) {
        $name = $z[0]; $mult = $z[1]
        $w = $baseW * $mult; $h = $baseH * $mult
        $dir = Join-Path $rootDir "data\icon\$name"
        New-Item -ItemType Directory -Force -Path $dir | Out-Null
        $outPath = Join-Path $dir "$id.png"

        if ($SourceZoom -eq $mult -and $BaseSize -le 0) {
            Copy-Item $f.FullName $outPath -Force
        } else {
            $dst = New-Object System.Drawing.Bitmap($w, $h, [System.Drawing.Imaging.PixelFormat]::Format32bppArgb)
            $g = [System.Drawing.Graphics]::FromImage($dst)
            $g.InterpolationMode = [System.Drawing.Drawing2D.InterpolationMode]::HighQualityBicubic
            $g.SmoothingMode = [System.Drawing.Drawing2D.SmoothingMode]::AntiAlias
            $g.PixelOffsetMode = [System.Drawing.Drawing2D.PixelOffsetMode]::HighQuality
            $g.Clear([System.Drawing.Color]::Transparent)
            $g.DrawImage($mem, 0, 0, $w, $h)
            $g.Dispose()
            $dst.Save($outPath, [System.Drawing.Imaging.ImageFormat]::Png)
            $dst.Dispose()
        }
        Write-Host "OK [$id] $name => ${w}x${h}" -ForegroundColor Green
    }
    $mem.Dispose()
}

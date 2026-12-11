$dest = Split-Path -Parent $MyInvocation.MyCommand.Path
taskkill /IM SFish.exe /F 2>$null | Out-Null
$desktop = [Environment]::GetFolderPath('Desktop')
Remove-Item (Join-Path $desktop 'SFish.lnk') -Force -ErrorAction SilentlyContinue
$key = 'HKCU:\Software\Microsoft\Windows\CurrentVersion\Uninstall\SFish'
Remove-Item $key -Recurse -Force -ErrorAction SilentlyContinue
foreach ($n in @('app','runtime','data')) {
    $p = Join-Path $dest $n
    if (Test-Path $p) { Remove-Item $p -Recurse -Force -ErrorAction SilentlyContinue }
}
Remove-Item (Join-Path $dest 'SFish.exe') -Force -ErrorAction SilentlyContinue
Start-Process cmd.exe -ArgumentList '/c', ('ping 127.0.0.1 -n 3 >nul & rmdir /s /q "' + $dest + '"') -WindowStyle Hidden

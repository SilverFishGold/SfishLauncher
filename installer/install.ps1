Add-Type -AssemblyName PresentationFramework, PresentationCore, WindowsBase, System.Windows.Forms

$xaml = @"
<Window xmlns="http://schemas.microsoft.com/winfx/2006/xaml/presentation"
        xmlns:x="http://schemas.microsoft.com/winfx/2006/xaml"
        Title="SFish 安装程序" Width="600" Height="430"
        WindowStyle="None" AllowsTransparency="True" Background="Transparent"
        WindowStartupLocation="CenterScreen" ResizeMode="NoResize">
  <Border CornerRadius="18" Background="#F4F8FF" BorderBrush="#D9E6FF" BorderThickness="1">
    <Border.Effect>
      <DropShadowEffect BlurRadius="30" ShadowDepth="8" Opacity="0.28" Color="#173B7A"/>
    </Border.Effect>
    <Grid>
      <Grid.RowDefinitions>
        <RowDefinition Height="112"/>
        <RowDefinition Height="*"/>
        <RowDefinition Height="68"/>
      </Grid.RowDefinitions>
      <Border Grid.Row="0" CornerRadius="18,18,0,0">
        <Border.Background>
          <LinearGradientBrush StartPoint="0,0" EndPoint="1,1">
            <GradientStop Color="#2F6BFF" Offset="0"/>
            <GradientStop Color="#6FA8FF" Offset="1"/>
          </LinearGradientBrush>
        </Border.Background>
        <Grid Margin="30,18,22,14">
          <StackPanel>
            <TextBlock Text="SFish" Foreground="White" FontFamily="Microsoft YaHei UI" FontSize="30" FontWeight="Bold"/>
            <TextBlock Text="MINECRAFT LAUNCHER · 0.1.0" Foreground="#DCE9FF" FontFamily="Microsoft YaHei UI" FontSize="11" Margin="0,3,0,0"/>
          </StackPanel>
          <Button x:Name="CloseBtn" Content="✕" HorizontalAlignment="Right" VerticalAlignment="Top"
                  Width="30" Height="30" FontSize="14" Foreground="White" Background="Transparent"
                  BorderThickness="0" Cursor="Hand"/>
        </Grid>
      </Border>
      <StackPanel Grid.Row="1" Margin="32,22,32,6">
        <TextBlock Text="安装到" Foreground="#16233B" FontFamily="Microsoft YaHei UI" FontSize="13" FontWeight="Bold"/>
        <Grid Margin="0,8,0,0">
          <Grid.ColumnDefinitions>
            <ColumnDefinition Width="*"/>
            <ColumnDefinition Width="96"/>
          </Grid.ColumnDefinitions>
          <Border CornerRadius="10" Background="White" BorderBrush="#DDE9FC" BorderThickness="1">
            <TextBox x:Name="PathBox" BorderThickness="0" Background="Transparent" Padding="12,9"
                     FontFamily="Microsoft YaHei UI" FontSize="12" Foreground="#16233B"/>
          </Border>
          <Button x:Name="BrowseBtn" Grid.Column="1" Content="浏览…" Margin="8,0,0,0"
                  Background="#EAF2FF" Foreground="#2258E8" BorderThickness="0" Cursor="Hand"
                  FontFamily="Microsoft YaHei UI" FontSize="12"/>
        </Grid>
        <CheckBox x:Name="ShortcutBox" Content="创建桌面快捷方式" IsChecked="True" Margin="0,14,0,0"
                  Foreground="#5B6B85" FontFamily="Microsoft YaHei UI" FontSize="12"/>
        <ProgressBar x:Name="Progress" Height="7" Margin="0,18,0,0" Foreground="#2F6BFF" Background="#E4EDFF"/>
        <TextBlock x:Name="StatusText" Text="准备安装" Margin="0,9,0,0"
                   Foreground="#7A8BA6" FontFamily="Microsoft YaHei UI" FontSize="11"/>
      </StackPanel>
      <Grid Grid.Row="2" Margin="32,10,32,20">
        <TextBlock Text="安装程序会保留已有 data 存档目录" Foreground="#8B9AB0"
                   FontFamily="Microsoft YaHei UI" FontSize="10" VerticalAlignment="Center"/>
        <Button x:Name="InstallBtn" Content="开始安装" HorizontalAlignment="Right" Width="128" Height="38"
                Background="#2F6BFF" Foreground="White" BorderThickness="0" Cursor="Hand"
                FontFamily="Microsoft YaHei UI" FontSize="13" FontWeight="Bold"/>
      </Grid>
    </Grid>
  </Border>
</Window>
"@

$window = [Windows.Markup.XamlReader]::Parse($xaml)
try {
    $ico = Join-Path $PSScriptRoot 'sfish.ico'
    if (Test-Path $ico) {
        $window.Icon = [System.Windows.Media.Imaging.BitmapFrame]::Create([Uri]$ico)
    }
} catch { }
$pathBox = $window.FindName('PathBox')
$status = $window.FindName('StatusText')
$progress = $window.FindName('Progress')
$installBtn = $window.FindName('InstallBtn')
$shortcutBox = $window.FindName('ShortcutBox')
$pathBox.Text = Join-Path $env:LOCALAPPDATA 'SFish'

$window.FindName('CloseBtn').Add_Click({ $window.Close() })

$window.FindName('BrowseBtn').Add_Click({
    $dlg = New-Object System.Windows.Forms.FolderBrowserDialog
    $dlg.Description = '选择 SFish 安装目录'
    $dlg.SelectedPath = $pathBox.Text
    if ($dlg.ShowDialog() -eq 'OK') { $pathBox.Text = $dlg.SelectedPath }
})

function Show-Error($msg) {
    [System.Windows.MessageBox]::Show($msg, 'SFish 安装程序', 'OK', 'Error') | Out-Null
}

$installBtn.Add_Click({
    $dest = $pathBox.Text.Trim()
    if ([string]::IsNullOrWhiteSpace($dest)) { Show-Error '请选择安装目录'; return }
    $zip = Join-Path $PSScriptRoot 'SFish.zip'
    if (-not (Test-Path $zip)) { Show-Error '安装包损坏：找不到 SFish.zip'; return }

    $installBtn.IsEnabled = $false
    $progress.IsIndeterminate = $true
    $status.Text = '正在安装，请稍候…'

    $global:sfishWindow = $window
    $global:sfishStatus = $status
    $global:sfishProgress = $progress
    $global:sfishButton = $installBtn
    $global:sfishDest = $dest
    $global:sfishJob = Start-Job -ScriptBlock {
        param($Dest, $Zip, $Root, $Shortcut)
        try {
            taskkill /IM SFish.exe /F 2>$null | Out-Null
            New-Item -ItemType Directory -Force -Path $Dest | Out-Null
            foreach ($n in @('app','runtime')) {
                $p = Join-Path $Dest $n
                if (Test-Path $p) { Remove-Item $p -Recurse -Force -ErrorAction SilentlyContinue }
            }
            $exe = Join-Path $Dest 'SFish.exe'
            if (Test-Path $exe) { Remove-Item $exe -Force -ErrorAction SilentlyContinue }

            Expand-Archive -LiteralPath $Zip -DestinationPath $Dest -Force
            $exe = Join-Path $Dest 'SFish.exe'
            if (-not (Test-Path $exe)) { throw 'SFish.exe 解压失败' }

            Copy-Item (Join-Path $Root 'Uninstall.ps1') (Join-Path $Dest 'Uninstall.ps1') -Force
            Copy-Item (Join-Path $Root 'Uninstall.cmd') (Join-Path $Dest 'Uninstall.cmd') -Force

            if ($Shortcut) {
                $lnk = Join-Path ([Environment]::GetFolderPath('Desktop')) 'SFish.lnk'
                $ws = New-Object -ComObject WScript.Shell
                $s = $ws.CreateShortcut($lnk)
                $s.TargetPath = $exe
                $s.WorkingDirectory = $Dest
                $s.IconLocation = $exe
                $s.Save()
            }

            $key = 'HKCU:\Software\Microsoft\Windows\CurrentVersion\Uninstall\SFish'
            New-Item -Path $key -Force | Out-Null
            New-ItemProperty -Path $key -Name DisplayName -Value 'SFish Launcher' -PropertyType String -Force | Out-Null
            New-ItemProperty -Path $key -Name DisplayVersion -Value '0.1.0' -PropertyType String -Force | Out-Null
            New-ItemProperty -Path $key -Name Publisher -Value 'SFish' -PropertyType String -Force | Out-Null
            New-ItemProperty -Path $key -Name InstallLocation -Value $Dest -PropertyType String -Force | Out-Null
            New-ItemProperty -Path $key -Name DisplayIcon -Value $exe -PropertyType String -Force | Out-Null
            New-ItemProperty -Path $key -Name UninstallString -Value ('"' + (Join-Path $Dest 'Uninstall.cmd') + '"') -PropertyType String -Force | Out-Null
            New-ItemProperty -Path $key -Name NoModify -Value 1 -PropertyType DWord -Force | Out-Null
            New-ItemProperty -Path $key -Name NoRepair -Value 1 -PropertyType DWord -Force | Out-Null
            return 'OK'
        } catch {
            return 'ERR:' + $_.Exception.Message
        }
    } -ArgumentList $dest, $zip, $PSScriptRoot, $shortcutBox.IsChecked

    $timer = New-Object System.Windows.Threading.DispatcherTimer
    $timer.Interval = [TimeSpan]::FromMilliseconds(400)
    $global:sfishTimer = $timer
    $timer.Add_Tick({
        $j = $global:sfishJob
        if ($j.State -eq 'Completed') {
            $global:sfishTimer.Stop()
            $result = Receive-Job $j -ErrorAction SilentlyContinue | Select-Object -Last 1
            Remove-Job $j -Force
            if ("$result" -eq 'OK') {
                $global:sfishProgress.IsIndeterminate = $false
                $global:sfishProgress.Value = 100
                $global:sfishStatus.Text = '安装完成，正在启动…'
                $exe = Join-Path $global:sfishDest 'SFish.exe'
                Start-Process -FilePath $exe -WorkingDirectory $global:sfishDest
                $global:sfishWindow.Close()
            } else {
                $global:sfishProgress.IsIndeterminate = $false
                $global:sfishButton.IsEnabled = $true
                $msg = "$result" -replace '^ERR:', ''
                $global:sfishStatus.Text = '安装失败：' + $msg
                Show-Error $msg
            }
        } elseif ($j.State -eq 'Failed') {
            $global:sfishTimer.Stop()
            $msg = $j.ChildJobs[0].JobStateInfo.Reason.Message
            Remove-Job $j -Force
            $global:sfishProgress.IsIndeterminate = $false
            $global:sfishButton.IsEnabled = $true
            $global:sfishStatus.Text = '安装失败：' + $msg
            Show-Error $msg
        }
    })
    $timer.Start()
})

$window.ShowDialog() | Out-Null

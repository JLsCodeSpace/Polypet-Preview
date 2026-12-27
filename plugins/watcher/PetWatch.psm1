# 导出脚本别名，脚本显式退出才能把失败状态传给调用方的 $? 与条件执行。
$script:tools = @()
foreach ($name in @('pip','python','npm','git','ffmpeg','mvn','gradle')) {
    $current = Get-Command -Name $name -ErrorAction SilentlyContinue | Select-Object -First 1
    if (!$current -or $current.CommandType -notin @('Application','ExternalScript')) { continue }
    if ($current.CommandType -eq 'ExternalScript' -and $name -ne 'npm') { continue }
    if (!(Get-Command $name -CommandType Application -ErrorAction SilentlyContinue)) { continue }
    Set-Alias -Name $name -Value (Join-Path $PSScriptRoot "terminal/$name.ps1") -Scope Script
    $script:tools += $name
}
if ($script:tools.Count) { Export-ModuleMember -Function @() -Alias $script:tools } else { Export-ModuleMember }

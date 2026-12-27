param($tool, $arguments, $piped, $items)
$bridge = Join-Path (Split-Path $PSScriptRoot) 'pet.py'
$app = (Get-Command -Name $tool -CommandType Application -ErrorAction Stop | Select-Object -First 1).Source
if ($piped) {
    $items | & $app @arguments
    exit $LASTEXITCODE
}

$watch = switch ($tool) {
    'pip'     { $arguments[0] -ceq 'install' }
    'python'  { $arguments[0] -like '*.py' -or ($arguments[0] -ceq '-m' -and $arguments[1] -ceq 'pip' -and $arguments[2] -ceq 'install') }
    'npm'     { $arguments[0] -cin @('install','ci') }
    'git'     { $arguments[0] -ceq 'clone' }
    'ffmpeg'  { $arguments.Count -gt 0 -and $arguments -ccontains '-i' }
    'mvn'     { $arguments -cmatch '^(compile|test|package|verify|install|deploy|clean)$' }
    'gradle'  { $arguments -cmatch '^(build|test|assemble|check|clean)$' }
}
# 批处理文件还会由 cmd.exe 解析一次，特殊参数直接交给原命令。
if ($app -match '\.(cmd|bat)$' -and ($arguments -match '[&|<>^()%!"\r\n]')) { $watch = $false }
if ($watch) {
    $runner = Get-Command python -CommandType Application -ErrorAction SilentlyContinue | Select-Object -First 1
    if ($runner -and (Test-Path -LiteralPath $bridge -PathType Leaf)) {
        & $runner.Source -B $bridge $app @arguments
        exit $LASTEXITCODE
    }
}
& $app @arguments
exit $LASTEXITCODE

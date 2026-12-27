# 用隔离的模块副本测试转发，不连接用户的桌宠。
$ErrorActionPreference = 'Stop'
$dir = Join-Path $PSScriptRoot ("target/terminal-tests/" + [guid]::NewGuid() + "/plugins/watcher")
New-Item -ItemType Directory -Path $dir -Force | Out-Null
Copy-Item -LiteralPath (Join-Path $PSScriptRoot 'terminal') -Destination $dir -Recurse
Copy-Item -LiteralPath (Join-Path $PSScriptRoot 'PetWatch.psm1') -Destination $dir
Set-Content -LiteralPath "$dir/pet.py" -Encoding ASCII -Value @'
import subprocess, sys
print("monitored", flush=True)
sys.exit(subprocess.call(sys.argv[1:]))
'@
Set-Content -LiteralPath "$dir/fail test.py" -Encoding ASCII -Value 'raise SystemExit(7)'
$original = (Get-Command python).Source
function Test-GitFailure {
    try {
        git -C "$dir/nonexistent" status 2>$null
        return "status=$?;code=$LASTEXITCODE"
    } catch {
        return "exception;code=$LASTEXITCODE"
    }
}
$hasGit = Get-Command git -CommandType Application -ErrorAction SilentlyContinue
if ($hasGit) { $before = Test-GitFailure }
Import-Module "$dir/PetWatch.psm1" -Scope Local
try {
    if ($hasGit) {
        if ((Test-GitFailure) -ne $before) { throw 'Git error handling changed' }
        git diff --no-index --quiet -- "$dir/pet.py" "$dir/fail test.py"
        if ($? -or $LASTEXITCODE -ne 1) { throw 'Git failure' }
    }
    $output = python "$dir/fail test.py"
    if ($? -or $LASTEXITCODE -ne 7 -or $output -ne 'monitored') { throw 'Monitored command' }
    python -c 'raise SystemExit(9)'
    if ($? -or $LASTEXITCODE -ne 9) { throw 'Pass-through command' }
    $value = 'hello' | python -c 'import sys; print(sys.stdin.read().strip());sys.exit(3)'
    if ($? -or $LASTEXITCODE -ne 3 -or $value -ne 'hello') { throw 'Pipeline input' }
    $value = & 'python' -c 'import sys;print(sys.argv[1])' 'a b'
    if (!$? -or $LASTEXITCODE -ne 0 -or $value -ne 'a b') { throw 'Successful command' }
    if ($PSVersionTable.PSVersion.Major -ge 7) {
        # 单独解析，兼容不支持条件管道语法的 Windows PowerShell。
        $result = & ([scriptblock]::Create(@'
python "$dir/fail test.py" && Write-Output "unexpected" || Write-Output "recovered"
'@))
        if (($result -join ',') -ne 'monitored,recovered') { throw 'Conditional pipeline' }
    }
} finally {
    Remove-Module PetWatch
}
if ((Get-Command python).Source -ne $original) { throw 'Command not restored' }
Write-Output "Terminal checks passed on $($PSVersionTable.PSVersion)"

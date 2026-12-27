param([switch]$Demo)

$ErrorActionPreference = 'Stop'
$kernelTarget = Join-Path $PSScriptRoot 'polypet-kernel/target'
$runtime = Join-Path $kernelTarget 'runtime'
$kernel = Get-ChildItem -LiteralPath $kernelTarget -Filter 'polypet-kernel-*.jar' -File -ErrorAction SilentlyContinue |
    Where-Object Name -NotMatch '-(demo|sources|javadoc|tests)\.jar$' |
    Sort-Object LastWriteTime -Descending |
    Select-Object -First 1
if ($null -eq $kernel -or -not (Test-Path -Path (Join-Path $runtime 'polypet-api-*.jar'))) {
    throw 'Run mvn -Pdev package from the repository root first.'
}

$homeDir = Join-Path $PSScriptRoot '.polypet-dev'
$appArgs = @()
if ($Demo) {
    $homeDir = Join-Path $homeDir 'demo'
    $appArgs += '--demo'
}

$java = if ($env:JAVA_HOME) { Join-Path $env:JAVA_HOME 'bin/java.exe' } else { 'java.exe' }
$dependencies = Get-ChildItem -LiteralPath $runtime -Filter '*.jar' -File
$javaFx = $dependencies | Where-Object Name -Like 'javafx-*-win.jar'
if (-not $javaFx) {
    throw 'Windows JavaFX modules are missing. Run mvn -Pdev package on Windows first.'
}
$shared = $dependencies | Where-Object Name -NotLike 'javafx-*'
$modulePath = $javaFx.FullName -join [IO.Path]::PathSeparator
$classPath = (@($kernel.FullName) + $shared.FullName) -join [IO.Path]::PathSeparator

$configuration = Join-Path $homeDir 'polypet.json'
if (-not $Demo -and -not (Test-Path -LiteralPath $configuration)) {
    $null = New-Item -ItemType Directory -Force -Path $homeDir
    $temporary = Join-Path $homeDir ("polypet-" + [guid]::NewGuid() + ".tmp")
    try {
        [IO.File]::Copy((Join-Path $PSScriptRoot 'dev-polypet.json'), $temporary)
        try {
            [IO.File]::Move($temporary, $configuration)
        } catch [IO.IOException] {
            if (-not (Test-Path -LiteralPath $configuration -PathType Leaf)) { throw }
        }
    } finally {
        [IO.File]::Delete($temporary)
    }
}

& $java "--module-path=$modulePath" --add-modules javafx.controls "--enable-native-access=javafx.graphics,ALL-UNNAMED" `
    "-Dpolypet.home=$homeDir" -cp $classPath cn.edu.buaa.soft.polypet.kernel.startup.PolypetMain @appArgs
exit $LASTEXITCODE

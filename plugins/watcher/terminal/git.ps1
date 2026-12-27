& (Join-Path $PSScriptRoot 'Forward.ps1') 'git' $args $MyInvocation.ExpectingInput $input
exit $LASTEXITCODE

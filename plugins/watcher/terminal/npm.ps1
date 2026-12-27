& (Join-Path $PSScriptRoot 'Forward.ps1') 'npm' $args $MyInvocation.ExpectingInput $input
exit $LASTEXITCODE

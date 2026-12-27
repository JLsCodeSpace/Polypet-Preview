& (Join-Path $PSScriptRoot 'Forward.ps1') 'python' $args $MyInvocation.ExpectingInput $input
exit $LASTEXITCODE

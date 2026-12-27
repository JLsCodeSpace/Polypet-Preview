& (Join-Path $PSScriptRoot 'Forward.ps1') 'pip' $args $MyInvocation.ExpectingInput $input
exit $LASTEXITCODE

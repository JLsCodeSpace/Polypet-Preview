& (Join-Path $PSScriptRoot 'Forward.ps1') 'gradle' $args $MyInvocation.ExpectingInput $input
exit $LASTEXITCODE

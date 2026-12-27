& (Join-Path $PSScriptRoot 'Forward.ps1') 'mvn' $args $MyInvocation.ExpectingInput $input
exit $LASTEXITCODE

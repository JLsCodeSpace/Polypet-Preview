& (Join-Path $PSScriptRoot 'Forward.ps1') 'ffmpeg' $args $MyInvocation.ExpectingInput $input
exit $LASTEXITCODE

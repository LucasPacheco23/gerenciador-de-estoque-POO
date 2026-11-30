param(
    [ValidateSet('Swing', 'Backup', 'Todas')]
    [string]$SuiteReal,
    [switch]$AutorizarBancoReal,
    [string]$DriverJar
)

$ErrorActionPreference = 'Stop'
$PSNativeCommandUseErrorActionPreference = $false
try {
    if ([bool]$SuiteReal -ne [bool]$AutorizarBancoReal -or ($DriverJar -and -not $SuiteReal)) {
        throw 'Para incluir integracao, informe -SuiteReal e -AutorizarBancoReal juntos.'
    }

    $raiz = (Resolve-Path -LiteralPath (Join-Path $PSScriptRoot '../..')).Path
    foreach ($comando in 'java', 'javac') {
        Get-Command -Name $comando -CommandType Application -ErrorAction Stop | Out-Null
    }
    $scripts = Join-Path $raiz 'testes/scripts'
    $isolado = Join-Path $scripts 'Executar-TestesIsolados.ps1'
    $simulado = Join-Path $scripts 'Executar-TestesSimulados.ps1'
    $integracao = Join-Path $scripts 'Executar-TestesIntegracao.ps1'
    foreach ($script in @($isolado, $simulado, $integracao)) {
        if (-not (Test-Path -LiteralPath $script -PathType Leaf)) { throw "Executor ausente: $script" }
    }

    $aprovados = 0
    & $isolado
    $codigo = $LASTEXITCODE
    if ($codigo -ne 0) { Write-Host 'Sequencia interrompida em BackupUtils.'; exit $codigo }
    $aprovados += 24

    foreach ($sim in 'Swing', 'BackupSwing') {
        & $simulado -Suite $sim
        $codigo = $LASTEXITCODE
        if ($codigo -ne 0) {
            Write-Host "Sequencia interrompida em $sim. Cenarios aprovados em suites ja concluidas: $aprovados."
            exit $codigo
        }
        if ($sim -eq 'Swing') { $aprovados += 42 } else { $aprovados += 24 }
    }

    if ($SuiteReal) {
        $selecionadas = if ($SuiteReal -eq 'Todas') { 'Swing', 'Backup' } else { $SuiteReal }
        foreach ($real in $selecionadas) {
            $opcoes = @{ Suite = $real; AutorizarBancoReal = $true }
            if ($DriverJar) { $opcoes.DriverJar = $DriverJar }
            & $integracao @opcoes
            $codigo = $LASTEXITCODE
            if ($codigo -ne 0) {
                Write-Host "Sequencia interrompida na integracao $real. Cenarios aprovados em suites ja concluidas: $aprovados."
                exit $codigo
            }
            if ($real -eq 'Swing') { $aprovados += 24 } else { $aprovados += 20 }
        }
    }
    Write-Host "Total consolidado: $aprovados cenarios aprovados em suites concluidas."
    exit 0
} catch {
    [Console]::Error.WriteLine($_.Exception.Message)
    exit 2
}

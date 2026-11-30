param(
    [ValidateSet('Swing', 'BackupSwing', 'Todas')]
    [string]$Suite = 'Todas'
)

$ErrorActionPreference = 'Stop'
$PSNativeCommandUseErrorActionPreference = $false
function Obter-Ferramenta([string]$Nome) {
    (Get-Command -Name $Nome -CommandType Application -ErrorAction Stop | Select-Object -First 1).Source
}

function Confirmar-Arquivos([string[]]$Caminhos) {
    foreach ($caminho in $Caminhos) {
        if (-not (Test-Path -LiteralPath $caminho -PathType Leaf)) {
            throw "Arquivo necessario ausente: $caminho"
        }
    }
}

function Nova-Execucao([string]$Tipo) {
    $base = Join-Path $raiz "target/executores/$Tipo"
    New-Item -ItemType Directory -Force -Path $base | Out-Null
    $nome = 'execucao-' + [guid]::NewGuid().ToString('N')
    (New-Item -ItemType Directory -Path (Join-Path $base $nome)).FullName
}

function Executar-Java([string[]]$Argumentos, [string]$Pasta, [string]$Registro) {
    $stdout = Join-Path $Pasta "$Registro.stdout.log"
    $stderr = Join-Path $Pasta "$Registro.stderr.log"
    $inicio = New-Object System.Diagnostics.ProcessStartInfo
    $inicio.FileName = $java
    $opcoes = @('-Dstdout.encoding=UTF-8', '-Dstderr.encoding=UTF-8') + $Argumentos
    $inicio.Arguments = ($opcoes | ForEach-Object { '"' + $_ + '"' }) -join ' '
    $inicio.WorkingDirectory = $Pasta
    $inicio.UseShellExecute = $false
    $inicio.CreateNoWindow = $true
    $inicio.RedirectStandardOutput = $true
    $inicio.RedirectStandardError = $true

    $arquivoOut = [IO.File]::Open($stdout, [IO.FileMode]::CreateNew)
    try {
        $arquivoErr = [IO.File]::Open($stderr, [IO.FileMode]::CreateNew)
        try {
            $processo = [Diagnostics.Process]::Start($inicio)
            try {
                $copiaOut = $processo.StandardOutput.BaseStream.CopyToAsync($arquivoOut)
                $copiaErr = $processo.StandardError.BaseStream.CopyToAsync($arquivoErr)
                $processo.WaitForExit()
                $codigo = $processo.ExitCode
                [void]$copiaOut.GetAwaiter().GetResult()
                [void]$copiaErr.GetAwaiter().GetResult()
            } finally {
                $processo.Dispose()
            }
        } finally {
            $arquivoErr.Dispose()
        }
    } finally {
        $arquivoOut.Dispose()
    }

    Write-Host "stdout: $stdout"
    Get-Content -LiteralPath $stdout -Encoding UTF8 | Write-Host
    Write-Host "stderr: $stderr"
    Get-Content -LiteralPath $stderr -Encoding UTF8 | Write-Host
    Write-Host "Codigo de saida [$Registro]: $codigo"
    return $codigo
}

try {
    $raiz = (Resolve-Path -LiteralPath (Join-Path $PSScriptRoot '../..')).Path
    $java = Obter-Ferramenta java
    $javac = Obter-Ferramenta javac
    $comuns = @(
        'src/main/java/br/com/estoque/model/Produto.java'
        'src/main/java/br/com/estoque/util/BackupUtils.java'
        'src/main/java/br/com/estoque/view/TelaPrincipal.java'
        'testes/simulados/dao/br/com/estoque/dao/ProdutoDAO.java'
    )
    $selecionadas = if ($Suite -eq 'Todas') { 'Swing', 'BackupSwing' } else { $Suite }
    foreach ($nome in $selecionadas) {
        if ($nome -eq 'Swing') {
            $especificas = @('src/main/java/br/com/estoque/Main.java', 'testes/simulados/swing/VerificarSwing.java')
            $principal = 'VerificarSwing'
            $total = 42
        } else {
            $especificas = @('testes/simulados/backup-swing/VerificarBackupSwing.java')
            $principal = 'VerificarBackupSwing'
            $total = 24
        }
        $fontes = ($comuns + $especificas) | ForEach-Object { Join-Path $raiz $_ }
        Confirmar-Arquivos $fontes
        $execucao = Nova-Execucao "simulados/$nome"
        $classes = Join-Path $execucao 'classes'
        New-Item -ItemType Directory -Force -Path $classes,(Join-Path $execucao 'target/testes-backup-swing') | Out-Null
        Write-Host "Simulado $nome ($total cenarios, sem banco): $execucao"
        & $javac --release 21 -encoding UTF-8 -classpath $classes -d $classes @fontes
        $codigo = $LASTEXITCODE
        if ($codigo -ne 0) { Write-Host "Falha de compilacao: $codigo"; exit $codigo }
        $codigo = Executar-Java @('-Dfile.encoding=UTF-8', '-cp', $classes, $principal) $execucao $nome
        if ($codigo -ne 0) { exit $codigo }
    }
    exit 0
} catch {
    [Console]::Error.WriteLine($_.Exception.Message)
    exit 2
}

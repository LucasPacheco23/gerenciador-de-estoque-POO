param(
    [ValidateSet('Swing', 'Backup', 'Todas')]
    [string]$Suite,
    [switch]$AutorizarBancoReal,
    [string]$DriverJar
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
    if (-not $Suite -or -not $AutorizarBancoReal) {
        throw 'Selecione -Suite Swing, Backup ou Todas e use -AutorizarBancoReal antes de executar.'
    }
    $raiz = (Resolve-Path -LiteralPath (Join-Path $PSScriptRoot '../..')).Path
    $java = Obter-Ferramenta java
    $javac = Obter-Ferramenta javac
    if (-not $DriverJar) {
        $DriverJar = Join-Path $env:USERPROFILE '.m2/repository/org/mariadb/jdbc/mariadb-java-client/3.5.6/mariadb-java-client-3.5.6.jar'
    }
    Confirmar-Arquivos @($DriverJar)
    $driver = (Resolve-Path -LiteralPath $DriverJar).Path
    if ([IO.Path]::GetFileName($driver) -cne 'mariadb-java-client-3.5.6.jar') {
        throw 'Informe o MariaDB Connector/J 3.5.6.'
    }
    foreach ($variavel in 'ESTOQUE_DB_URL', 'ESTOQUE_DB_USER', 'ESTOQUE_DB_PASSWORD') {
        if ([string]::IsNullOrWhiteSpace([Environment]::GetEnvironmentVariable($variavel))) {
            throw "Variavel de conexao ausente: $variavel"
        }
    }

    $arquivosApp = @(
        'Main.class'
        'dao/ProdutoDAO.class'
        'database/Conexao.class'
        'model/Produto.class'
        'util/BackupUtils.class'
        'view/TelaPrincipal.class'
        'view/TelaPrincipal$1.class'
        'view/TelaPrincipal$2.class'
        'view/TelaPrincipal$3.class'
        'view/TelaPrincipal$4.class'
        'view/TelaPrincipal$5.class'
        'view/TelaPrincipal$Dados.class'
        'view/TelaPrincipal$Escrita.class'
        'view/TelaPrincipal$FalhaConsultaBackup.class'
        'view/TelaPrincipal$Resultado.class'
    )
    $origem = Join-Path $raiz 'target/classes/br/com/estoque'
    Confirmar-Arquivos @($arquivosApp | ForEach-Object { Join-Path $origem $_ })
    $selecionadas = if ($Suite -eq 'Todas') { 'Swing', 'Backup' } else { $Suite }
    foreach ($nome in $selecionadas) {
        if ($nome -eq 'Swing') {
            $principal = 'VerificarIntegracaoSwing'
            $pasta = 'testes-integracao-swing'
            $descricao = '24 cenarios: cadastra, atualiza e exclui um produto temporario.'
        } else {
            $principal = 'VerificarIntegracaoBackup'
            $pasta = 'testes-integracao-backup'
            $descricao = '20 cenarios: somente consultas ao banco.'
        }
        $fonte = Join-Path $raiz "testes/integracao/$principal.java"
        Confirmar-Arquivos @($fonte)
        $execucao = Nova-Execucao "integracao/$nome"
        $classes = Join-Path $execucao "target/$pasta/classes"
        $app = Join-Path $execucao 'target/classes'
        New-Item -ItemType Directory -Force -Path $classes | Out-Null
        foreach ($arquivo in $arquivosApp) {
            $destino = Join-Path $app "br/com/estoque/$arquivo"
            New-Item -ItemType Directory -Force -Path (Split-Path -Parent $destino) | Out-Null
            [IO.File]::Copy((Join-Path $origem $arquivo), $destino, $false)
        }

        Write-Host "Integracao real $nome ($descricao) Diretorio: $execucao"
        $separador = [IO.Path]::PathSeparator
        $classpath = @($app, $driver) -join $separador
        & $javac --release 21 -encoding UTF-8 -cp $classpath -d $classes $fonte
        $codigo = $LASTEXITCODE
        if ($codigo -ne 0) { Write-Host "Falha de compilacao: $codigo"; exit $codigo }
        $classpath = @($classes, $app, $driver) -join $separador
        $argsJava = @('-Dfile.encoding=UTF-8', '-cp', $classpath, $principal)
        $codigo = Executar-Java ($argsJava + '--verificar-classpath') $execucao 'classpath'
        if ($codigo -ne 0) { exit $codigo }
        $codigo = Executar-Java $argsJava $execucao $nome
        if ($codigo -ne 0) { exit $codigo }
    }
    exit 0
} catch {
    [Console]::Error.WriteLine($_.Exception.Message)
    exit 2
}

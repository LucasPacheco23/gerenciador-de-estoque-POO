# Suítes de teste do Gerenciador de Estoque

As fontes e as evidências ficam em `testes/`. Cada execução cria suas classes, seus logs e seus resultados sob `target/executores/`, em um diretório exclusivo.

## Suítes

| Suíte | Fonte | Cenários | Dependências |
|---|---|---:|---|
| Backup isolado | `isolados/VerificarBackup.java` | 24 | `Produto`, `BackupUtils` e um destino com suporte a links físicos. |
| Regressão Swing | `simulados/swing/VerificarSwing.java` | 42 | Aplicação Swing, DAO simulado e sessão gráfica. O cenário de encerramento inicia uma JVM filha. |
| Backup Swing simulado | `simulados/backup-swing/VerificarBackupSwing.java` | 24 | Aplicação Swing, DAO simulado, sessão gráfica e um destino com suporte a links físicos. |
| Integração Swing real | `integracao/VerificarIntegracaoSwing.java` | 24 | Classes da aplicação, Connector/J 3.5.6, MariaDB e sessão gráfica. |
| Integração de backup real | `integracao/VerificarIntegracaoBackup.java` | 20 | Classes da aplicação, Connector/J 3.5.6, MariaDB, sessão gráfica e um destino com suporte a links físicos. |

Use JDK 21 ou superior. Os executores compilam com `javac --release 21 -encoding UTF-8`. As suítes Swing requerem uma sessão gráfica.

## Execução com PowerShell

Na raiz do projeto, em uma sessão que permita executar os scripts, use:

```powershell
& ./testes/scripts/Executar-TestesIsolados.ps1
& ./testes/scripts/Executar-TestesSimulados.ps1 -Suite Todas
& ./testes/scripts/Executar-TodosTestes.ps1
```

| Executor | Opções |
|---|---|
| `Executar-TestesIsolados.ps1` | Executa os 24 cenários de backup isolado. |
| `Executar-TestesSimulados.ps1` | `-Suite Swing` (42), `BackupSwing` (24) ou `Todas` (66, padrão). |
| `Executar-TestesIntegracao.ps1` | Requer `-AutorizarBancoReal` e `-Suite Swing`, `Backup` ou `Todas`. Aceita `-DriverJar`. |
| `Executar-TodosTestes.ps1` | Executa 90 cenários sem banco por padrão. Para incluir a integração, requer `-AutorizarBancoReal` e `-SuiteReal Swing`, `Backup` ou `Todas`. Aceita `-DriverJar`. |

### Integração com o MariaDB

Compile a aplicação para gerar `target/classes` e configure as variáveis `ESTOQUE_DB_URL`, `ESTOQUE_DB_USER` e `ESTOQUE_DB_PASSWORD` conforme o [README principal](../README.md). Os testes reais verificam a URL `jdbc:mariadb://127.0.0.1:3307/gerenciador_estoque` e o usuário `estoque_app`. Sem `-DriverJar`, o executor procura o Connector/J 3.5.6 no repositório Maven local do usuário.

As suítes exigem a base de referência com Teclado (código 1, quantidade 15), Mouse (2, 20), Monitor (3, 3) e Cabo HDMI (4, 10). Execute-as sem alterações concorrentes na tabela. A integração Swing cadastra, atualiza e exclui um produto temporário. A de backup faz somente consultas. Se uma escrita tiver resultado incerto, confira o estado da base antes de repetir.

Os exemplos abaixo incluem o parâmetro explícito que habilita a integração:

```powershell
& ./testes/scripts/Executar-TestesIntegracao.ps1 -Suite Backup -AutorizarBancoReal
& ./testes/scripts/Executar-TodosTestes.ps1 -SuiteReal Todas -AutorizarBancoReal
```

### Preparar os registros de referência

Use uma instância de testes separada, sem outros clientes alterando a tabela. As suítes reais validam o endereço local, o nome do banco e o usuário indicados acima. Em uma instalação nova, siga o [procedimento de instalação](../README.md) para criar o esquema e a conta. O script SQL do projeto cria a estrutura. Os registros de teste são inseridos separadamente.

Inspecione os registros antes de preparar a base:

```sql
SELECT codigo, nome, quantidade
FROM gerenciador_estoque.produtos
ORDER BY codigo;
```

Se já existirem exatamente os quatro registros de referência, prossiga sem alterar nenhum deles. Se a tabela contiver outros registros, preserve-os e use uma instância de testes separada. Execute o comando abaixo somente em uma tabela vazia da instância de testes. Códigos explícitos garantem a correspondência com o estado inicial esperado pelas suítes.

```sql
INSERT INTO gerenciador_estoque.produtos (codigo, nome, quantidade)
VALUES (1, 'Teclado', 15),
       (2, 'Mouse', 20),
       (3, 'Monitor', 3),
       (4, 'Cabo HDMI', 10);
```

Repita o `SELECT` e confira os quatro registros antes de autorizar a integração.

### Classpaths, saídas e falhas

Cada suíte simulada compila o DAO de `simulados/dao/br/com/estoque/dao/ProdutoDAO.java` em saída própria, que é o único classpath da execução. Cada integração real usa as classes da suíte, uma cópia separada das classes JDBC de `target/classes` e o Connector/J. O executor valida a origem das classes com `--verificar-classpath` antes da conexão. A compilação Maven usa `src/main/java`, e os auxiliares de teste ficam fora do JAR da aplicação.

Os executores gravam `stdout` e `stderr` separadamente em UTF-8. Código `0` indica sucesso e código `2` indica falha de pré-condição ou de preparação. Falhas de compilação ou execução interrompem a sequência.

### Comandos diretos sem banco

No PowerShell, na raiz do projeto, o bloco abaixo compila e executa as três suítes sem banco com saídas independentes. Ele não executa os arquivos `.ps1`.

```powershell
$raiz = (Get-Location).Path
$base = Join-Path $raiz ('target/executores/manual-' + [guid]::NewGuid().ToString('N'))
$produto = 'src/main/java/br/com/estoque/model/Produto.java'
$backup = 'src/main/java/br/com/estoque/util/BackupUtils.java'
$tela = 'src/main/java/br/com/estoque/view/TelaPrincipal.java'
$dao = 'testes/simulados/dao/br/com/estoque/dao/ProdutoDAO.java'
$suites = @(
    @{ Classe='VerificarBackup'; Saida='target/testes-backup'; Fontes=@($produto,$backup,'testes/isolados/VerificarBackup.java') }
    @{ Classe='VerificarSwing'; Saida='target/testes-backup-swing'; Fontes=@($produto,$backup,$tela,$dao,'src/main/java/br/com/estoque/Main.java','testes/simulados/swing/VerificarSwing.java') }
    @{ Classe='VerificarBackupSwing'; Saida='target/testes-backup-swing'; Fontes=@($produto,$backup,$tela,$dao,'testes/simulados/backup-swing/VerificarBackupSwing.java') }
)
foreach ($suite in $suites) {
    $pasta = Join-Path $base $suite.Classe
    $classes = Join-Path $pasta 'classes'
    New-Item -ItemType Directory -Force -Path $classes,(Join-Path $pasta $suite.Saida) | Out-Null
    $fontes = @($suite.Fontes | ForEach-Object { Join-Path $raiz $_ })
    javac --release 21 -encoding UTF-8 -classpath $classes -d $classes @fontes
    $codigo = $LASTEXITCODE
    if ($codigo -ne 0) { throw "Compilação de $($suite.Classe): código $codigo." }
    Push-Location -LiteralPath $pasta
    try {
        java '-Dfile.encoding=UTF-8' -cp $classes $suite.Classe
        $codigo = $LASTEXITCODE
        if ($codigo -ne 0) { throw "$($suite.Classe): código $codigo." }
    } finally {
        Pop-Location
    }
}
```

## Resultados e evidências

Os cinco conjuntos somam **134 cenários aprovados**, com 90 sem banco e 44 com MariaDB. A [validação funcional](../docs/VALIDACAO.md) reúne a matriz de aceitação, a inspeção do JAR e as limitações técnicas.

- Os [logs sem banco após a compilação limpa](evidencias/reconstrucao-limpa-prompt20/) registram as 90 aprovações, com `stderr` vazio e texto UTF-8.
- Os [logs e CSVs das integrações finais](evidencias/integracao-final-etapa09/) registram as 44 aprovações, snapshots inicial e final idênticos e a remoção do produto temporário de código 8. Os caminhos do perfil local foram mascarados nas cópias dos logs que os continham.
- Os [CSVs da primeira rodada real de backup](evidencias/backup-real/) permitem comparar o resultado com a rodada final.

## Limites da execução

Os executores foram validados no Windows PowerShell 5.1. O PowerShell 7 e a concorrência real no MariaDB ficaram fora da cobertura. As suítes personalizadas são executadas pelos scripts, fora do ciclo padrão do Maven Surefire. O backup requer um destino com suporte a links físicos.

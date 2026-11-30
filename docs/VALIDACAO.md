# Validação e aceitação funcional

## Resultados finais

| Suíte | Aprovados | Tipo de execução |
|---|---:|---|
| Backup isolado | 24 | Automatizada, com produtos em memória e arquivos de teste. |
| Regressão Swing | 42 | Automatizada, com DAO simulado. |
| Backup Swing simulado | 24 | Automatizada, com DAO simulado e arquivos de teste. |
| Integração Swing real | 24 | Automatizada, com escrita e leitura no MariaDB. |
| Integração Backup real | 20 | Automatizada, com consultas ao MariaDB e verificação dos CSVs. |
| **Total** | **134** | **Sem reprovações, interrupções ou cenários omitidos.** |

`mvn -o validate` e `mvn clean package` foram concluídos com sucesso no ambiente de validação. Seis fontes geraram 15 classes, incluindo nove classes internas da janela. O bytecode `65` confirma a compatibilidade com Java 21. O JAR auditado tem 32.458 bytes, declara `Main-Class: br.com.estoque.Main`, inclui o DAO JDBC e `BackupUtils`, e mantém o Connector/J externo. As 15 entradas de classe coincidem individualmente por SHA-256 com `target/classes`. O hash do JAR auditado é `6742DA70AAD4DAF2DAE1CA1B69665B268ECB9DC96D2C038D5C0A5DFAF7F60DBA`.

A verificação manual confirmou a abertura da aplicação pelo JAR com o driver externo, dez critérios visuais e operacionais e código de saída zero. Essa verificação é registrada separadamente dos 134 cenários automatizados.

As suítes são executadas pelos scripts PowerShell em [testes/scripts/](../testes/scripts/), fora do ciclo padrão do Maven Surefire. Veja [testes/README.md](../testes/README.md) para a execução isolada, simulada ou real. Para a integração real, use uma base preparada com os registros de referência e autorize explicitamente a execução. A integração Swing escreve um produto temporário.

## Preservação dos registros e dos CSVs

Na rodada real final, o temporário de código 8 foi cadastrado, atualizado e excluído. Os snapshots inicial e final das duas integrações mantiveram Teclado (1, 15), Mouse (2, 20), Monitor (3, 3) e Cabo HDMI (4, 10), com 48 unidades e um produto abaixo de 10.

Os dois [CSVs reais finais](../testes/evidencias/integracao-final-etapa09/CSV/execucao-2366076686225860783/) têm 74 bytes cada e coincidem entre si e com a evidência real anterior. Ambos têm SHA-256 `b8ad50c94eda304ee3bd4419b452cbc3924ed79be0bed2e277cb42908d97cf1c`, UTF-8 sem BOM, terminadores LF e os quatro registros em ordem de código. Os logs das [integrações reais finais](../testes/evidencias/integracao-final-etapa09/) e os [logs pós-build sem banco](../testes/evidencias/reconstrucao-limpa-prompt20/) foram preservados. Os logs arquivados das integrações têm o segmento do perfil local mascarado quando necessário.

## Matriz de aceitação

A numeração RF01–RF14 é auxiliar. A matriz usa os requisitos de trabalho derivados do resumo do enunciado fornecido para o projeto. O PDF oficial não integra os arquivos do projeto.

| ID | Requisito | Implementação | Cobertura e resultado |
|---|---|---|---|
| RF01 | Cadastrar produtos | `TelaPrincipal`, `ProdutoDAO.inserir` | Swing real B03–B05, aceito. |
| RF02 | Identificar por código | `Produto`, chave gerada no DAO e no SQL | Swing real B04 e C01–C02, aceito. Códigos podem ter lacunas. |
| RF03 | Exigir nome no cadastro | Validação de `Produto` | Swing real B01 e regressão B01–B02, aceito. |
| RF04 | Impedir quantidade negativa no cadastro | Formulário e `Produto` | Swing real B02 e regressão B04, aceito. |
| RF05 | Excluir produtos | `TelaPrincipal`, `ProdutoDAO.excluir` | Swing real E01–E04, aceito. |
| RF06 | Atualizar somente a quantidade | `ProdutoDAO.atualizarQuantidade` e campos bloqueados | Swing real C01–C05 e inspeção do SQL, aceito. |
| RF07 | Impedir quantidade negativa na atualização | Validação compartilhada da tela, DAO e modelo | Regressão B04, inspeção e limite zero em Swing real C05, aceito. A rejeição na atualização não teve cenário real dedicado. |
| RF08 | Listar todos os produtos | `ProdutoDAO.listarTodos`, `TelaPrincipal` | Swing real A02 e D05, aceito. |
| RF09 | Listar estoque estritamente abaixo de 10 | `TelaPrincipal.consultar`, `ProdutoDAO.listarEstoqueBaixo` | Swing real D01–D04 e regressão F09–F10, aceito. |
| RF10 | Fazer backup de todos os produtos | `TelaPrincipal.exportarBackup`, `BackupUtils.gerarBackup` | Backup real B03–C06 e D01–D02, aceito em destino compatível com links físicos. |
| RF11 | Disponibilizar interface gráfica | `Main`, `TelaPrincipal` | Swing real A01 e E06 e verificação visual da execução pelo JAR, aceito. |
| RF12 | Persistir no banco de dados | `Conexao`, `ProdutoDAO` | Swing real B04, C03–C05 e E03–E04, aceito. Concorrência real ficou fora da cobertura. |
| RF13 | Disponibilizar classes Java | Fontes e JAR | Inventário das seis fontes e 15 classes, aceito. |
| RF14 | Disponibilizar script SQL | [sql/estoque.sql](../sql/estoque.sql) | Existência, hash e inspeção do esquema, aceito. |

## Segurança e limites

A revisão confirmou credenciais por variáveis de ambiente, parâmetros JDBC para dados de entrada, fechamento dos recursos e atualização restrita à quantidade. A interface confirma a exclusão, bloqueia operações simultâneas, exige recarga após escrita incerta e usa mensagens sem detalhes sensíveis. A publicação do backup protege arquivos existentes. As permissões da conta e a configuração do servidor foram registradas como históricas na auditoria, sem nova consulta ao MariaDB.

| Classificação | Limitações |
|---|---|
| Risco residual | Uma escrita JDBC pode ser concluída mesmo quando a resposta ou a recuperação da chave falha. Uma operação JDBC que não retorna pode manter o fechamento bloqueado. A limpeza pode falhar após a publicação do CSV. A perda abrupta de energia pode impedir a durabilidade do arquivo. Planilhas podem interpretar nomes como fórmulas se a coluna não for importada como texto. |
| Limitação documentável | Pode haver lacunas por avanço do `AUTO_INCREMENT`. O Connector/J é externo. A publicação requer links físicos no sistema de arquivos. `String.strip()` e o `TRIM` do SQL não tratam o mesmo conjunto de espaços Unicode. A causa original de `Exception while removing reference.` permanece indeterminada. |
| Cobertura futura | Testes de concorrência real, validação dos executores no PowerShell 7 e integração das suítes ao Surefire. |
| Bloqueadores | Nenhum identificado na auditoria final, dentro do escopo validado. |

Voltar ao [README](../README.md).

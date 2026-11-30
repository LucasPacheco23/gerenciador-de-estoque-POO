# Gerenciador de Estoque

Aplicação desktop em Java Swing para cadastrar, consultar, atualizar e excluir produtos com persistência no MariaDB. O projeto foi desenvolvido para o desafio acadêmico de Programação Orientada a Objetos, com foco em encapsulamento, separação de responsabilidades e acesso a dados por JDBC e pelo padrão DAO.

## Funcionalidades e regras de negócio

- Cadastro de produtos com código automático, nome obrigatório e quantidade inteira não negativa. O nome tem limite de 150 caracteres Unicode.
- Atualização exclusiva da quantidade e exclusão mediante confirmação.
- Listagem geral e filtro de estoque baixo para quantidades estritamente inferiores a 10. Os indicadores sempre representam o estoque inteiro.
- Backup de todos os produtos em CSV de texto, independentemente do filtro ativo. O CSV usa UTF-8, separador ponto e vírgula e ordem crescente de código, com proteção contra sobrescrita.

## Tecnologias e pré-requisitos

- JDK 21 ou superior. A compilação foi validada com JDK 27 e alvo Java 21.
- Apache Maven 3.10.0, versão usada na validação, com acesso aos artefatos necessários ou cache local.
- Java Swing e uma sessão gráfica para abrir a janela.
- MariaDB 11.8.10 e MariaDB Connector/J 3.5.6 no ambiente validado. O Maven resolve o driver declarado no [pom.xml](pom.xml).
- PowerShell para os exemplos abaixo e para os executores de testes.

## Estrutura

| Caminho | Conteúdo |
|---|---|
| [src/main/java/br/com/estoque/](src/main/java/br/com/estoque/) | Ponto de entrada e pacotes de modelo, conexão, DAO, interface e utilitário. |
| [sql/estoque.sql](sql/estoque.sql) | Criação do banco e da tabela de produtos. |
| [docs/](docs/) | Arquitetura, manual do usuário e validação. |
| [testes/](testes/) | Suítes automatizadas, scripts de execução e evidências de validação. |
| `target/` | Classes, JAR e resultados de execuções gerados localmente. |

## Instalação e configuração do MariaDB

| Configuração | Valor usado no desenvolvimento |
|---|---|
| Host | `127.0.0.1` |
| Porta | `3307` |
| Banco | `gerenciador_estoque` |
| Tabela | `produtos` |
| Usuário da aplicação | `estoque_app` |
| URL JDBC | `jdbc:mariadb://127.0.0.1:3307/gerenciador_estoque` |

A porta 3307 foi escolhida para o ambiente de desenvolvimento. Se outra instalação usar uma porta diferente, ajuste a URL JDBC para a porta em que o servidor realmente escuta.

### Criar o banco e a tabela

Conecte-se à instância local pelo cliente MariaDB com uma conta administrativa autorizada. A opção `-p` solicita a senha no terminal. Na raiz do projeto, abra o cliente e execute o script nele:

```powershell
mariadb --host=127.0.0.1 --port=3307 --user=CONTA_ADMINISTRATIVA -p
```

```sql
SOURCE sql/estoque.sql;
```

### Criar a conta da aplicação

O ambiente validado usou a conta estoque_app em conexão TCP com 127.0.0.1. Para uma instalação nova, o exemplo abaixo mostra como criar uma conta de aplicação associada ao host local 127.0.0.1. Use a sessão administrativa para executar os comandos. Substitua o marcador entre aspas por uma senha escolhida pelo responsável pela instalação. O marcador é ilustrativo. Em uma instalação existente, confira os privilégios da conta em vez de recriá-la.

```sql
CREATE USER 'estoque_app'@'127.0.0.1'
    IDENTIFIED BY '<SENHA_ESCOLHIDA_NA_INSTALACAO>';

GRANT SELECT, INSERT, DELETE ON gerenciador_estoque.produtos
    TO 'estoque_app'@'127.0.0.1';

GRANT UPDATE (quantidade) ON gerenciador_estoque.produtos
    TO 'estoque_app'@'127.0.0.1';
```

A aplicação usa `estoque_app`, sem privilégios administrativos. Os privilégios permitem consultar, inserir e excluir registros, com atualização restrita à coluna `quantidade`. A conta administrativa fica reservada à instalação. [Referência de privilégios do MariaDB](https://mariadb.com/docs/server/reference/sql-statements/account-management-sql-statements/grant)

### Configurar as variáveis no PowerShell

No terminal que vai iniciar a aplicação, configure a URL, o usuário e a senha da conta de aplicação:

```powershell
$env:ESTOQUE_DB_URL = 'jdbc:mariadb://127.0.0.1:3307/gerenciador_estoque'
$env:ESTOQUE_DB_USER = 'estoque_app'
$senhaSegura = Read-Host 'Senha da conta de aplicação' -AsSecureString
$ponteiro = [Runtime.InteropServices.Marshal]::SecureStringToBSTR($senhaSegura)
try {
    $env:ESTOQUE_DB_PASSWORD = [Runtime.InteropServices.Marshal]::PtrToStringBSTR($ponteiro)
} finally {
    [Runtime.InteropServices.Marshal]::ZeroFreeBSTR($ponteiro)
    $senhaSegura.Dispose()
}
```

A digitação fica oculta. A conversão armazena a senha em texto na variável de ambiente do processo para que a JVM iniciada nesse terminal possa lê-la. Mantenha o valor fora dos arquivos do projeto e dos logs. Após fechar a aplicação e concluir os testes reais, remova as variáveis da sessão:

```powershell
Remove-Item Env:ESTOQUE_DB_URL, Env:ESTOQUE_DB_USER, Env:ESTOQUE_DB_PASSWORD -ErrorAction SilentlyContinue
```

## Compilar e executar

Na raiz do projeto, use:

```powershell
mvn clean package
```

A etapa `clean` remove `target/`. As fontes permanentes dos testes e as evidências arquivadas ficam em `testes/`. O resultado é um *thin JAR*, com as classes da aplicação e o manifesto. O driver continua em um JAR separado.

Com o MariaDB em execução e as variáveis configuradas, use o comando validado no PowerShell:

```powershell
$jar = 'target/gerenciador-de-estoque-1.0.0-SNAPSHOT.jar'
$driver = Join-Path $env:USERPROFILE '.m2/repository/org/mariadb/jdbc/mariadb-java-client/3.5.6/mariadb-java-client-3.5.6.jar'
java -cp "$jar;$driver" br.com.estoque.Main
```

Se a instalação usar outro repositório Maven local, ajuste `$driver` para o caminho do Connector/J 3.5.6. O comando inclui explicitamente o driver no classpath.

## Testes e backup

O orquestrador padrão executa os 90 cenários sem banco:

```powershell
& ./testes/scripts/Executar-TodosTestes.ps1
```

As duas integrações reais somam 44 cenários e exigem autorização explícita e uma base de testes com o conjunto inicial de registros descrito em [testes/README.md](testes/README.md). A integração Swing cadastra, atualiza e exclui um produto temporário. A integração de backup usa somente consultas. As suítes personalizadas são executadas pelos scripts PowerShell, fora do ciclo padrão do Maven Surefire.

Na aplicação, clique em **Gerar backup**, escolha um destino compatível com links físicos e salve o CSV. Arquivos existentes são preservados. O [manual do usuário](docs/MANUAL_USUARIO.md) explica as mensagens, a conferência após falhas e a importação de nomes como texto em planilhas.

## Documentação complementar

- [Arquitetura](docs/ARQUITETURA.md) descreve as seis classes, o fluxo de dados e o processamento em segundo plano.
- [Manual do usuário](docs/MANUAL_USUARIO.md) cobre as operações da interface.
- [Validação](docs/VALIDACAO.md) reúne os 134 cenários aprovados, a matriz de aceitação, as evidências e as limitações. Entre elas estão o resultado incerto de escritas JDBC, a dependência de links físicos para o backup e a validação pendente dos executores no PowerShell 7.

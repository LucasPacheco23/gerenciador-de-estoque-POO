# Arquitetura do Gerenciador de Estoque

A aplicação concentra as regras de produto no modelo, a persistência no DAO e a interação com o usuário na janela Swing. Todos os pacotes estão sob `br.com.estoque`.

| Classe | Pacote | Responsabilidade e API relevante |
|---|---|---|
| `Main` | `br.com.estoque` | `main(String[])` agenda a criação de `TelaPrincipal` com `SwingUtilities.invokeLater`. Tenta usar a aparência do sistema e mantém a aparência padrão se essa configuração falhar. |
| `Produto` | `model` | Mantém `codigo` e `nome` como campos privados e finais. `quantidade` é privada e mutável por `setQuantidade(int)`. Expõe os três getters. `Produto(String, int)` representa um produto novo com código zero. `Produto(int, String, int)` exige código positivo para um produto persistido. |
| `Conexao` | `database` | `getConnection()` valida as três variáveis de ambiente e delega a abertura da conexão a `DriverManager`. O construtor é privado. Cada chamada devolve uma conexão ao DAO, que é responsável por fechá-la. |
| `ProdutoDAO` | `dao` | `inserir(Produto)` devolve um novo produto com o código gerado. `atualizarQuantidade(int, int)` e `excluir(int)` retornam um booleano. `listarTodos()` e `listarEstoqueBaixo()` devolvem listas ordenadas por código. |
| `TelaPrincipal` | `view` | Estende `JFrame`. Seu construtor configura a interface e inicia o carregamento. Mantém privados o DAO, os componentes e os estados de operação ocupada, atualização dos dados e escrita incerta. |
| `BackupUtils` | `util` | Classe final com construtor privado. `gerarBackup(List<Produto>, Path)` valida a lista e exporta o CSV. Propaga falhas de E/S e usa somente o modelo e a biblioteca padrão. |

```mermaid
flowchart LR
    Main --> TelaPrincipal
    TelaPrincipal --> ProdutoDAO
    TelaPrincipal --> BackupUtils
    TelaPrincipal --> Produto
    ProdutoDAO --> Conexao
    ProdutoDAO --> Produto
    Conexao --> MariaDB[(MariaDB)]
    BackupUtils --> Produto
    BackupUtils --> CSV[(Arquivo CSV)]
```

## Modelo e persistência

O modelo usa `String.strip()` nas extremidades do nome, rejeita nome nulo ou vazio e valida o limite de 150 pontos de código. O construtor e o setter exigem quantidade não negativa. Código e nome não têm setters. A inserção recebe o produto novo com código zero e cria uma nova instância depois de ler a chave gerada.

O DAO concentra o SQL e converte os resultados JDBC em objetos `Produto`. Usa `PreparedStatement` com parâmetros para valores e `try-with-resources` para fechar conexões, comandos e resultados. Em uma atualização, desativa o *autocommit*, consulta o registro por código com `SELECT ... FOR UPDATE`, altera somente a coluna `quantidade` quando o registro existe e confirma a transação. Se ocorrer uma falha SQL, tenta o `rollback` e preserva a exceção original. As operações de escrita não são repetidas automaticamente.

## Interface e operações em segundo plano

A Event Dispatch Thread (EDT) recebe os eventos, lê os campos e atualiza a interface. O acesso ao DAO e a gravação do backup ocorrem no `doInBackground()` de um `SwingWorker`. O `done()` aplica o resultado na EDT. A janela bloqueia ações concorrentes e adia o encerramento enquanto uma operação estiver ativa.

Para atualizar a tabela, a janela lê `listarTodos()` uma vez e deriva os indicadores e a lista filtrada da mesma resposta. O filtro considera quantidades estritamente menores que 10. Se uma consulta falhar, os dados exibidos são invalidados e as ações de escrita permanecem bloqueadas até uma nova carga bem-sucedida. Se uma escrita tiver resultado incerto, a aplicação exige recarga e orienta o usuário a verificar seus efeitos.

## Fluxo do backup

1. Na EDT, o usuário escolhe um destino com `JFileChooser`. Um destino existente é rejeitado e a extensão CSV é acrescentada se necessário.
2. Em segundo plano, a janela consulta todos os produtos pelo DAO e passa a lista e o destino a `BackupUtils`.
3. O utilitário valida códigos positivos e únicos, ordena uma cópia da lista, escreve em UTF-8 em um temporário no mesmo diretório e publica com `Files.createLink`. O nome definitivo só é criado após o fechamento da gravação. Uma colisão preserva o arquivo existente.
4. O utilitário remove o temporário. Se a limpeza falhar depois da publicação, a interface orienta conferir o destino. Em caso de sucesso, apresenta o caminho e o número de produtos exportados, preservando o estado da tabela e do formulário.

Consulte o [README](../README.md) para a configuração e a [validação](VALIDACAO.md) para a cobertura e os limites.

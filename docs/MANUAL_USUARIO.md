# Manual do usuário

## 1. Inicialização

Configure o banco, as variáveis de ambiente e o driver conforme o [README](../README.md). Abra a aplicação pelo comando com o JAR e o Connector/J no classpath. Na abertura, a janela carrega a listagem geral do estoque.

## 2. Indicadores de estoque

A parte superior mostra o número de produtos cadastrados, o total de unidades e o número de produtos com menos de 10 unidades. Esses indicadores representam todos os produtos, inclusive quando a tabela está filtrada.

## 3. Cadastro de produto

Se houver uma linha selecionada, clique em **Limpar**. O campo **Código** mostrará **Automático**. Digite o nome obrigatório e uma quantidade inteira não negativa, como `0` ou `12`. Clique em **Cadastrar**. O banco gera o código.

## 4. Seleção de produto

Clique em uma linha da tabela. A janela preenche o código, o nome e a quantidade do produto selecionado. O código e o nome ficam bloqueados para edição.

## 5. Atualização de quantidade

Com o produto selecionado, edite apenas **Quantidade em estoque** e clique em **Atualizar**. Zero e a quantidade já cadastrada são aceitos. O nome existente permanece fixo.

## 6. Exclusão com confirmação

Selecione o produto e clique em **Excluir**. Confira o código e o nome no diálogo. Escolha **Sim** para excluir ou **Não** para cancelar. Fechar o diálogo também cancela.

## 7. Limpeza do formulário

Clique em **Limpar** para remover a seleção e voltar ao modo de cadastro. O filtro ativo e os registros do banco são preservados.

## 8. Listagem geral

Clique em **Listar todos** para consultar todos os produtos cadastrados e atualizar a tabela. Use o mesmo botão para recuperar os dados após uma falha de consulta.

## 9. Filtro de estoque baixo

Clique em **Estoque baixo (< 10)**. O filtro inclui quantidades de zero a nove e exclui a quantidade dez. Os indicadores continuam mostrando os totais gerais.

## 10. Geração de backup

1. Clique em **Gerar backup**. O seletor sugere um nome com data e hora.
2. Escolha um diretório existente em um sistema de arquivos que permita links físicos e salve o CSV. A extensão é acrescentada se estiver ausente. Se o destino já existir, escolha outro nome.
3. Confira o caminho e a quantidade exportada no diálogo de sucesso. Mesmo com o filtro de estoque baixo ativo, o backup inclui todos os produtos.

O arquivo é texto UTF-8, com separador ponto e vírgula e cabeçalho `codigo;nome;quantidade`. Os registros estão em ordem de código. Ao abrir em uma planilha, use a função de importação, selecione UTF-8 e ponto e vírgula e importe a coluna `nome` como **texto** para evitar a interpretação de nomes como fórmulas.

## 11. Tratamento de erros

- Se a carga falhar, confira se o MariaDB está em execução e se a configuração do terminal corresponde à instalação. Depois, clique em um dos botões de listagem.
- Se a interface informar que não conseguiu confirmar uma escrita, recarregue a lista e confira o efeito da tentativa anterior antes de repetir. Procure pelo produto recém-cadastrado, confira a quantidade atualizada ou verifique se o registro foi excluído.
- Se uma exportação tiver resultado incerto, confira a existência e o conteúdo do arquivo no destino informado. Uma falha na limpeza do temporário pode ocorrer depois de o CSV completo ter sido publicado. Use outro nome se precisar gerar um segundo arquivo.

## 12. Encerramento

Feche a janela quando a barra de status indicar o término da operação. Se houver uma operação pendente, aguarde a conclusão e solicite o fechamento novamente. Depois de encerrar, remova as variáveis do terminal conforme o [README](../README.md).

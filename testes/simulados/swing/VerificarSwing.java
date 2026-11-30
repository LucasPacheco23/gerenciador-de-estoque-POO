import br.com.estoque.Main;
import br.com.estoque.dao.ProdutoDAO;
import br.com.estoque.view.TelaPrincipal;
import java.awt.Component;
import java.awt.Container;
import java.awt.Rectangle;
import java.awt.Window;
import java.awt.event.WindowEvent;
import java.nio.charset.StandardCharsets;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.Callable;
import java.util.concurrent.FutureTask;
import java.util.concurrent.TimeUnit;
import javax.swing.*;

public class VerificarSwing {
    private record Linha(int codigo, String nome, int quantidade) {}

    private TelaPrincipal tela;
    private int aprovados;
    private int reprovados;

    public static void main(String[] args) throws Exception {
        if (args.length == 1 && args[0].equals("encerramento")) {
            new VerificarSwing().encerrarDuranteEscrita();
            return;
        }
        VerificarSwing suite = new VerificarSwing();
        suite.executar();
        System.out.printf("TOTAL aprovados=%d reprovados=%d não executados=%d%n",
                suite.aprovados, suite.reprovados, 42 - suite.aprovados - suite.reprovados);
        System.exit(suite.reprovados == 0 && suite.aprovados == 42 ? 0 : 1);
    }

    private void executar() {
        caso("A01", false, () -> {
            Main.main(new String[0]);
            aguardar(() -> {
                for (Window janela : Window.getWindows()) {
                    if (janela instanceof TelaPrincipal principal && principal.isShowing()) {
                        tela = principal;
                        return true;
                    }
                }
                return false;
            }, "janela aberta pelo Main");
            igual("Gerenciador de Estoque", edt(() -> tela.getTitle()));
            aguardarPronto();
            return "Main abriu a janela com o título esperado";
        });
        caso("A02", true, () -> {
            igual(originais(), linhas());
            return "4 linhas e códigos 1, 2, 3, 4 em ordem";
        });
        caso("A03", true, () -> {
            igual(List.of("4", "48", "1"), indicadores());
            return "4 produtos, 48 unidades, 1 abaixo de 10";
        });
        caso("A04", true, () -> {
            edt(() -> {
                verificar(estadoCadastro(), "estado inicial de cadastro");
                verificar(botao("Gerar backup").isEnabled(), "backup habilitado após carga");
                return null;
            });
            return "Automático, campos vazios, cadastro habilitado, alterar/excluir desabilitados e backup habilitado";
        });

        invalido("B01", "", "1", "não pode estar em branco");
        invalido("B02", "X".repeat(151), "1", "no máximo 150");
        invalido("B03", "Teste", "", "Informe a quantidade em estoque");
        invalido("B04", "Teste", "-1", "não pode ser negativa");
        invalido("B05", "Teste", "2.5", "quantidade inteira");
        invalido("B06", "Teste", "abc", "quantidade inteira");
        invalido("B07", "Teste", "2147483648", "quantidade inteira");
        caso("B08", true, () -> {
            formulario("  Temporário  ", "9");
            clicar("Cadastrar");
            aguardarPronto();
            igual(new Linha(5, "Temporário", 9), linha(5));
            igual(List.of("5", "57", "2"), indicadores());
            igual(1, ProdutoDAO.escritas());
            verificar(edt(this::estadoCadastro), "formulário limpo depois do cadastro");
            verificar(status().contains("cadastrado com sucesso"), "status de cadastro");
            return "código 5, nome normalizado, quantidade 9, indicadores 5/57/2 e formulário limpo";
        });

        caso("C01", true, () -> {
            selecionar(3);
            igual(List.of("3", "Monitor", "3"), campos());
            edt(() -> {
                verificar(!botao("Cadastrar").isEnabled() && botao("Atualizar").isEnabled()
                        && botao("Excluir").isEnabled(), "botões com seleção");
                return null;
            });
            return "seleção carregou 3/Monitor/3 e habilitou Atualizar e Excluir";
        });
        caso("C02", true, () -> {
            selecionar(3);
            edt(() -> {
                verificar(!campo("campoCodigo").isEditable() && !campo("campoNome").isEditable()
                        && campo("campoQuantidade").isEditable(), "editabilidade com seleção");
                return null;
            });
            return "código e nome bloqueados; quantidade editável";
        });
        atualizar("C03", 7, List.of("5", "55", "2"));
        atualizar("C04", 4, List.of("5", "52", "2"));
        atualizar("C05", 0, List.of("5", "48", "2"));
        caso("C06", true, () -> {
            edt(() -> {
                tabela().getRowSorter().toggleSortOrder(0);
                verificar((int) tabela().getValueAt(0, 0) == 4, "código 4 na primeira linha");
                tabela().setRowSelectionInterval(0, 0);
                return null;
            });
            igual(List.of("4", "Cabo HDMI", "10"), campos());
            return "primeira linha em ordem decrescente selecionou código 4, Cabo HDMI";
        });

        caso("D01", true, () -> {
            filtrar("Estoque baixo (< 10)");
            igual(1, linhas().size());
            filtrar("Listar todos");
            igual(originais(), linhas());
            return "troca de Estoque baixo para Listar todos restaurou as 4 linhas";
        });
        limite("D02", 0, true);
        limite("D03", 9, true);
        limite("D04", 10, false);
        caso("D05", true, () -> {
            int codigo = temporario(9);
            selecionar(codigo);
            dialogo("Excluir", JOptionPane.NO_OPTION, "Excluir o produto", "Temporário");
            igual(0, ProdutoDAO.escritas());
            igual(9, linha(codigo).quantidade());
            return "Não encerrou o diálogo e preservou o temporário; 0 chamadas de escrita";
        });
        caso("D06", true, () -> {
            int codigo = temporario(9);
            filtrar("Estoque baixo (< 10)");
            selecionar(codigo);
            dialogo("Excluir", JOptionPane.YES_OPTION, "Excluir o produto " + codigo, "Temporário");
            aguardarPronto();
            igual(null, linha(codigo));
            igual(1, ProdutoDAO.escritas());
            igual(List.of(new Linha(3, "Monitor", 3)), linhas());
            igual(List.of("4", "48", "1"), indicadores());
            verificar(status().contains("excluído com sucesso"), "status da exclusão");
            return "Sim removeu o temporário, manteve o filtro e restaurou indicadores 4/48/1";
        });
        caso("D07", true, () -> {
            filtrar("Estoque baixo (< 10)");
            selecionar(3);
            List<Linha> antes = linhas();
            clicar("Limpar");
            verificar(edt(this::estadoCadastro), "formulário limpo");
            igual(antes, linhas());
            igual(0, ProdutoDAO.escritas());
            igual("Filtro: Estoque baixo", rotulo("filtroExibido"));
            return "seleção e campos limpos, filtro mantido, 0 escritas";
        });
        caso("D08", true, () -> {
            var antes = ProdutoDAO.snapshot();
            formulario("Temporário", "9");
            clicar("Cadastrar");
            aguardarPronto();
            selecionar(5);
            edt(() -> { campo("campoQuantidade").setText("0"); return null; });
            clicar("Atualizar");
            aguardarPronto();
            selecionar(5);
            dialogo("Excluir", JOptionPane.YES_OPTION, "Temporário");
            aguardarPronto();
            igual(antes, ProdutoDAO.snapshot());
            igual(originais(), linhas());
            igual(3, ProdutoDAO.escritas());
            return "snapshot dos quatro originais idêntico após cadastrar, atualizar e excluir apenas o temporário";
        });

        caso("E01", true, () -> {
            edt(() -> {
                tela.setSize(tela.getMinimumSize());
                tela.validate();
                igual(760, tela.getWidth());
                igual(600, tela.getHeight());
                for (String texto : List.of("Cadastrar", "Atualizar", "Excluir", "Limpar",
                        "Listar todos", "Estoque baixo (< 10)", "Gerar backup")) {
                    JButton botao = botao(texto);
                    verificar(botao.getWidth() >= botao.getPreferredSize().width
                            && botao.getVisibleRect().equals(new Rectangle(botao.getSize())), texto);
                }
                for (String nome : List.of("campoCodigo", "campoNome", "campoQuantidade",
                        "totalProdutos", "totalUnidades", "totalBaixo", "status")) {
                    JComponent componente = campoPrivado(nome);
                    verificar(componente.getWidth() > 0 && componente.getHeight() > 0
                            && componente.getVisibleRect().equals(new Rectangle(componente.getSize())), nome);
                }
                verificar(tabela().getParent().getHeight() > 0, "área da tabela");
                return null;
            });
            return "760 × 600, ações, campos, indicadores, status e área da tabela visíveis";
        });
        caso("E02", true, () -> {
            ProdutoDAO.removerExternamente(3);
            ProdutoDAO.falharConsulta = true;
            dialogo("Listar todos", JOptionPane.OK_OPTION, "Verifique a conexão");
            aguardarPronto();
            bloquearEscritas();
            igual(List.of(), linhas());
            igual(List.of("—", "—", "—"), indicadores());
            filtrar("Listar todos");
            igual(null, linha(3));
            igual(List.of("3", "45", "0"), indicadores());
            verificar(edt(this::estadoCadastro), "cadastro restaurado");
            return "painel limpo e escritas bloqueadas até recarregar";
        });
        caso("E03", true, () -> {
            ProdutoDAO.Pausa pausa = new ProdutoDAO.Pausa();
            ProdutoDAO.pausarEscrita = pausa;
            try {
                formulario("Temporário", "9");
                clicar("Cadastrar");
                verificar(pausa.iniciou().await(5, TimeUnit.SECONDS), "escrita pendente");
                edt(() -> {
                    for (String texto : List.of("Cadastrar", "Atualizar", "Excluir", "Limpar",
                            "Listar todos", "Estoque baixo (< 10)")) {
                        verificar(!botao(texto).isEnabled(), texto + " deve estar bloqueado");
                    }
                    verificar(!tabela().isEnabled() && !campo("campoNome").isEditable()
                            && !campo("campoQuantidade").isEditable(), "tabela e campos bloqueados");
                    botao("Cadastrar").doClick(0);
                    return null;
                });
                igual(0, ProdutoDAO.escritas());
            } finally {
                pausa.liberar().countDown();
            }
            aguardarPronto();
            igual(1, ProdutoDAO.escritas());
            verificar(edt(this::estadoCadastro), "controles restaurados");
            return "campos e ações bloqueados, clique duplicado ignorado, uma escrita concluída";
        });
        caso("E04", true, () -> {
            int codigo = temporario(9);
            selecionar(codigo);
            formulario("Temporário", "8");
            ProdutoDAO.removerExternamente(codigo);
            dialogo("Atualizar", JOptionPane.OK_OPTION, "Produto não encontrado");
            aguardarPronto();
            igual("8", campos().get(2));
            igual(1, ProdutoDAO.escritas());
            filtrar("Listar todos");
            igual(null, linha(codigo));
            return "DAO retornou false; diálogo, quantidade digitada preservada e lista corrigida após consulta";
        });
        caso("E05", true, () -> {
            ProdutoDAO.falharAposEscrita = true;
            formulario("Temporário", "9");
            dialogo("Cadastrar", JOptionPane.OK_OPTION, "Produto cadastrado com sucesso", "Falha ao recarregar");
            aguardarPronto();
            igual(0, linhas().size());
            igual(List.of("—", "—", "—"), indicadores());
            igual(1, ProdutoDAO.escritas());
            filtrar("Listar todos");
            igual(new Linha(5, "Temporário", 9), linha(5));
            igual(1, ProdutoDAO.escritas());
            return "escrita concluída uma vez; painel limpo após falha; consulta recuperou sem repetir a escrita";
        });
        caso("E06", false, () -> {
            String java = Path.of(System.getProperty("java.home"), "bin", "java.exe").toString();
            Process filho = new ProcessBuilder(java, "-cp", System.getProperty("java.class.path"),
                    "VerificarSwing", "encerramento").redirectErrorStream(true).start();
            try {
                verificar(filho.waitFor(18, TimeUnit.SECONDS), "prazo da JVM filha");
                igual(0, filho.exitValue());
                String saida = new String(filho.getInputStream().readAllBytes(), StandardCharsets.UTF_8);
                verificar(saida.contains("ABERTA_DURANTE_ESCRITA") && saida.contains("FECHADA_APOS_ESCRITA=1"),
                        "evidência do fechamento: " + saida.strip());
                return "JVM filha permaneceu aberta durante a escrita e saiu após novo pedido";
            } finally {
                if (filho.isAlive()) {
                    filho.destroyForcibly();
                }
            }
        });
        caso("F01", true, () -> {
            var pausa = iniciarEscritaPendente();
            try {
                fechar();
                fechar();
                verificar(edt(() -> tela.isShowing() && painelDeDialogo() == null), "janela aberta sem diálogo");
                verificar(status().contains("Operação pendente"), "aviso de operação");
                igual(0, ProdutoDAO.escritas());
            } finally {
                pausa.liberar().countDown();
            }
            aguardarPronto();
            return "dois pedidos mantiveram janela aberta e aviso no status, sem diálogo";
        });
        caso("F02", true, () -> {
            verificarEncerramento();
            return "novo pedido após uma escrita concluída fechou a janela";
        });
        caso("F03", true, () -> {
            var antes = ProdutoDAO.snapshot();
            cadastrarComExcecao(false);
            igual(antes, ProdutoDAO.snapshot());
            igual(List.of("Automático", "Temporário", "9"), campos());
            igual(1, ProdutoDAO.escritas());
            return "exceção antes da alteração; snapshot e campos preservados, resultado incerto";
        });
        caso("F04", true, () -> {
            cadastrarComExcecao(true);
            igual(new ProdutoDAO.Registro(5, "Temporário", 9), ProdutoDAO.snapshot().getLast());
            igual(1, ProdutoDAO.escritas());
            return "inserção efetuada antes da exceção; mensagem de resultado incerto";
        });
        caso("F05", true, () -> {
            cadastrarComExcecao(true);
            igual(List.of(1, 0), ProdutoDAO.contagemConsultas());
            filtrar("Listar todos");
            igual(new Linha(5, "Temporário", 9), linha(5));
            igual(1, ProdutoDAO.escritas());
            igual(5, ProdutoDAO.snapshot().size());
            return "uma chamada de escrita e um temporário antes e depois da reconciliação";
        });
        caso("F06", true, () -> {
            cadastrarComExcecao(false);
            bloquearEscritas();
            ProdutoDAO.falharConsulta = true;
            dialogo("Listar todos", JOptionPane.OK_OPTION, "resultado da escrita continua incerto");
            aguardarPronto();
            bloquearEscritas();
            edt(() -> { botao("Cadastrar").doClick(0); return null; });
            igual(1, ProdutoDAO.escritas());
            return "as três escritas bloquearam; nova falha de consulta manteve o bloqueio";
        });
        caso("F07", true, () -> {
            selecionar(3);
            edt(() -> { campo("campoQuantidade").setText("8"); return null; });
            ProdutoDAO.lancarAntesDeEscrever = true;
            dialogo("Atualizar", JOptionPane.OK_OPTION, "confirmar o resultado");
            aguardarPronto();
            igual("8", campos().getLast());
            bloquearEscritas();
            filtrar("Listar todos");
            verificar(edt(this::estadoCadastro), "cadastro restaurado sem seleção");
            verificar(status().contains("Verifique a alteração anterior"), "orientação após recarga");
            igual(new Linha(3, "Monitor", 3), linha(3));
            return "consulta restaurou cadastro sem seleção obsoleta e orientou conferir a alteração";
        });
        caso("F08", true, () -> {
            ProdutoDAO.falharConsulta = true;
            dialogo("Estoque baixo (< 10)", JOptionPane.OK_OPTION, "Dados desatualizados");
            aguardarPronto();
            verificar(status().contains("Dados desatualizados"), "aviso no status");
            igual(List.of(), linhas());
            igual(List.of("—", "—", "—"), indicadores());
            bloquearEscritas();
            return "aviso no diálogo e no status, tabela vazia, indicadores indisponíveis";
        });
        caso("F09", true, () -> {
            igual(List.of(1, 0), ProdutoDAO.contagemConsultas());
            filtrar("Estoque baixo (< 10)");
            igual(List.of(2, 0), ProdutoDAO.contagemConsultas());
            igual(List.of(new Linha(3, "Monitor", 3)), linhas());
            igual(List.of("4", "48", "1"), indicadores());
            filtrar("Listar todos");
            igual(List.of(3, 0), ProdutoDAO.contagemConsultas());
            filtrar("Estoque baixo (< 10)");
            formulario("Temporário", "9");
            clicar("Cadastrar");
            aguardarPronto();
            igual(List.of(5, 0), ProdutoDAO.contagemConsultas());
            igual(List.of(new Linha(3, "Monitor", 3), new Linha(5, "Temporário", 9)), linhas());
            igual(List.of("5", "57", "2"), indicadores());
            return "cinco carregamentos: cinco listarTodos, zero listarEstoqueBaixo";
        });
        caso("F10", true, () -> {
            int zero = ProdutoDAO.adicionar("Zero", 0);
            int nove = ProdutoDAO.adicionar("Nove", 9);
            ProdutoDAO.adicionar("Dez", 10);
            filtrar("Estoque baixo (< 10)");
            igual(List.of(new Linha(3, "Monitor", 3), new Linha(zero, "Zero", 0),
                    new Linha(nove, "Nove", 9)), linhas());
            igual(List.of("7", "67", "3"), indicadores());
            return "0 e 9 incluídos, 10 excluído; indicadores 7/67/3";
        });
    }

    private void encerrarDuranteEscrita() throws Exception {
        ProdutoDAO.reiniciar();
        abrir();
        verificarEncerramento();
    }

    private void verificarEncerramento() throws Exception {
        var pausa = iniciarEscritaPendente();
        try {
            fechar();
            verificar(edt(() -> tela.isShowing()), "janela aberta durante escrita");
            igual(0, ProdutoDAO.escritas());
            System.out.println("ABERTA_DURANTE_ESCRITA");
        } finally {
            pausa.liberar().countDown();
        }
        aguardarPronto();
        igual(1, ProdutoDAO.escritas());
        fechar();
        verificar(edt(() -> !tela.isDisplayable()), "janela fechada após escrita");
        System.out.println("FECHADA_APOS_ESCRITA=1");
    }

    private ProdutoDAO.Pausa iniciarEscritaPendente() throws Exception {
        var pausa = new ProdutoDAO.Pausa();
        ProdutoDAO.pausarEscrita = pausa;
        formulario("Temporário", "9");
        clicar("Cadastrar");
        verificar(pausa.iniciou().await(5, TimeUnit.SECONDS), "escrita iniciou");
        return pausa;
    }

    private void fechar() throws Exception {
        edt(() -> {
            tela.dispatchEvent(new WindowEvent(tela, WindowEvent.WINDOW_CLOSING));
            return null;
        });
    }

    private void cadastrarComExcecao(boolean depoisDeInserir) throws Exception {
        ProdutoDAO.lancarAntesDeEscrever = !depoisDeInserir;
        ProdutoDAO.lancarDepoisDeInserir = depoisDeInserir;
        formulario("Temporário", "9");
        dialogo("Cadastrar", JOptionPane.OK_OPTION, "confirmar o resultado da escrita",
                "verifique se a alteração foi efetivada");
        aguardarPronto();
    }

    private void bloquearEscritas() throws Exception {
        verificar(edt(() -> !botao("Cadastrar").isEnabled() && !botao("Atualizar").isEnabled()
                && !botao("Excluir").isEnabled() && botao("Listar todos").isEnabled()
                && botao("Estoque baixo (< 10)").isEnabled()), "escritas bloqueadas e consultas disponíveis");
    }

    private void invalido(String id, String nome, String quantidade, String mensagem) {
        caso(id, true, () -> {
            formulario(nome, quantidade);
            dialogo("Cadastrar", JOptionPane.OK_OPTION, mensagem);
            igual(List.of("Automático", nome, quantidade), campos());
            igual(0, ProdutoDAO.escritas());
            igual(originais(), linhas());
            return "aviso «" + mensagem + "», campos preservados e 0 escritas";
        });
    }

    private void atualizar(String id, int quantidade, List<String> totais) {
        caso(id, true, () -> {
            int codigo = temporario(4);
            filtrar("Estoque baixo (< 10)");
            selecionar(codigo);
            edt(() -> { campo("campoQuantidade").setText(Integer.toString(quantidade)); return null; });
            clicar("Atualizar");
            aguardarPronto();
            igual(new Linha(codigo, "Temporário", quantidade), linha(codigo));
            igual(totais, indicadores());
            igual("Filtro: Estoque baixo", rotulo("filtroExibido"));
            igual(1, ProdutoDAO.escritas());
            verificar(edt(this::estadoCadastro), "seleção limpa");
            verificar(status().contains("Quantidade atualizada com sucesso"), "status da atualização");
            return "quantidade " + quantidade + ", indicadores " + totais + ", filtro mantido e seleção limpa";
        });
    }

    private void limite(String id, int quantidade, boolean presente) {
        caso(id, true, () -> {
            int codigo = temporario(quantidade);
            List<String> totais = indicadores();
            filtrar("Estoque baixo (< 10)");
            List<Linha> esperado = new ArrayList<>(List.of(new Linha(3, "Monitor", 3)));
            if (presente) {
                esperado.add(new Linha(codigo, "Temporário", quantidade));
            }
            igual(esperado, linhas());
            igual(totais, indicadores());
            return "quantidade " + quantidade + (presente ? " presente" : " ausente")
                    + " no filtro, indicadores completos preservados";
        });
    }

    private void caso(String id, boolean abrir, Callable<String> teste) {
        try {
            ProdutoDAO.reiniciar();
            if (abrir) {
                abrir();
            }
            String observacao = teste.call();
            aprovados++;
            System.out.println(id + " APROVADO | " + observacao);
        } catch (Throwable erro) {
            reprovados++;
            System.out.println(id + " REPROVADO | " + erro);
        } finally {
            try {
                edt(() -> {
                    for (Window janela : Window.getWindows()) {
                        janela.dispose();
                    }
                    tela = null;
                    return null;
                });
            } catch (Exception erro) {
                throw new IllegalStateException("A EDT não respondeu à limpeza do cenário", erro);
            }
        }
    }

    private void abrir() throws Exception {
        edt(() -> {
            tela = new TelaPrincipal();
            tela.setVisible(true);
            return null;
        });
        aguardarPronto();
    }

    private void aguardarPronto() throws Exception {
        aguardar(() -> !(Boolean) campoPrivado("ocupado"), "SwingWorker concluir");
    }

    private void filtrar(String botao) throws Exception {
        clicar(botao);
        aguardarPronto();
    }

    private int temporario(int quantidade) throws Exception {
        int codigo = ProdutoDAO.adicionar("Temporário", quantidade);
        filtrar("Listar todos");
        return codigo;
    }

    private void formulario(String nome, String quantidade) throws Exception {
        edt(() -> {
            campo("campoNome").setText(nome);
            campo("campoQuantidade").setText(quantidade);
            return null;
        });
    }

    private List<String> campos() throws Exception {
        return edt(() -> List.of(campo("campoCodigo").getText(), campo("campoNome").getText(),
                campo("campoQuantidade").getText()));
    }

    private boolean estadoCadastro() throws Exception {
        return campo("campoCodigo").getText().equals("Automático")
                && campo("campoNome").getText().isEmpty() && campo("campoQuantidade").getText().isEmpty()
                && !campo("campoCodigo").isEditable() && campo("campoNome").isEditable()
                && campo("campoQuantidade").isEditable() && tabela().getSelectedRow() == -1
                && botao("Cadastrar").isEnabled() && !botao("Atualizar").isEnabled()
                && !botao("Excluir").isEnabled();
    }

    private List<String> indicadores() throws Exception {
        return edt(() -> List.of(textoRotulo("totalProdutos"), textoRotulo("totalUnidades"),
                textoRotulo("totalBaixo")));
    }

    private String status() throws Exception {
        return rotulo("status");
    }

    private String rotulo(String nome) throws Exception {
        return edt(() -> textoRotulo(nome));
    }

    private String textoRotulo(String nome) throws Exception {
        return this.<JLabel>campoPrivado(nome).getText();
    }

    private List<Linha> linhas() throws Exception {
        return edt(() -> {
            List<Linha> linhas = new ArrayList<>();
            JTable tabela = tabela();
            for (int i = 0; i < tabela.getRowCount(); i++) {
                linhas.add(new Linha((int) tabela.getValueAt(i, 0), (String) tabela.getValueAt(i, 1),
                        (int) tabela.getValueAt(i, 2)));
            }
            return linhas;
        });
    }

    private Linha linha(int codigo) throws Exception {
        return linhas().stream().filter(linha -> linha.codigo() == codigo).findFirst().orElse(null);
    }

    private List<Linha> originais() {
        return List.of(new Linha(1, "Teclado", 15), new Linha(2, "Mouse", 20),
                new Linha(3, "Monitor", 3), new Linha(4, "Cabo HDMI", 10));
    }

    private void selecionar(int codigo) throws Exception {
        edt(() -> {
            JTable tabela = tabela();
            for (int i = 0; i < tabela.getRowCount(); i++) {
                if ((int) tabela.getValueAt(i, 0) == codigo) {
                    tabela.setRowSelectionInterval(i, i);
                    return null;
                }
            }
            throw new AssertionError("Código ausente da tabela: " + codigo);
        });
    }

    private void clicar(String texto) throws Exception {
        edt(() -> {
            JButton botao = botao(texto);
            verificar(botao.isEnabled(), texto + " habilitado");
            botao.doClick(0);
            return null;
        });
    }

    private void dialogo(String texto, int resposta, String... esperados) throws Exception {
        FutureTask<Void> clique = new FutureTask<>(() -> {
            botao(texto).doClick(0);
            return null;
        });
        SwingUtilities.invokeLater(clique);
        aguardar(() -> painelDeDialogo() != null, "diálogo de " + texto);
        String mensagem = edt(() -> {
            JOptionPane painel = painelDeDialogo();
            Object conteudo = painel.getMessage();
            painel.setValue(resposta);
            return conteudo instanceof JTextArea area ? area.getText() : conteudo.toString();
        });
        clique.get(5, TimeUnit.SECONDS);
        for (String esperado : esperados) {
            verificar(mensagem.contains(esperado), "Mensagem esperada: " + esperado + " | obtida: " + mensagem);
        }
    }

    private JOptionPane painelDeDialogo() {
        for (Window janela : Window.getWindows()) {
            if (janela instanceof JDialog dialogo && dialogo.isShowing()) {
                return buscar(dialogo, JOptionPane.class, null);
            }
        }
        return null;
    }

    private JButton botao(String texto) {
        JButton encontrado = buscar(tela, JButton.class, texto);
        verificar(encontrado != null, "botão " + texto);
        return encontrado;
    }

    private JTable tabela() throws Exception {
        return campoPrivado("tabela");
    }

    private JTextField campo(String nome) throws Exception {
        return campoPrivado(nome);
    }

    @SuppressWarnings("unchecked")
    private <T> T campoPrivado(String nome) throws Exception {
        var campo = TelaPrincipal.class.getDeclaredField(nome);
        campo.setAccessible(true);
        return (T) campo.get(tela);
    }

    private static <T extends Component> T buscar(Component componente, Class<T> tipo, String texto) {
        if (tipo.isInstance(componente)
                && (texto == null || componente instanceof JButton botao && texto.equals(botao.getText()))) {
            return tipo.cast(componente);
        }
        if (componente instanceof Container grupo) {
            for (Component filho : grupo.getComponents()) {
                T encontrado = buscar(filho, tipo, texto);
                if (encontrado != null) {
                    return encontrado;
                }
            }
        }
        return null;
    }

    private static <T> T edt(Callable<T> tarefa) throws Exception {
        FutureTask<T> futuro = new FutureTask<>(tarefa);
        SwingUtilities.invokeLater(futuro);
        return futuro.get(5, TimeUnit.SECONDS);
    }

    private static void aguardar(Callable<Boolean> condicao, String descricao) throws Exception {
        long limite = System.nanoTime() + TimeUnit.SECONDS.toNanos(6);
        while (System.nanoTime() < limite) {
            if (edt(condicao)) {
                return;
            }
            Thread.sleep(20);
        }
        throw new AssertionError("Tempo limite: " + descricao);
    }

    private static void igual(Object esperado, Object obtido) {
        verificar(java.util.Objects.equals(esperado, obtido),
                "Esperado=" + esperado + ", observado=" + obtido);
    }

    private static void verificar(boolean condicao, String mensagem) {
        if (!condicao) {
            throw new AssertionError(mensagem);
        }
    }
}

import br.com.estoque.Main;
import br.com.estoque.dao.ProdutoDAO;
import br.com.estoque.database.Conexao;
import br.com.estoque.model.Produto;
import br.com.estoque.view.TelaPrincipal;
import java.awt.Component;
import java.awt.Container;
import java.awt.Window;
import java.awt.event.WindowEvent;
import java.io.File;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.UUID;
import java.util.concurrent.Callable;
import java.util.concurrent.FutureTask;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.TimeoutException;
import javax.swing.JButton;
import javax.swing.JDialog;
import javax.swing.JLabel;
import javax.swing.JOptionPane;
import javax.swing.JTable;
import javax.swing.JTextArea;
import javax.swing.JTextField;
import javax.swing.SwingUtilities;
import javax.swing.Timer;

public class VerificarIntegracaoSwing {
    private static final String URL = "jdbc:mariadb://127.0.0.1:3307/gerenciador_estoque";
    private static final int TOTAL = 24;
    private static final int PRAZO = 12;

    private record Registro(int codigo, String nome, int quantidade) {}

    private static final List<Registro> ORIGINAIS = List.of(
            new Registro(1, "Teclado", 15), new Registro(2, "Mouse", 20),
            new Registro(3, "Monitor", 3), new Registro(4, "Cabo HDMI", 10));

    private static final class Falha extends Exception {
        Falha(String mensagem) {
            super(mensagem);
        }
    }

    private final ProdutoDAO dao = new ProdutoDAO();
    private final String nome = "TESTE_INTEGRACAO_SWING_" + UUID.randomUUID();
    private volatile TelaPrincipal tela;
    private String etapa = "Pré-condições";
    private int aprovados;
    private int codigo;
    private volatile boolean cadastroEnviado;
    private List<Registro> inicial;
    private List<Registro> ultimoSnapshot;

    public static void main(String[] args) {
        boolean verificarClasspath = args.length == 1 && args[0].equals("--verificar-classpath");
        if (args.length != 0 && !verificarClasspath) {
            System.err.println("Argumento desconhecido. Integração não iniciada.");
            System.exit(2);
        }
        try {
            validarClasspath();
            if (verificarClasspath) {
                System.out.println("Classpath validado. Nenhuma conexão JDBC aberta.");
                return;
            }
            validarAmbiente();
        } catch (Exception | LinkageError erro) {
            System.err.println("Pré-condições interrompidas: " + mensagemSegura(erro));
            resumo(0, 0);
            System.exit(2);
        }

        VerificarIntegracaoSwing suite = new VerificarIntegracaoSwing();
        try {
            suite.executar();
            resumo(suite.aprovados, 0);
            System.exit(0);
        } catch (Exception | LinkageError erro) {
            System.err.println(suite.etapa + " interrompido: " + mensagemSegura(erro));
            resumo(suite.aprovados, suite.etapa.equals("Pré-condições") ? 0 : 1);
            suite.relatarFalha();
        }
    }

    private static void validarClasspath() throws Exception {
        String[] entradas = System.getProperty("java.class.path")
                .split(java.util.regex.Pattern.quote(File.pathSeparator), -1);
        exigir(entradas.length == 3, "São esperadas três entradas no classpath.");
        Path testes = Path.of("target/testes-integracao-swing/classes").toRealPath();
        Path app = Path.of("target/classes").toRealPath();
        exigir(Path.of(entradas[0]).toRealPath().equals(testes)
                        && Path.of(entradas[1]).toRealPath().equals(app),
                "Use as classes da suíte seguidas das classes reais.");
        ClassLoader carregador = VerificarIntegracaoSwing.class.getClassLoader();
        origem(VerificarIntegracaoSwing.class, testes);
        for (Class<?> tipo : List.of(Main.class, TelaPrincipal.class, Produto.class,
                ProdutoDAO.class, Conexao.class)) {
            origem(tipo, app);
        }
        Path driver = Path.of(entradas[2]).toRealPath();
        exigir(driver.getFileName().toString().equals("mariadb-java-client-3.5.6.jar"),
                "É necessário o MariaDB Connector/J 3.5.6.");
        origem(Class.forName("org.mariadb.jdbc.Driver", false, carregador), driver);
    }

    private static void origem(Class<?> tipo, Path esperada) throws Exception {
        var fonte = tipo.getProtectionDomain().getCodeSource();
        exigir(fonte != null && Path.of(fonte.getLocation().toURI()).toRealPath().equals(esperada),
                "Origem incorreta para " + tipo.getName());
        System.out.println(tipo.getName() + " -> " + esperada);
    }

    private static void validarAmbiente() throws Falha {
        exigir(URL.equals(System.getenv("ESTOQUE_DB_URL")), "A URL JDBC difere da URL esperada.");
        exigir("estoque_app".equals(System.getenv("ESTOQUE_DB_USER")), "O usuário esperado é estoque_app.");
        String senha = System.getenv("ESTOQUE_DB_PASSWORD");
        exigir(senha != null && !senha.isBlank(), "ESTOQUE_DB_PASSWORD precisa estar disponível.");
    }

    private void executar() throws Exception {
        inicial = lerBanco();
        System.out.println("Snapshot inicial: " + inicial);
        exigir(inicial.equals(ORIGINAIS), "O banco precisa conter exatamente os quatro registros esperados.");
        System.out.println("Nome exclusivo desta execução: " + nome);

        caso("A01", () -> {
            edt(() -> {
                tela = new TelaPrincipal();
                tela.setVisible(true);
                return null;
            });
            aguardarOcioso();
            exigir(edt(() -> tela.isShowing()
                            && campo("produtoDAO", ProdutoDAO.class).getClass() == ProdutoDAO.class),
                    "Janela ou DAO real não confirmado.");
        });
        caso("A02", () -> exigir(linhas().equals(inicial), "Listagem inicial divergente."));
        caso("A03", () -> indicadores("4", "48", "1"));
        caso("B01", () -> validarEntrada("", "12", "não pode estar em branco"));
        caso("B02", () -> validarEntrada(nome, "-1", "não pode ser negativa"));
        caso("B03", () -> {
            conferirBanco(0, false);
            edt(() -> {
                preencherCadastro(nome, "12");
                cadastroEnviado = true;
                clicar("cadastrar");
                return null;
            });
            sucesso("Produto cadastrado com sucesso.");
        });
        caso("B04", () -> {
            List<Registro> dados = lerBanco();
            List<Registro> encontrados = dados.stream().filter(item -> item.nome().equals(nome)).toList();
            exigir(encontrados.size() == 1, "Temporário ausente ou duplicado.");
            int gerado = encontrados.getFirst().codigo();
            exigir(gerado > 0 && inicial.stream().noneMatch(item -> item.codigo() == gerado),
                    "Código gerado inválido ou pertencente a um original.");
            codigo = gerado;
            exigir(dados.equals(esperados(12, true)) && linhas().equals(dados),
                    "A persistência ou a tabela divergiu do cadastro esperado.");
            System.out.println("Código confirmado do temporário: " + codigo);
        });
        caso("B05", () -> indicadores("5", "60", "1"));

        caso("C01", () -> edt(() -> {
            selecionarTemporario(12);
            conferirCampos(12);
            return null;
        }));
        caso("C02", () -> edt(() -> {
            exigir(!texto("campoCodigo").isEditable() && !texto("campoNome").isEditable()
                    && texto("campoQuantidade").isEditable(), "Editabilidade incorreta após seleção.");
            return null;
        }));
        caso("C03", () -> atualizar(12, 25));
        caso("C04", () -> atualizar(25, 25));
        caso("C05", () -> atualizar(25, 0));

        caso("D01", () -> {
            listar("listarBaixo", "Filtro: Estoque baixo");
            conferirTabelaFiltrada(0);
        });
        caso("D02", () -> {
            atualizar(0, 9);
            conferirTabelaFiltrada(9);
        });
        caso("D03", () -> {
            atualizar(9, 10);
            conferirTabelaFiltrada(10);
        });
        caso("D04", () -> {
            indicadores("5", "58", "1");
            listar("listarTodos", "Filtro: Listar todos");
            indicadores("5", "58", "1");
            listar("listarBaixo", "Filtro: Estoque baixo");
            indicadores("5", "58", "1");
        });
        caso("D05", () -> {
            listar("listarTodos", "Filtro: Listar todos");
            exigir(linhas().equals(esperados(10, true)), "Listagem completa divergente.");
        });

        caso("E01", () -> excluir(JOptionPane.NO_OPTION));
        caso("E02", () -> excluir(JOptionPane.YES_OPTION));
        caso("E03", () -> {
            List<Registro> dados = lerBanco();
            exigir(dados.stream().noneMatch(item -> item.codigo() == codigo || item.nome().equals(nome)),
                    "O código ou o nome do temporário ainda existe.");
        });
        caso("E04", () -> {
            List<Registro> fim = lerBanco();
            System.out.println("Snapshot final: " + fim);
            exigir(fim.equals(inicial) && linhas().equals(inicial), "Os registros finais divergiram do snapshot.");
        });
        caso("E05", () -> indicadores("4", "48", "1"));
        caso("E06", () -> edt(() -> {
            tela.dispatchEvent(new WindowEvent(tela, WindowEvent.WINDOW_CLOSING));
            exigir(!tela.isDisplayable(), "A janela não fechou normalmente.");
            return null;
        }));
    }

    private void caso(String id, Acao acao) throws Exception {
        etapa = id;
        acao.executar();
        aprovados++;
        System.out.println(id + " APROVADO");
    }

    @FunctionalInterface
    private interface Acao {
        void executar() throws Exception;
    }

    private void validarEntrada(String nomeDigitado, String quantidade, String aviso) throws Exception {
        conferirBanco(0, false);
        dialogo(() -> {
            preencherCadastro(nomeDigitado, quantidade);
            clicar("cadastrar");
        }, JOptionPane.OK_OPTION, false, aviso);
        aguardarOcioso();
        conferirBanco(0, false);
    }

    private void atualizar(int quantidadeAnterior, int quantidadeNova) throws Exception {
        conferirBanco(quantidadeAnterior, true);
        edt(() -> {
            selecionarTemporario(quantidadeAnterior);
            conferirCampos(quantidadeAnterior);
            texto("campoQuantidade").setText(Integer.toString(quantidadeNova));
            clicar("atualizar");
            return null;
        });
        sucesso("Quantidade atualizada com sucesso.");
        conferirBanco(quantidadeNova, true);
    }

    private void excluir(int resposta) throws Exception {
        conferirBanco(10, true);
        dialogo(() -> {
            selecionarTemporario(10);
            conferirCampos(10);
            clicar("excluir");
        }, resposta, true, "Excluir o produto " + codigo + " (“" + nome + "”)?");
        if (resposta == JOptionPane.YES_OPTION) {
            sucesso("Produto excluído com sucesso.");
        } else {
            aguardarOcioso();
            conferirBanco(10, true);
        }
    }

    private void selecionarTemporario(int quantidade) throws Exception {
        JTable tabela = campo("tabela", JTable.class);
        Registro esperado = new Registro(codigo, nome, quantidade);
        exigir(codigo > 0 && inicial.stream().noneMatch(item -> item.codigo() == codigo),
                "Identidade do temporário ainda não confirmada.");
        for (int linha = 0; linha < tabela.getRowCount(); linha++) {
            if (registro(tabela, linha).equals(esperado)) {
                tabela.setRowSelectionInterval(linha, linha);
                return;
            }
        }
        throw new Falha("O temporário não foi localizado na tabela com código, nome e quantidade esperados.");
    }

    private void conferirCampos(int quantidade) throws Exception {
        exigir(texto("campoCodigo").getText().equals(Integer.toString(codigo))
                && texto("campoNome").getText().equals(nome)
                && texto("campoQuantidade").getText().equals(Integer.toString(quantidade)),
                "Campos do registro selecionado divergentes.");
    }

    private void preencherCadastro(String nomeDigitado, String quantidade) throws Exception {
        exigir(campo("tabela", JTable.class).getSelectedRow() == -1
                        && texto("campoCodigo").getText().equals("Automático"),
                "A tela não está no modo de cadastro.");
        texto("campoNome").setText(nomeDigitado);
        texto("campoQuantidade").setText(quantidade);
    }

    private void clicar(String nomeCampo) throws Exception {
        JButton botao = campo(nomeCampo, JButton.class);
        exigir(botao.isEnabled(), "Botão indisponível: " + nomeCampo);
        botao.doClick(0);
    }

    private void sucesso(String esperado) throws Exception {
        aguardarOcioso();
        String status = edt(() -> campo("status", JLabel.class).getText());
        exigir(status.equals(esperado), "A interface não confirmou o sucesso esperado: " + esperado);
    }

    private void listar(String botao, String filtro) throws Exception {
        edt(() -> { clicar(botao); return null; });
        aguardarOcioso();
        exigir(edt(() -> campo("filtroExibido", JLabel.class).getText().equals(filtro)),
                "Filtro solicitado não foi aplicado.");
    }

    private void conferirTabelaFiltrada(int quantidade) throws Exception {
        exigir(edt(() -> campo("filtroExibido", JLabel.class).getText().equals("Filtro: Estoque baixo")),
                "O filtro de estoque baixo não permaneceu ativo.");
        List<Registro> filtrados = esperados(quantidade, true).stream()
                .filter(item -> item.quantidade() < 10).toList();
        exigir(linhas().equals(filtrados), "Tabela de estoque baixo divergente.");
    }

    private List<Registro> esperados(int quantidade, boolean comTemporario) {
        List<Registro> dados = new ArrayList<>(inicial);
        if (comTemporario) {
            dados.add(new Registro(codigo, nome, quantidade));
        }
        return dados.stream().sorted(Comparator.comparingInt(Registro::codigo)).toList();
    }

    private void conferirBanco(int quantidade, boolean comTemporario) throws Exception {
        exigir(lerBanco().equals(esperados(quantidade, comTemporario)),
                "Snapshot divergente. Novas escritas interrompidas.");
    }

    private List<Registro> lerBanco() throws Exception {
        FutureTask<List<Registro>> leitura = new FutureTask<>(() -> dao.listarTodos().stream()
                .map(p -> new Registro(p.getCodigo(), p.getNome(), p.getQuantidade()))
                .sorted(Comparator.comparingInt(Registro::codigo)).toList());
        Thread.ofVirtual().name("leitura-independente").start(leitura);
        ultimoSnapshot = aguardar(leitura);
        return ultimoSnapshot;
    }

    private static Registro registro(JTable tabela, int linha) {
        return new Registro((Integer) tabela.getValueAt(linha, 0),
                (String) tabela.getValueAt(linha, 1), (Integer) tabela.getValueAt(linha, 2));
    }

    private List<Registro> linhas() throws Exception {
        return edt(() -> {
            JTable tabela = campo("tabela", JTable.class);
            List<Registro> dados = new ArrayList<>();
            for (int linha = 0; linha < tabela.getRowCount(); linha++) {
                dados.add(registro(tabela, linha));
            }
            return dados;
        });
    }

    private void indicadores(String produtos, String unidades, String baixos) throws Exception {
        List<String> valores = edt(() -> List.of(campo("totalProdutos", JLabel.class).getText(),
                campo("totalUnidades", JLabel.class).getText(), campo("totalBaixo", JLabel.class).getText()));
        exigir(valores.equals(List.of(produtos, unidades, baixos)), "Indicadores divergentes: " + valores);
    }

    private JTextField texto(String nomeCampo) throws Exception {
        return campo(nomeCampo, JTextField.class);
    }

    private <T> T campo(String nomeCampo, Class<T> tipo) throws Exception {
        var campo = TelaPrincipal.class.getDeclaredField(nomeCampo);
        campo.setAccessible(true);
        return tipo.cast(campo.get(tela));
    }

    private JOptionPane painelDoDialogo() {
        for (Window janela : tela.getOwnedWindows()) {
            if (janela instanceof JDialog dialogo && dialogo.isShowing()) {
                JOptionPane painel = procurarPainel(dialogo.getContentPane());
                if (painel != null) {
                    return painel;
                }
            }
        }
        return null;
    }

    private static JOptionPane procurarPainel(Component componente) {
        if (componente instanceof JOptionPane painel) {
            return painel;
        }
        if (componente instanceof Container grupo) {
            for (Component filho : grupo.getComponents()) {
                JOptionPane painel = procurarPainel(filho);
                if (painel != null) {
                    return painel;
                }
            }
        }
        return null;
    }

    private void dialogo(Acao acao, int resposta, boolean confirmaExclusao, String trecho) throws Exception {
        FutureTask<Void> clique = new FutureTask<>(() -> { acao.executar(); return null; });
        SwingUtilities.invokeLater(clique);
        long limite = prazo();
        while (System.nanoTime() < limite) {
            boolean tratado = edt(() -> {
                JOptionPane painel = painelDoDialogo();
                if (painel == null) {
                    return false;
                }
                Object mensagem = painel.getMessage();
                String texto = mensagem instanceof JTextArea area ? area.getText() : String.valueOf(mensagem);
                boolean esperado = confirmaExclusao
                        ? painel.getOptionType() == JOptionPane.YES_NO_OPTION && texto.equals(trecho)
                        : painel.getOptionType() == JOptionPane.DEFAULT_OPTION
                                && painel.getMessageType() == JOptionPane.WARNING_MESSAGE && texto.contains(trecho);
                painel.setValue(esperado ? resposta : JOptionPane.CLOSED_OPTION);
                exigir(esperado, "Foi apresentado um diálogo diferente do esperado.");
                return true;
            });
            if (tratado) {
                aguardar(clique);
                return;
            }
            if (clique.isDone()) {
                aguardar(clique);
                throw new Falha("O diálogo esperado não foi apresentado.");
            }
            Thread.sleep(25);
        }
        clique.cancel(false);
        throw new Falha("Tempo limite aguardando o diálogo.");
    }

    private void aguardarOcioso() throws Exception {
        long limite = prazo();
        while (System.nanoTime() < limite) {
            if (edt(() -> {
                JOptionPane painel = painelDoDialogo();
                if (painel != null) {
                    painel.setValue(JOptionPane.CLOSED_OPTION);
                    throw new Falha("A interface apresentou um aviso inesperado durante a operação.");
                }
                return !campo("ocupado", Boolean.class);
            })) {
                return;
            }
            Thread.sleep(25);
        }
        throw new Falha("Tempo limite aguardando a operação Swing.");
    }

    private void relatarFalha() {
        System.err.println("Último snapshot confirmado: " + (ultimoSnapshot == null ? "indisponível" : ultimoSnapshot));
        if (!cadastroEnviado) {
            System.err.println("Cadastro do temporário não enviado.");
        }
        try {
            if (tela != null) {
                aguardarOcioso();
            }
        } catch (Exception erro) {
            System.err.println("A interface não confirmou a conclusão da operação no prazo.");
        }
        if (cadastroEnviado) {
            try {
                List<Registro> encontrados = lerBanco().stream()
                        .filter(item -> item.nome().equals(nome) || codigo > 0 && item.codigo() == codigo)
                        .toList();
                System.err.println("Consulta diagnóstica para " + nome + ": " + encontrados);
                System.err.println(encontrados.isEmpty()
                        ? "Temporário ausente no instante da consulta. Uma operação pendente ainda pode mudar esse estado."
                        : "Registro correspondente encontrado. Confirme código e nome antes de propor limpeza.");
            } catch (Exception erro) {
                System.err.println("Estado do temporário não confirmado. Identificador: " + nome);
            }
            System.err.println("Recuperação: aguarde o término de qualquer operação pendente e reconcilie por código e nome."
                    + " Qualquer exclusão do temporário exige aprovação separada.");
        }
        encerrarAposFalha();
    }

    private void encerrarAposFalha() {
        if (tela == null) {
            System.exit(1);
        }
        SwingUtilities.invokeLater(() -> {
            Timer encerramento = new Timer(200, null);
            encerramento.addActionListener(evento -> {
                try {
                    JOptionPane painel = painelDoDialogo();
                    if (painel != null) {
                        painel.setValue(JOptionPane.CLOSED_OPTION);
                    }
                    if (!campo("ocupado", Boolean.class)) {
                        encerramento.stop();
                        tela.dispose();
                        System.exit(1);
                    }
                } catch (Exception erro) {
                    encerramento.stop();
                    System.err.println("Encerramento automático indisponível. Feche a janela após a operação.");
                }
            });
            encerramento.start();
        });
    }

    private static long prazo() {
        return System.nanoTime() + TimeUnit.SECONDS.toNanos(PRAZO);
    }

    private static <T> T edt(Callable<T> acao) throws Exception {
        FutureTask<T> tarefa = new FutureTask<>(acao);
        SwingUtilities.invokeLater(tarefa);
        return aguardar(tarefa);
    }

    private static <T> T aguardar(FutureTask<T> tarefa) throws Exception {
        try {
            return tarefa.get(PRAZO, TimeUnit.SECONDS);
        } catch (TimeoutException erro) {
            tarefa.cancel(false);
            throw new Falha("Tempo limite atingido.");
        } catch (java.util.concurrent.ExecutionException erro) {
            if (erro.getCause() instanceof Falha falha) {
                throw falha;
            }
            throw erro;
        }
    }

    private static String mensagemSegura(Throwable erro) {
        return erro instanceof Falha falha ? falha.getMessage() : erro.getClass().getSimpleName();
    }

    private static void resumo(int aprovados, int interrompidos) {
        System.out.printf("TOTAL aprovados=%d interrompidos=%d não executados=%d%n",
                aprovados, interrompidos, TOTAL - aprovados - interrompidos);
    }

    private static void exigir(boolean ok, String mensagem) throws Falha {
        if (!ok) {
            throw new Falha(mensagem);
        }
    }
}

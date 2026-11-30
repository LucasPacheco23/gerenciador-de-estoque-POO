import br.com.estoque.Main;
import br.com.estoque.dao.ProdutoDAO;
import br.com.estoque.database.Conexao;
import br.com.estoque.model.Produto;
import br.com.estoque.util.BackupUtils;
import br.com.estoque.view.TelaPrincipal;
import java.awt.Component;
import java.awt.Container;
import java.awt.Window;
import java.awt.event.WindowEvent;
import java.io.File;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.security.MessageDigest;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Comparator;
import java.util.HexFormat;
import java.util.List;
import java.util.concurrent.Callable;
import java.util.concurrent.ExecutionException;
import java.util.concurrent.FutureTask;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.TimeoutException;
import java.util.regex.Pattern;
import javax.swing.JButton;
import javax.swing.JDialog;
import javax.swing.JFileChooser;
import javax.swing.JLabel;
import javax.swing.JOptionPane;
import javax.swing.JTable;
import javax.swing.JTextField;
import javax.swing.SwingUtilities;
import javax.swing.Timer;

public class VerificarIntegracaoBackup {
    private static final Path BASE = Path.of("target", "testes-integracao-backup");
    private static final int PRAZO = 15;
    private static final int TOTAL = 20;
    private static final String URL = "jdbc:mariadb://127.0.0.1:3307/gerenciador_estoque";
    private static final String CSV_ESPERADO = "codigo;nome;quantidade\n"
            + "1;Teclado;15\n2;Mouse;20\n3;Monitor;3\n4;Cabo HDMI;10\n";

    private record Registro(int codigo, String nome, int quantidade) {}
    private record Seletor(JFileChooser componente, FutureTask<Void> clique) {}
    private record Estado(List<Registro> linhas, List<String> indicadores, String filtro,
                          int linhaSelecionada, String codigo, String nome, String quantidade) {}
    private static final List<Registro> ESPERADOS = List.of(
            new Registro(1, "Teclado", 15), new Registro(2, "Mouse", 20),
            new Registro(3, "Monitor", 3), new Registro(4, "Cabo HDMI", 10));
    private static final List<String> INDICADORES = List.of("4", "48", "1");

    private static final class Falha extends Exception {
        Falha(String mensagem) {
            super(mensagem);
        }
    }

    private volatile TelaPrincipal tela;
    private String etapa = "A01";
    private int aprovados;
    private ProdutoDAO dao;
    private Path resultados;
    private List<Registro> snapshotInicial;
    private List<Registro> ultimoSnapshot;

    public static void main(String[] args) {
        if (args.length == 1 && args[0].equals("--verificar-classpath")) {
            try {
                verificarClasspath();
                System.out.println("Classpath confirmado. Nenhuma conexão JDBC aberta.");
                return;
            } catch (Exception | LinkageError erro) {
                System.err.println("Classpath interrompido: " + mensagemSegura(erro));
                System.exit(2);
            }
        } else if (args.length != 0) {
            System.err.println("Argumento desconhecido.");
            System.exit(2);
        }

        VerificarIntegracaoBackup suite = new VerificarIntegracaoBackup();
        try {
            suite.executar();
            suite.resumir(0);
        } catch (Exception | LinkageError erro) {
            System.err.println(suite.etapa + " INTERROMPIDO | " + mensagemSegura(erro));
            suite.resumir(1);
            suite.relatarFalha();
        }
    }

    private static void verificarClasspath() throws Exception {
        String[] entradas = System.getProperty("java.class.path")
                .split(Pattern.quote(File.pathSeparator), -1);
        exigir(entradas.length == 3, "São esperadas três entradas no classpath.");
        Path auxiliar = BASE.resolve("classes").toRealPath();
        Path app = Path.of("target", "classes").toRealPath();
        exigir(Path.of(entradas[0]).toRealPath().equals(auxiliar)
                && Path.of(entradas[1]).toRealPath().equals(app), "Classpath da aplicação real incorreto.");
        origem(VerificarIntegracaoBackup.class, auxiliar);
        for (Class<?> tipo : List.of(Main.class, TelaPrincipal.class, ProdutoDAO.class,
                Produto.class, Conexao.class, BackupUtils.class)) {
            origem(tipo, app);
        }
        Path driver = Path.of(entradas[2]).toRealPath();
        exigir(driver.getFileName().toString().equals("mariadb-java-client-3.5.6.jar"),
                "É necessário o Connector/J 3.5.6.");
        origem(Class.forName("org.mariadb.jdbc.Driver", false,
                VerificarIntegracaoBackup.class.getClassLoader()), driver);
    }

    private static void origem(Class<?> classe, Path esperada) throws Exception {
        var fonte = classe.getProtectionDomain().getCodeSource();
        exigir(fonte != null && Path.of(fonte.getLocation().toURI()).toRealPath().equals(esperada),
                "Origem incorreta para " + classe.getName());
        System.out.println(classe.getName() + " -> " + esperada);
    }

    private static void verificarAmbiente() throws Falha {
        exigir(URL.equals(System.getenv("ESTOQUE_DB_URL")), "A URL JDBC difere da URL esperada.");
        exigir("estoque_app".equals(System.getenv("ESTOQUE_DB_USER")), "O usuário esperado é estoque_app.");
        String senha = System.getenv("ESTOQUE_DB_PASSWORD");
        exigir(senha != null && !senha.isBlank(), "ESTOQUE_DB_PASSWORD precisa estar disponível.");
    }

    private void executar() throws Exception {
        caso("A01", VerificarIntegracaoBackup::verificarClasspath);
        caso("A02", () -> {
            verificarAmbiente();
            dao = new ProdutoDAO();
            snapshotInicial = lerBanco();
            System.out.println("Snapshot inicial: " + snapshotInicial);
            exigir(snapshotInicial.equals(ESPERADOS), "Os quatro registros originais precisam corresponder exatamente.");
        });
        resultados = Files.createTempDirectory(Files.createDirectories(BASE.resolve("resultados")), "execucao-")
                .toAbsolutePath();
        Path primeiro = resultados.resolve("estoque-completo.csv");
        Path segundo = resultados.resolve("estoque-com-filtro.csv");

        caso("A03", () -> {
            edt(() -> {
                tela = new TelaPrincipal();
                tela.setVisible(true);
                return null;
            });
            aguardarOcioso();
            exigir(edt(() -> tela.isShowing() && campo("produtoDAO", ProdutoDAO.class).getClass() == ProdutoDAO.class),
                    "Janela ou DAO real não confirmado.");
            exigir(estado().linhas().equals(snapshotInicial), "A listagem inicial divergiu do snapshot.");
        });
        caso("A04", () -> {
            exigir(estado().indicadores().equals(INDICADORES), "Indicadores iniciais incorretos.");
            exigir(edt(() -> campo("backup", JButton.class).isEnabled()), "Botão de backup indisponível.");
        });

        etapa = "B01";
        Seletor inicial = abrirSeletor();
        caso("B01", () -> {
            exigir(edt(() -> inicial.componente().getDialogType() == JFileChooser.SAVE_DIALOG),
                    "O seletor não abriu em modo de salvamento.");
        });
        caso("B02", () -> {
            escolherArquivo(inicial, resultados.resolve("cancelado.csv"));
            cancelar(inicial);
            aguardarOcioso();
            exigir(conteudoDiretorio().isEmpty(), "Um arquivo foi criado após o cancelamento.");
        });

        etapa = "B03";
        edt(() -> {
            JTable tabela = campo("tabela", JTable.class);
            tabela.setRowSelectionInterval(0, 0);
            campo("campoQuantidade", JTextField.class).setText("123");
            return null;
        });
        Estado estadoCompleto = estado();
        exigir(estadoCompleto.filtro().equals("Filtro: Listar todos") && estadoCompleto.linhaSelecionada() == 0
                && estadoCompleto.quantidade().equals("123"), "Estado de controle não preparado.");
        caso("B03", () -> publicar(primeiro));
        caso("B04", () -> validarCsv(primeiro));
        caso("B05", () -> {
            confirmarMensagemSucesso(primeiro);
            aguardarOcioso();
        });
        caso("B06", () -> exigir(estado().equals(estadoCompleto), "O backup alterou o estado da interface."));

        caso("C01", () -> {
            clicar("listarBaixo").get(PRAZO, TimeUnit.SECONDS);
            aguardarOcioso();
            exigir(estado().filtro().equals("Filtro: Estoque baixo"), "Filtro de estoque baixo não aplicado.");
        });
        caso("C02", () -> exigir(estado().linhas().equals(List.of(new Registro(3, "Monitor", 3))),
                "O filtro precisa mostrar apenas o Monitor."));
        Estado estadoFiltrado = estado();
        caso("C03", () -> {
            publicar(segundo);
            confirmarMensagemSucesso(segundo);
            aguardarOcioso();
        });
        caso("C04", () -> validarCsv(segundo));
        caso("C05", () -> {
            exigir(Files.mismatch(primeiro, segundo) == -1L, "Os arquivos diferem byte a byte.");
            exigir(sha256(primeiro).equals(sha256(segundo)), "Os hashes dos arquivos divergem.");
            System.out.println(primeiro + " SHA-256 " + sha256(primeiro));
            System.out.println(segundo + " SHA-256 " + sha256(segundo));
        });
        caso("C06", () -> {
            exigir(estadoFiltrado.indicadores().equals(INDICADORES) && estado().equals(estadoFiltrado),
                    "A exportação com filtro alterou a interface ou os indicadores.");
        });

        etapa = "D01";
        byte[] bytes = Files.readAllBytes(primeiro);
        String hash = sha256(primeiro);
        Seletor colisao = abrirSeletor();
        caso("D01", () -> {
            aprovar(colisao, primeiro);
            confirmarMensagem(JOptionPane.WARNING_MESSAGE, "não serão sobrescritos", "Escolha outro nome");
            esperar(() -> colisao.componente().isShowing(), "reabertura do seletor");
        });
        caso("D02", () -> {
            cancelar(colisao);
            aguardarOcioso();
            exigir(Arrays.equals(bytes, Files.readAllBytes(primeiro)) && hash.equals(sha256(primeiro)),
                    "O arquivo existente foi alterado.");
            exigir(conteudoDiretorio().equals(List.of("estoque-com-filtro.csv", "estoque-completo.csv")),
                    "O cenário de colisão deixou um arquivo adicional.");
        });
        caso("D03", () -> {
            List<Registro> fim = lerBanco();
            System.out.println("Snapshot final: " + fim);
            exigir(fim.equals(snapshotInicial), "O snapshot final divergiu do inicial.");
        });
        caso("D04", () -> edt(() -> {
            exigir(!campo("ocupado", Boolean.class), "Ainda há operação em andamento.");
            tela.dispatchEvent(new WindowEvent(tela, WindowEvent.WINDOW_CLOSING));
            exigir(!tela.isDisplayable(), "A janela não fechou normalmente.");
            return null;
        }));
    }

    @FunctionalInterface
    private interface Acao {
        void executar() throws Exception;
    }

    private void caso(String id, Acao acao) throws Exception {
        etapa = id;
        acao.executar();
        aprovados++;
        System.out.println(id + " APROVADO");
    }

    private List<Registro> lerBanco() throws Exception {
        FutureTask<List<Registro>> consulta = new FutureTask<>(() -> dao.listarTodos().stream()
                .map(item -> new Registro(item.getCodigo(), item.getNome(), item.getQuantidade()))
                .sorted(Comparator.comparingInt(Registro::codigo)).toList());
        Thread.ofVirtual().name("leitura-independente").start(consulta);
        ultimoSnapshot = obter(consulta);
        return ultimoSnapshot;
    }

    private static void validarCsv(Path destino) throws Exception {
        byte[] esperado = CSV_ESPERADO.getBytes(StandardCharsets.UTF_8);
        exigir(Arrays.equals(esperado, Files.readAllBytes(destino)),
                "O CSV divergiu da referência independente em UTF-8 sem BOM e com LF.");
    }

    private static String sha256(Path destino) throws Exception {
        return HexFormat.of().formatHex(MessageDigest.getInstance("SHA-256").digest(Files.readAllBytes(destino)));
    }

    private List<String> conteudoDiretorio() throws IOException {
        try (var itens = Files.list(resultados)) {
            return itens.map(p -> p.getFileName().toString()).sorted().toList();
        }
    }

    private Estado estado() throws Exception {
        return edt(() -> {
            JTable tabela = campo("tabela", JTable.class);
            List<Registro> linhas = new ArrayList<>();
            for (int i = 0; i < tabela.getRowCount(); i++) {
                linhas.add(new Registro((Integer) tabela.getValueAt(i, 0),
                        (String) tabela.getValueAt(i, 1), (Integer) tabela.getValueAt(i, 2)));
            }
            return new Estado(List.copyOf(linhas), List.of(rotulo("totalProdutos"), rotulo("totalUnidades"),
                    rotulo("totalBaixo")), rotulo("filtroExibido"), tabela.getSelectedRow(),
                    texto("campoCodigo"), texto("campoNome"), texto("campoQuantidade"));
        });
    }

    private String rotulo(String nome) throws Exception {
        return campo(nome, JLabel.class).getText();
    }

    private String texto(String nome) throws Exception {
        return campo(nome, JTextField.class).getText();
    }

    private <T> T campo(String nome, Class<T> tipo) throws Exception {
        var campo = TelaPrincipal.class.getDeclaredField(nome);
        campo.setAccessible(true);
        return tipo.cast(campo.get(tela));
    }

    private FutureTask<Void> clicar(String nome) {
        FutureTask<Void> clique = new FutureTask<>(() -> {
            JButton botao = campo(nome, JButton.class);
            exigir(botao.isEnabled(), "Botão indisponível: " + nome);
            botao.doClick(0);
            return null;
        });
        SwingUtilities.invokeLater(clique);
        return clique;
    }

    private Seletor abrirSeletor() throws Exception {
        FutureTask<Void> clique = clicar("backup");
        esperar(() -> painel(JFileChooser.class) != null, "seletor de backup");
        return new Seletor(edt(() -> painel(JFileChooser.class)), clique);
    }

    private static void escolherArquivo(Seletor seletor, Path destino) throws Exception {
        edt(() -> { seletor.componente().setSelectedFile(destino.toFile()); return null; });
    }

    private static void aprovar(Seletor seletor, Path destino) throws Exception {
        edt(() -> {
            seletor.componente().setSelectedFile(destino.toFile());
            seletor.componente().approveSelection();
            return null;
        });
    }

    private static void cancelar(Seletor seletor) throws Exception {
        edt(() -> { seletor.componente().cancelSelection(); return null; });
        obter(seletor.clique());
    }

    private void publicar(Path destino) throws Exception {
        Seletor seletor = abrirSeletor();
        aprovar(seletor, destino);
        obter(seletor.clique());
        esperar(() -> painel(JOptionPane.class) != null, "resultado da exportação");
        exigir(edt(() -> painel(JOptionPane.class).getMessageType() == JOptionPane.INFORMATION_MESSAGE)
                && Files.isRegularFile(destino), "A interface não confirmou a publicação do CSV.");
    }

    private void confirmarMensagemSucesso(Path destino) throws Exception {
        confirmarMensagem(JOptionPane.INFORMATION_MESSAGE, "Backup concluído", destino.toString(),
                "Produtos exportados: 4");
    }

    private void confirmarMensagem(int tipo, String... trechos) throws Exception {
        esperar(() -> painel(JOptionPane.class) != null, "diálogo de resultado");
        edt(() -> {
            JOptionPane painel = painel(JOptionPane.class);
            int observado = painel.getMessageType();
            String mensagem = String.valueOf(painel.getMessage());
            painel.setValue(JOptionPane.OK_OPTION);
            exigir(observado == tipo, "O tipo do diálogo divergiu.");
            for (String trecho : trechos) {
                exigir(mensagem.contains(trecho), "O diálogo não contém: " + trecho);
            }
            return null;
        });
    }

    private <T extends Component> T painel(Class<T> tipo) {
        for (Window janela : tela.getOwnedWindows()) {
            if (janela instanceof JDialog dialogo && dialogo.isShowing()) {
                T encontrado = buscar(dialogo.getContentPane(), tipo);
                if (encontrado != null) {
                    return encontrado;
                }
            }
        }
        return null;
    }

    private static <T extends Component> T buscar(Component componente, Class<T> tipo) {
        if (tipo.isInstance(componente)) {
            return tipo.cast(componente);
        }
        if (componente instanceof Container grupo) {
            for (Component filho : grupo.getComponents()) {
                T encontrado = buscar(filho, tipo);
                if (encontrado != null) {
                    return encontrado;
                }
            }
        }
        return null;
    }

    private void aguardarOcioso() throws Exception {
        esperar(() -> {
            JOptionPane aviso = painel(JOptionPane.class);
            if (aviso != null) {
                aviso.setValue(JOptionPane.CLOSED_OPTION);
                throw new Falha("A interface apresentou um aviso inesperado.");
            }
            return !campo("ocupado", Boolean.class);
        }, "conclusão do SwingWorker");
    }

    private boolean fecharSeOcioso() throws Exception {
        JFileChooser seletor = painel(JFileChooser.class);
        if (seletor != null) {
            seletor.cancelSelection();
            return false;
        }
        JOptionPane aviso = painel(JOptionPane.class);
        if (aviso != null) {
            aviso.setValue(JOptionPane.CLOSED_OPTION);
            return false;
        }
        if (campo("ocupado", Boolean.class)) {
            return false;
        }
        tela.dispatchEvent(new WindowEvent(tela, WindowEvent.WINDOW_CLOSING));
        return !tela.isDisplayable();
    }

    private void relatarFalha() {
        System.err.println("Último snapshot confirmado: " + ultimoSnapshot);
        if (dao != null) {
            try {
                System.err.println("Snapshot final de diagnóstico: " + lerBanco());
            } catch (Exception erro) {
                System.err.println("Snapshot final de diagnóstico indisponível: " + mensagemSegura(erro));
            }
        }
        if (resultados != null) {
            try {
                List<String> itens = conteudoDiretorio();
                System.err.println("Arquivos preservados em " + resultados + ": " + itens);
                for (String nome : itens) {
                    Path arquivo = resultados.resolve(nome);
                    if (nome.endsWith(".csv") && Files.isRegularFile(arquivo)) {
                        boolean completo = Arrays.equals(CSV_ESPERADO.getBytes(StandardCharsets.UTF_8),
                                Files.readAllBytes(arquivo));
                        System.err.println(arquivo + " SHA-256 " + sha256(arquivo)
                                + " | completo conforme a referência: " + completo);
                    }
                }
            } catch (Exception erro) {
                System.err.println("Inventário indisponível: " + mensagemSegura(erro));
            }
        }
        try {
            if (tela == null || edt(this::fecharSeOcioso)) {
                System.exit(1);
            }
        } catch (Exception erro) {
            System.err.println("O estado da janela não pôde ser confirmado.");
        }
        System.err.println("Há diálogo ou operação pendente. Aguarde o encerramento normal; nenhum arquivo será removido.");
        SwingUtilities.invokeLater(() -> {
            Timer timer = new Timer(200, null);
            timer.addActionListener(evento -> {
                try {
                    if (fecharSeOcioso()) {
                        timer.stop();
                        System.exit(1);
                    }
                } catch (Exception erro) {
                    timer.stop();
                    System.err.println("Feche a janela após a conclusão da operação.");
                }
            });
            timer.start();
        });
    }

    private void resumir(int interrompidos) {
        System.out.printf("TOTAL aprovados=%d interrompidos=%d não executados=%d%n",
                aprovados, interrompidos, TOTAL - aprovados - interrompidos);
    }

    private static void esperar(Callable<Boolean> condicao, String alvo) throws Exception {
        long limite = System.nanoTime() + TimeUnit.SECONDS.toNanos(PRAZO);
        while (System.nanoTime() < limite) {
            if (edt(condicao)) {
                return;
            }
            Thread.sleep(25);
        }
        throw new Falha("Tempo limite: " + alvo);
    }

    private static <T> T edt(Callable<T> acao) throws Exception {
        FutureTask<T> tarefa = new FutureTask<>(acao);
        SwingUtilities.invokeLater(tarefa);
        return obter(tarefa);
    }

    private static <T> T obter(FutureTask<T> tarefa) throws Exception {
        try {
            return tarefa.get(PRAZO, TimeUnit.SECONDS);
        } catch (TimeoutException erro) {
            tarefa.cancel(false);
            throw new Falha("Tempo limite para conclusão da tarefa.");
        } catch (ExecutionException erro) {
            if (erro.getCause() instanceof Falha falha) {
                throw falha;
            }
            throw erro;
        }
    }

    private static String mensagemSegura(Throwable erro) {
        return erro instanceof Falha falha ? falha.getMessage() : erro.getClass().getSimpleName();
    }

    private static void exigir(boolean condicao, String mensagem) throws Falha {
        if (!condicao) {
            throw new Falha(mensagem);
        }
    }
}

import br.com.estoque.dao.ProdutoDAO;
import br.com.estoque.view.TelaPrincipal;
import java.awt.Component;
import java.awt.Container;
import java.awt.Window;
import java.awt.event.WindowEvent;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Arrays;
import java.util.List;
import java.util.Set;
import java.util.concurrent.Callable;
import java.util.concurrent.FutureTask;
import java.util.concurrent.TimeUnit;
import java.util.stream.Collectors;
import javax.swing.JButton;
import javax.swing.JDialog;
import javax.swing.JFileChooser;
import javax.swing.JLabel;
import javax.swing.JOptionPane;
import javax.swing.JTable;
import javax.swing.JTextField;
import javax.swing.SwingUtilities;
import javax.swing.filechooser.FileNameExtensionFilter;

public class VerificarBackupSwing {
    private static final int PRAZO = 10;
    private static final String CABECALHO = "codigo;nome;quantidade\n";
    private static final String REFERENCIA = CABECALHO
            + "1;Teclado;15\n2;Mouse;20\n3;Monitor;3\n4;Cabo HDMI;10\n";
    private static final byte[] EXISTENTE = {5, -4, 0, 99};
    private final Path raiz;
    private TelaPrincipal tela;
    private int aprovados;
    private int reprovados;

    private record Seletor(JFileChooser componente, FutureTask<Void> clique) {}
    private record Estado(int linha, String codigo, String nome, String quantidade, String filtro,
                          String produtos, String unidades, String baixos) {}

    private VerificarBackupSwing(Path raiz) {
        this.raiz = raiz;
    }

    public static void main(String[] args) throws Exception {
        Path base = Path.of("target", "testes-backup-swing").toAbsolutePath();
        var suite = new VerificarBackupSwing(Files.createTempDirectory(base, "execucao-"));
        suite.executar();
        System.out.printf("BACKUP SWING aprovados=%d reprovados=%d não executados=%d%n",
                suite.aprovados, suite.reprovados, 24 - suite.aprovados - suite.reprovados);
        System.exit(suite.aprovados == 24 ? 0 : 1);
    }

    private void executar() {
        caso("A01", dir -> verificar(edt(() -> botao("backup").isEnabled()), "backup habilitado"));
        caso("A02", dir -> {
            Seletor seletor = abrirSeletor();
            edt(() -> {
                igual(JFileChooser.SAVE_DIALOG, seletor.componente().getDialogType());
                igual("Salvar backup de estoque", seletor.componente().getDialogTitle());
                var filtro = (FileNameExtensionFilter) seletor.componente().getFileFilter();
                igual(List.of("csv"), List.of(filtro.getExtensions()));
                return null;
            });
            cancelar(seletor);
        });
        caso("A03", dir -> {
            Seletor seletor = abrirSeletor();
            String nome = edt(() -> seletor.componente().getSelectedFile().getName());
            verificar(nome.matches("backup_estoque_\\d{4}-\\d{2}-\\d{2}_\\d{6}\\.csv"), nome);
            java.time.LocalDateTime.parse(nome.substring(15, nome.length() - 4),
                    java.time.format.DateTimeFormatter.ofPattern("uuuu-MM-dd_HHmmss"));
            cancelar(seletor);
        });
        caso("A04", dir -> {
            var consultas = ProdutoDAO.contagemConsultas();
            Seletor seletor = abrirSeletor();
            edt(() -> { seletor.componente().setSelectedFile(dir.resolve("cancelado.csv").toFile()); return null; });
            cancelar(seletor);
            aguardarOcioso();
            igual(consultas, ProdutoDAO.contagemConsultas());
            igual(Set.of(), arquivos(dir));
        });
        caso("A05", dir -> {
            exportar(dir.resolve("backup"), 4);
            igual(Set.of("backup.csv"), arquivos(dir));
        });
        caso("A06", dir -> {
            exportar(dir.resolve("baixo.csv"), 4);
            exportar(dir.resolve("alto.CSV"), 4);
            igual(Set.of("baixo.csv", "alto.CSV"), arquivos(dir));
        });

        caso("B01", dir -> igual(REFERENCIA, exportar(dir.resolve("referencia.csv"), 4)));
        caso("B02", dir -> {
            ProdutoDAO.adicionar("Câmera; 🎮", 0);
            Path destino = dir.resolve("utf8.csv");
            exportar(destino, 5);
            byte[] esperado = (REFERENCIA + "5;\"Câmera; 🎮\";0\n").getBytes(StandardCharsets.UTF_8);
            verificar(Arrays.equals(esperado, Files.readAllBytes(destino)), "conteúdo UTF-8 completo");
        });
        caso("B03", dir -> {
            clicar("listarBaixo");
            aguardarOcioso();
            igual(1, edt(() -> campo("tabela", JTable.class).getRowCount()));
            igual(REFERENCIA, exportar(dir.resolve("todos.csv"), 4));
        });
        caso("B04", dir -> {
            for (var item : ProdutoDAO.snapshot()) {
                ProdutoDAO.removerExternamente(item.codigo());
            }
            clicar("listarTodos");
            aguardarOcioso();
            igual(CABECALHO, exportar(dir.resolve("vazio.csv"), 0));
        });
        caso("B05", dir -> {
            int antes = ProdutoDAO.contagemConsultas().getFirst();
            exportar(dir.resolve("unica.csv"), 4);
            igual(antes + 1, ProdutoDAO.contagemConsultas().getFirst());
        });
        caso("B06", dir -> {
            clicar("listarBaixo");
            aguardarOcioso();
            int antes = ProdutoDAO.contagemConsultas().getLast();
            exportar(dir.resolve("filtro.csv"), 4);
            igual(antes, ProdutoDAO.contagemConsultas().getLast());
            igual(0, antes);
        });
        caso("B07", dir -> {
            var produtos = ProdutoDAO.snapshot();
            exportar(dir.resolve("leitura.csv"), 4);
            igual(0, ProdutoDAO.escritas());
            igual(produtos, ProdutoDAO.snapshot());
        });
        caso("B08", dir -> {
            clicar("listarBaixo");
            aguardarOcioso();
            edt(() -> {
                campo("tabela", JTable.class).setRowSelectionInterval(0, 0);
                campo("campoQuantidade", JTextField.class).setText("123");
                return null;
            });
            Estado antes = estado();
            igual("3", antes.codigo());
            igual("123", antes.quantidade());
            igual("Filtro: Estoque baixo", antes.filtro());
            exportar(dir.resolve("estado.csv"), 4);
            igual(antes, estado());
        });

        caso("C01", dir -> {
            Path destino = Files.write(dir.resolve("existente.csv"), EXISTENTE);
            var consultas = ProdutoDAO.contagemConsultas();
            Seletor seletor = abrirSeletor();
            escolher(seletor, destino);
            mensagem(JOptionPane.WARNING_MESSAGE, "não serão sobrescritos");
            esperar(() -> seletor.componente().isShowing(), "seletor reaberto");
            cancelar(seletor);
            igual(consultas, ProdutoDAO.contagemConsultas());
            igual(Set.of("existente.csv"), arquivos(dir));
            verificar(Arrays.equals(EXISTENTE, Files.readAllBytes(destino)), "bytes originais");
        });
        caso("C02", dir -> {
            Path destino = dir.resolve("colisao.csv");
            comConsultaPendente(destino, () -> Files.write(destino, EXISTENTE));
            mensagem(JOptionPane.WARNING_MESSAGE, "destino já existe", "não serão sobrescritos");
            aguardarOcioso();
            verificar(Arrays.equals(EXISTENTE, Files.readAllBytes(destino)), "bytes da colisão");
            igual(Set.of("colisao.csv"), arquivos(dir));
        });
        caso("C03", dir -> {
            ProdutoDAO.falharConsulta = true;
            aprovar(dir.resolve("consulta.csv"));
            mensagem(JOptionPane.WARNING_MESSAGE, "Falha de consulta");
            aguardarOcioso();
            igual(Set.of(), arquivos(dir));
        });
        caso("C04", dir -> {
            aprovar(dir.resolve("pai-inexistente").resolve("backup.csv"));
            mensagem(JOptionPane.WARNING_MESSAGE, "Falha de gravação", "Confira o destino");
            aguardarOcioso();
            igual(Set.of(), arquivos(dir));
        });
        caso("C05", dir -> {
            int antes = ProdutoDAO.contagemConsultas().getFirst();
            comConsultaPendente(dir.resolve("bloqueio.csv"), () -> edt(() -> {
                for (String controle : List.of("cadastrar", "atualizar", "excluir", "limpar",
                        "listarTodos", "listarBaixo", "backup")) {
                    verificar(!botao(controle).isEnabled(), controle + " bloqueado");
                }
                verificar(!campo("tabela", JTable.class).isEnabled()
                        && !campo("campoNome", JTextField.class).isEditable()
                        && !campo("campoQuantidade", JTextField.class).isEditable(), "tabela e formulário bloqueados");
                botao("backup").doClick(0);
                verificar(painel(JFileChooser.class) == null, "nenhum seletor duplicado");
                return null;
            }));
            mensagem(JOptionPane.INFORMATION_MESSAGE, "Backup concluído");
            aguardarOcioso();
            igual(antes + 1, ProdutoDAO.contagemConsultas().getFirst());
            igual(Set.of("bloqueio.csv"), arquivos(dir));
        });
        caso("C06", dir -> {
            comConsultaPendente(dir.resolve("fechar.csv"), () -> edt(() -> {
                tela.dispatchEvent(new WindowEvent(tela, WindowEvent.WINDOW_CLOSING));
                verificar(tela.isShowing(), "janela permaneceu aberta");
                verificar(campo("status", JLabel.class).getText().contains("Operação pendente"),
                        "aviso de fechamento seguro");
                return null;
            }));
            mensagem(JOptionPane.INFORMATION_MESSAGE, "Backup concluído");
            aguardarOcioso();
            edt(() -> {
                tela.dispatchEvent(new WindowEvent(tela, WindowEvent.WINDOW_CLOSING));
                verificar(!tela.isDisplayable(), "fechou após conclusão");
                return null;
            });
        });
        caso("C07", dir -> {
            exportar(dir.resolve("restaurado.csv"), 4);
            edt(() -> {
                verificar(botao("backup").isEnabled() && botao("listarTodos").isEnabled()
                        && botao("listarBaixo").isEnabled() && botao("cadastrar").isEnabled()
                        && !botao("atualizar").isEnabled() && !botao("excluir").isEnabled()
                        && campo("tabela", JTable.class).isEnabled(), "controles restaurados");
                return null;
            });
        });
        caso("C08", dir -> {
            int antes = ProdutoDAO.contagemConsultas().getFirst();
            Estado estadoAnterior = estado();
            ProdutoDAO.falharConsulta = true;
            aprovar(dir.resolve("falha.csv"));
            mensagem(JOptionPane.WARNING_MESSAGE, "Falha de consulta");
            aguardarOcioso();
            igual(estadoAnterior, estado());
            igual(Set.of(), arquivos(dir));
            igual(antes + 1, ProdutoDAO.contagemConsultas().getFirst());
            igual(REFERENCIA, exportar(dir.resolve("manual.csv"), 4));
            igual(antes + 2, ProdutoDAO.contagemConsultas().getFirst());
            igual(Set.of("manual.csv"), arquivos(dir));
        });

        caso("D01", dir -> {
            Path destino = dir.resolve("confirmacao.csv");
            aprovar(destino);
            mensagem(JOptionPane.INFORMATION_MESSAGE, "Backup concluído", destino.toString(),
                    "Produtos exportados: 4");
            aguardarOcioso();
            verificar(Files.isRegularFile(destino), "arquivo confirmado");
        });
        caso("D02", dir -> {
            ProdutoDAO.falharConsulta = true;
            acionar("listarTodos");
            mensagem(JOptionPane.WARNING_MESSAGE, "Dados desatualizados");
            aguardarOcioso();
            verificar(edt(() -> !botao("backup").isEnabled()), "bloqueado com dados desatualizados");
            clicar("listarTodos");
            aguardarOcioso();
            verificar(edt(() -> botao("backup").isEnabled()), "habilitado após recarga");
            ProdutoDAO.lancarDepoisDeInserir = true;
            edt(() -> {
                campo("campoNome", JTextField.class).setText("Incerteza em memória");
                campo("campoQuantidade", JTextField.class).setText("1");
                return null;
            });
            acionar("cadastrar");
            mensagem(JOptionPane.WARNING_MESSAGE, "confirmar o resultado da escrita");
            aguardarOcioso();
            verificar(edt(() -> !botao("backup").isEnabled()), "bloqueado com escrita incerta");
            clicar("listarTodos");
            aguardarOcioso();
            verificar(edt(() -> botao("backup").isEnabled()), "habilitado após reconciliação");
            igual(Set.of(), arquivos(dir));
        });
    }

    private void comConsultaPendente(Path destino, Callable<?> verificacao) throws Exception {
        ProdutoDAO.Pausa pausa = new ProdutoDAO.Pausa();
        ProdutoDAO.pausarConsulta = pausa;
        try {
            aprovar(destino);
            verificar(pausa.iniciou().await(PRAZO, TimeUnit.SECONDS), "consulta simulada iniciada");
            verificacao.call();
        } finally {
            ProdutoDAO.pausarConsulta = null;
            pausa.liberar().countDown();
        }
    }

    private void caso(String id, Cenario cenario) {
        try {
            ProdutoDAO.reiniciar();
            edt(() -> {
                tela = new TelaPrincipal();
                tela.setVisible(true);
                return null;
            });
            aguardarOcioso();
            cenario.executar(Files.createDirectory(raiz.resolve(id)));
            aprovados++;
            System.out.println(id + " APROVADO");
        } catch (Exception | AssertionError erro) {
            reprovados++;
            System.out.println(id + " REPROVADO | " + erro);
        } finally {
            try {
                edt(() -> {
                    for (Window janela : Window.getWindows()) {
                        janela.dispose();
                    }
                    return null;
                });
            } catch (Exception erro) {
                throw new IllegalStateException("A EDT não respondeu à limpeza", erro);
            }
        }
    }

    private String exportar(Path destino, int quantidade) throws Exception {
        aprovar(destino);
        mensagem(JOptionPane.INFORMATION_MESSAGE, "Backup concluído", "Produtos exportados: " + quantidade);
        aguardarOcioso();
        Path arquivo = Files.exists(destino) ? destino : destino.resolveSibling(destino.getFileName() + ".csv");
        return Files.readString(arquivo, StandardCharsets.UTF_8);
    }

    private Seletor abrirSeletor() throws Exception {
        FutureTask<Void> clique = acionar("backup");
        esperar(() -> painel(JFileChooser.class) != null, "seletor de arquivo");
        return new Seletor(edt(() -> painel(JFileChooser.class)), clique);
    }

    private void aprovar(Path destino) throws Exception {
        Seletor seletor = abrirSeletor();
        escolher(seletor, destino);
        seletor.clique().get(PRAZO, TimeUnit.SECONDS);
    }

    private void escolher(Seletor seletor, Path destino) throws Exception {
        edt(() -> {
            seletor.componente().setSelectedFile(destino.toFile());
            seletor.componente().approveSelection();
            return null;
        });
    }

    private void cancelar(Seletor seletor) throws Exception {
        edt(() -> { seletor.componente().cancelSelection(); return null; });
        seletor.clique().get(PRAZO, TimeUnit.SECONDS);
    }

    private void mensagem(int tipo, String... trechos) throws Exception {
        esperar(() -> painel(JOptionPane.class) != null, "mensagem Swing");
        edt(() -> {
            JOptionPane painel = painel(JOptionPane.class);
            int observado = painel.getMessageType();
            String texto = String.valueOf(painel.getMessage());
            painel.setValue(JOptionPane.OK_OPTION);
            igual(tipo, observado);
            for (String trecho : trechos) {
                verificar(texto.contains(trecho), "Esperado: " + trecho + " | observado: " + texto);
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

    private FutureTask<Void> acionar(String nome) {
        FutureTask<Void> tarefa = new FutureTask<>(() -> {
            JButton botao = botao(nome);
            verificar(botao.isEnabled(), nome + " habilitado");
            botao.doClick(0);
            return null;
        });
        SwingUtilities.invokeLater(tarefa);
        return tarefa;
    }

    private void clicar(String nome) throws Exception {
        acionar(nome).get(PRAZO, TimeUnit.SECONDS);
    }

    private void aguardarOcioso() throws Exception {
        esperar(() -> !campo("ocupado", Boolean.class), "SwingWorker");
    }

    private Estado estado() throws Exception {
        return edt(() -> new Estado(campo("tabela", JTable.class).getSelectedRow(),
                campo("campoCodigo", JTextField.class).getText(), campo("campoNome", JTextField.class).getText(),
                campo("campoQuantidade", JTextField.class).getText(), rotulo("filtroExibido"),
                rotulo("totalProdutos"), rotulo("totalUnidades"), rotulo("totalBaixo")));
    }

    private String rotulo(String nome) throws Exception {
        return campo(nome, JLabel.class).getText();
    }

    private JButton botao(String nome) throws Exception {
        return campo(nome, JButton.class);
    }

    private <T> T campo(String nome, Class<T> tipo) throws Exception {
        var campo = TelaPrincipal.class.getDeclaredField(nome);
        campo.setAccessible(true);
        return tipo.cast(campo.get(tela));
    }

    private static Set<String> arquivos(Path dir) throws Exception {
        try (var lista = Files.list(dir)) {
            return lista.map(p -> p.getFileName().toString()).collect(Collectors.toSet());
        }
    }

    private static void esperar(Callable<Boolean> condicao, String alvo) throws Exception {
        long fim = System.nanoTime() + TimeUnit.SECONDS.toNanos(PRAZO);
        while (System.nanoTime() < fim) {
            if (edt(condicao)) {
                return;
            }
            Thread.sleep(25);
        }
        throw new AssertionError("Tempo limite: " + alvo);
    }

    private static <T> T edt(Callable<T> acao) throws Exception {
        FutureTask<T> tarefa = new FutureTask<>(acao);
        SwingUtilities.invokeLater(tarefa);
        return tarefa.get(PRAZO, TimeUnit.SECONDS);
    }

    private static void igual(Object esperado, Object obtido) {
        verificar(esperado.equals(obtido), "Esperado: " + esperado + " | observado: " + obtido);
    }

    private static void verificar(boolean condicao, String descricao) {
        if (!condicao) {
            throw new AssertionError(descricao);
        }
    }

    @FunctionalInterface
    private interface Cenario {
        void executar(Path diretorio) throws Exception;
    }
}

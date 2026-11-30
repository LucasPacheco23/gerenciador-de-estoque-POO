package br.com.estoque.view;

import br.com.estoque.dao.ProdutoDAO;
import br.com.estoque.model.Produto;
import br.com.estoque.util.BackupUtils;
import java.awt.BorderLayout;
import java.awt.Color;
import java.awt.Component;
import java.awt.Dimension;
import java.awt.FlowLayout;
import java.awt.Font;
import java.awt.GridLayout;
import java.awt.event.WindowAdapter;
import java.awt.event.WindowEvent;
import java.io.File;
import java.io.IOException;
import java.nio.file.FileAlreadyExistsException;
import java.nio.file.Files;
import java.nio.file.InvalidPathException;
import java.nio.file.LinkOption;
import java.nio.file.Path;
import java.sql.SQLException;
import java.text.NumberFormat;
import java.time.LocalDateTime;
import java.time.format.DateTimeFormatter;
import java.util.List;
import java.util.Locale;
import java.util.concurrent.ExecutionException;
import javax.swing.BorderFactory;
import javax.swing.Box;
import javax.swing.BoxLayout;
import javax.swing.JButton;
import javax.swing.JFileChooser;
import javax.swing.JFrame;
import javax.swing.JLabel;
import javax.swing.JOptionPane;
import javax.swing.JPanel;
import javax.swing.JScrollPane;
import javax.swing.JTable;
import javax.swing.JTextArea;
import javax.swing.JTextField;
import javax.swing.ListSelectionModel;
import javax.swing.SwingWorker;
import javax.swing.filechooser.FileNameExtensionFilter;
import javax.swing.table.DefaultTableCellRenderer;
import javax.swing.table.DefaultTableModel;

public class TelaPrincipal extends JFrame {
    private static final int LIMITE_ESTOQUE_BAIXO = 10;
    private static final Color AZUL_ESCURO = new Color(23, 45, 76);
    private static final Color FUNDO_ESTOQUE_BAIXO = new Color(255, 239, 209);
    private static final Color TEXTO_ESTOQUE_BAIXO = new Color(113, 49, 14);

    private final ProdutoDAO produtoDAO = new ProdutoDAO();
    private final JTextField campoCodigo = new JTextField("Automático");
    private final JTextField campoNome = new JTextField();
    private final JTextField campoQuantidade = new JTextField();
    private final JButton cadastrar = new JButton("Cadastrar");
    private final JButton atualizar = new JButton("Atualizar");
    private final JButton excluir = new JButton("Excluir");
    private final JButton limpar = new JButton("Limpar");
    private final JButton listarTodos = new JButton("Listar todos");
    private final JButton listarBaixo = new JButton("Estoque baixo (< 10)");
    private final JButton backup = new JButton("Gerar backup");
    private final JLabel totalProdutos = new JLabel("—");
    private final JLabel totalUnidades = new JLabel("—");
    private final JLabel totalBaixo = new JLabel("—");
    private final JLabel filtroExibido = new JLabel("Filtro: Listar todos");
    private final JLabel status = new JLabel("Sistema pronto.");
    private final DefaultTableModel modelo = new DefaultTableModel(
            new String[]{"Código", "Nome do produto", "Quantidade"}, 0) {
        @Override
        public boolean isCellEditable(int linha, int coluna) {
            return false;
        }

        @Override
        public Class<?> getColumnClass(int coluna) {
            return coluna == 1 ? String.class : Integer.class;
        }
    };
    private final JTable tabela = new JTable(modelo);

    private boolean ocupado;
    private boolean estoqueBaixoAtivo;
    private boolean dadosAtualizados;
    private boolean escritaIncerta;

    private record Dados(List<Produto> produtos, long cadastrados, long unidades, long estoqueBaixo) {}

    private record Resultado(Dados dados, boolean encontrado) {}

    private static final class FalhaConsultaBackup extends Exception {
        private FalhaConsultaBackup(Exception causa) {
            super(causa);
        }
    }

    @FunctionalInterface
    private interface Escrita {
        boolean executar() throws SQLException;
    }

    public TelaPrincipal() {
        super("Gerenciador de Estoque");
        construirInterface();
        registrarEventos();
        ajustarControles();
        carregar(false);
    }

    private void construirInterface() {
        setDefaultCloseOperation(JFrame.DO_NOTHING_ON_CLOSE);
        setMinimumSize(new Dimension(760, 600));
        setSize(1000, 700);
        setLocationRelativeTo(null);

        JPanel conteudo = new JPanel(new BorderLayout(0, 12));
        conteudo.setBorder(BorderFactory.createEmptyBorder(12, 16, 12, 16));
        JPanel topo = new JPanel();
        topo.setLayout(new BoxLayout(topo, BoxLayout.Y_AXIS));
        topo.add(criarCabecalho());
        topo.add(Box.createVerticalStrut(12));

        JPanel indicadores = new JPanel(new GridLayout(1, 3, 12, 0));
        indicadores.add(criarIndicador("Produtos cadastrados", totalProdutos));
        indicadores.add(criarIndicador("Unidades em estoque", totalUnidades));
        indicadores.add(criarIndicador("Produtos abaixo de 10", totalBaixo));
        topo.add(indicadores);
        topo.add(Box.createVerticalStrut(12));
        topo.add(criarFormulario());
        conteudo.add(topo, BorderLayout.NORTH);
        conteudo.add(criarPainelTabela(), BorderLayout.CENTER);
        status.setBorder(BorderFactory.createEmptyBorder(4, 0, 0, 0));
        conteudo.add(status, BorderLayout.SOUTH);
        setContentPane(conteudo);
    }

    private JPanel criarCabecalho() {
        JPanel painel = new JPanel(new GridLayout(2, 1, 0, 4));
        painel.setBackground(AZUL_ESCURO);
        painel.setBorder(BorderFactory.createEmptyBorder(14, 16, 14, 16));
        JLabel titulo = new JLabel("Gerenciador de Estoque");
        titulo.setForeground(Color.WHITE);
        titulo.setFont(titulo.getFont().deriveFont(Font.BOLD, 26f));
        JLabel subtitulo = new JLabel("Controle de produtos");
        subtitulo.setForeground(new Color(219, 232, 251));
        painel.add(titulo);
        painel.add(subtitulo);
        return painel;
    }

    private JPanel criarIndicador(String titulo, JLabel valor) {
        JPanel painel = new JPanel(new BorderLayout(0, 4));
        painel.setBorder(BorderFactory.createCompoundBorder(
                BorderFactory.createEtchedBorder(),
                BorderFactory.createEmptyBorder(8, 12, 8, 12)));
        valor.setFont(valor.getFont().deriveFont(Font.BOLD, 23f));
        painel.add(new JLabel(titulo), BorderLayout.NORTH);
        painel.add(valor, BorderLayout.CENTER);
        return painel;
    }

    private JPanel criarFormulario() {
        JPanel painel = new JPanel(new BorderLayout(0, 8));
        painel.setBorder(BorderFactory.createTitledBorder("Produto"));
        campoCodigo.setEditable(false);
        JPanel campos = new JPanel(new GridLayout(1, 3, 12, 0));
        campos.add(criarCampo("Código", campoCodigo));
        campos.add(criarCampo("Nome do produto", campoNome));
        campos.add(criarCampo("Quantidade em estoque", campoQuantidade));
        painel.add(campos, BorderLayout.CENTER);
        JPanel acoes = new JPanel(new FlowLayout(FlowLayout.LEADING, 8, 0));
        acoes.add(cadastrar);
        acoes.add(atualizar);
        acoes.add(excluir);
        acoes.add(limpar);
        painel.add(acoes, BorderLayout.SOUTH);
        return painel;
    }

    private JPanel criarCampo(String titulo, JTextField campo) {
        JPanel painel = new JPanel(new BorderLayout(0, 4));
        JLabel rotulo = new JLabel(titulo);
        rotulo.setLabelFor(campo);
        painel.add(rotulo, BorderLayout.NORTH);
        painel.add(campo, BorderLayout.CENTER);
        return painel;
    }

    private JPanel criarPainelTabela() {
        JPanel painel = new JPanel(new BorderLayout(0, 8));
        JPanel acoes = new JPanel(new BorderLayout(8, 0));
        JPanel filtros = new JPanel(new FlowLayout(FlowLayout.LEADING, 8, 0));
        filtros.add(listarTodos);
        filtros.add(listarBaixo);
        filtros.add(filtroExibido);
        acoes.add(filtros, BorderLayout.CENTER);
        String dica = "Exporta todos os produtos para um arquivo CSV.";
        backup.setToolTipText(dica);
        JPanel painelBackup = new JPanel(new BorderLayout());
        painelBackup.setToolTipText(dica);
        painelBackup.add(backup);
        acoes.add(painelBackup, BorderLayout.EAST);
        painel.add(acoes, BorderLayout.NORTH);

        tabela.setSelectionMode(ListSelectionModel.SINGLE_SELECTION);
        tabela.setAutoCreateRowSorter(true);
        tabela.getRowSorter().toggleSortOrder(0);
        tabela.setRowHeight(25);
        tabela.setFillsViewportHeight(true);
        tabela.getColumnModel().getColumn(0).setPreferredWidth(90);
        tabela.getColumnModel().getColumn(1).setPreferredWidth(540);
        tabela.getColumnModel().getColumn(2).setPreferredWidth(140);
        tabela.getColumnModel().getColumn(2).setCellRenderer(new DefaultTableCellRenderer() {
            @Override
            public Component getTableCellRendererComponent(JTable origem, Object valor,
                    boolean selecionado, boolean foco, int linha, int coluna) {
                super.getTableCellRendererComponent(origem, valor, selecionado, foco, linha, coluna);
                setHorizontalAlignment(RIGHT);
                setBackground(origem.getBackground());
                setForeground(origem.getForeground());
                if (selecionado) {
                    setBackground(origem.getSelectionBackground());
                    setForeground(origem.getSelectionForeground());
                } else if (valor instanceof Integer quantidade && quantidade < LIMITE_ESTOQUE_BAIXO) {
                    setBackground(FUNDO_ESTOQUE_BAIXO);
                    setForeground(TEXTO_ESTOQUE_BAIXO);
                }
                return this;
            }
        });
        painel.add(new JScrollPane(tabela), BorderLayout.CENTER);
        return painel;
    }

    private void registrarEventos() {
        addWindowListener(new WindowAdapter() {
            @Override
            public void windowClosing(WindowEvent evento) {
                if (ocupado) {
                    status.setText("Operação pendente. Aguarde a conclusão para fechar a janela.");
                } else {
                    dispose();
                }
            }
        });
        tabela.getSelectionModel().addListSelectionListener(evento -> {
            if (!evento.getValueIsAdjusting() && !ocupado) {
                preencherSelecao();
            }
        });
        cadastrar.addActionListener(evento -> cadastrarProduto());
        atualizar.addActionListener(evento -> atualizarProduto());
        excluir.addActionListener(evento -> excluirProduto());
        limpar.addActionListener(evento -> limparFormulario());
        listarTodos.addActionListener(evento -> carregar(false));
        listarBaixo.addActionListener(evento -> carregar(true));
        backup.addActionListener(evento -> selecionarDestinoBackup());
    }

    private int linhaSelecionada() {
        int linha = tabela.getSelectedRow();
        return linha < 0 ? -1 : tabela.convertRowIndexToModel(linha);
    }

    private void preencherSelecao() {
        int linha = linhaSelecionada();
        if (linha < 0) {
            limparFormulario();
            return;
        }
        campoCodigo.setText(modelo.getValueAt(linha, 0).toString());
        campoNome.setText((String) modelo.getValueAt(linha, 1));
        campoQuantidade.setText(modelo.getValueAt(linha, 2).toString());
        ajustarControles();
    }

    private void limparFormulario() {
        tabela.clearSelection();
        campoCodigo.setText("Automático");
        campoNome.setText("");
        campoQuantidade.setText("");
        ajustarControles();
    }

    private void ajustarControles() {
        boolean selecionado = tabela.getSelectedRow() >= 0;
        tabela.setEnabled(!ocupado);
        tabela.getTableHeader().setEnabled(!ocupado);
        campoNome.setEditable(!ocupado && !selecionado);
        campoQuantidade.setEditable(!ocupado);
        boolean podeEscrever = !ocupado && dadosAtualizados;
        cadastrar.setEnabled(podeEscrever && !selecionado);
        atualizar.setEnabled(podeEscrever && selecionado);
        excluir.setEnabled(podeEscrever && selecionado);
        limpar.setEnabled(!ocupado);
        listarTodos.setEnabled(!ocupado);
        listarBaixo.setEnabled(!ocupado);
        backup.setEnabled(!ocupado && dadosAtualizados && !escritaIncerta);
    }

    private void selecionarDestinoBackup() {
        if (!backup.isEnabled()) {
            return;
        }
        JFileChooser seletor = new JFileChooser();
        seletor.setDialogTitle("Salvar backup de estoque");
        seletor.setAcceptAllFileFilterUsed(false);
        seletor.setFileFilter(new FileNameExtensionFilter("Arquivos CSV (*.csv)", "csv"));
        String dataHora = LocalDateTime.now().format(DateTimeFormatter.ofPattern("yyyy-MM-dd_HHmmss"));
        seletor.setSelectedFile(new File("backup_estoque_" + dataHora + ".csv"));

        while (seletor.showSaveDialog(this) == JFileChooser.APPROVE_OPTION) {
            File selecionado = seletor.getSelectedFile();
            if (selecionado == null) {
                avisar("Escolha um arquivo para salvar o backup.");
                continue;
            }
            try {
                Path destino = selecionado.toPath().toAbsolutePath();
                Path nome = destino.getFileName();
                if (nome == null) {
                    avisar("Escolha um arquivo para salvar o backup.");
                    continue;
                }
                if (!nome.toString().toLowerCase(Locale.ROOT).endsWith(".csv")) {
                    destino = destino.resolveSibling(nome + ".csv");
                }
                if (Files.exists(destino, LinkOption.NOFOLLOW_LINKS)) {
                    avisar("Arquivos existentes não serão sobrescritos. Escolha outro nome.");
                    continue;
                }
                exportarBackup(destino);
                return;
            } catch (InvalidPathException | SecurityException erro) {
                avisar("Não foi possível usar o destino selecionado. Escolha outro arquivo.");
            }
        }
    }

    private void exportarBackup(Path destino) {
        ocupado = true;
        ajustarControles();
        status.setText("Gerando backup.");

        new SwingWorker<Integer, Void>() {
            @Override
            protected Integer doInBackground() throws IOException, FalhaConsultaBackup {
                List<Produto> produtos;
                try {
                    produtos = produtoDAO.listarTodos();
                } catch (SQLException | RuntimeException erro) {
                    throw new FalhaConsultaBackup(erro);
                }
                BackupUtils.gerarBackup(produtos, destino);
                return produtos.size();
            }

            @Override
            protected void done() {
                try {
                    int quantidade = get();
                    status.setText("Backup concluído. Produtos exportados: " + quantidade + ".");
                    JOptionPane.showMessageDialog(TelaPrincipal.this, "Backup concluído.\nArquivo: "
                            + destino + "\nProdutos exportados: " + quantidade,
                            "Backup de estoque", JOptionPane.INFORMATION_MESSAGE);
                } catch (InterruptedException erro) {
                    try {
                        avisar("Não foi possível confirmar a conclusão do backup. Confira o destino escolhido.");
                    } finally {
                        Thread.currentThread().interrupt();
                    }
                } catch (ExecutionException erro) {
                    avisar(mensagemFalhaBackup(erro.getCause()));
                } finally {
                    ocupado = false;
                    ajustarControles();
                }
            }
        }.execute();
    }

    private String mensagemFalhaBackup(Throwable erro) {
        if (erro instanceof FalhaConsultaBackup) {
            return "Falha de consulta: não foi possível consultar os produtos para o backup.";
        }
        if (erro instanceof FileAlreadyExistsException) {
            return "O destino já existe. Arquivos existentes não serão sobrescritos. Escolha outro nome.";
        }
        if (erro.getCause() instanceof UnsupportedOperationException) {
            return "O sistema de arquivos do destino é incompatível. Escolha outro local para o backup.";
        }
        return "Falha de gravação: não foi possível confirmar a conclusão do backup. "
                + "Confira o destino e se ele permite gravar arquivos e criar links físicos.";
    }

    private int lerQuantidade() {
        String texto = campoQuantidade.getText().strip();
        if (texto.isEmpty()) {
            throw new IllegalArgumentException("Informe a quantidade em estoque.");
        }
        int quantidade;
        try {
            quantidade = Integer.parseInt(texto);
        } catch (NumberFormatException erro) {
            throw new IllegalArgumentException("Informe uma quantidade inteira entre 0 e "
                    + Integer.MAX_VALUE + ".");
        }
        if (quantidade < 0) {
            throw new IllegalArgumentException("A quantidade não pode ser negativa.");
        }
        return quantidade;
    }

    private int codigoSelecionado() {
        int linha = linhaSelecionada();
        if (linha < 0) {
            throw new IllegalArgumentException("Selecione um produto na tabela.");
        }
        return (Integer) modelo.getValueAt(linha, 0);
    }

    private void cadastrarProduto() {
        try {
            Produto produto = new Produto(campoNome.getText(), lerQuantidade());
            executar(estoqueBaixoAtivo, () -> {
                produtoDAO.inserir(produto);
                return true;
            }, "Produto cadastrado com sucesso.");
        } catch (IllegalArgumentException erro) {
            avisar(erro.getMessage());
        }
    }

    private void atualizarProduto() {
        try {
            int codigo = codigoSelecionado();
            int quantidade = lerQuantidade();
            executar(estoqueBaixoAtivo, () -> produtoDAO.atualizarQuantidade(codigo, quantidade),
                    "Quantidade atualizada com sucesso.");
        } catch (IllegalArgumentException erro) {
            avisar(erro.getMessage());
        }
    }

    private void excluirProduto() {
        int codigo;
        try {
            codigo = codigoSelecionado();
        } catch (IllegalArgumentException erro) {
            avisar(erro.getMessage());
            return;
        }
        String nome = (String) modelo.getValueAt(linhaSelecionada(), 1);
        JTextArea mensagem = new JTextArea("Excluir o produto " + codigo + " (“" + nome + "”)?", 0, 36);
        mensagem.setLineWrap(true);
        mensagem.setWrapStyleWord(true);
        mensagem.setEditable(false);
        mensagem.setOpaque(false);
        mensagem.setFont(status.getFont());
        int resposta = JOptionPane.showConfirmDialog(this, mensagem,
                "Confirmar exclusão", JOptionPane.YES_NO_OPTION, JOptionPane.WARNING_MESSAGE);
        if (resposta == JOptionPane.YES_OPTION) {
            executar(estoqueBaixoAtivo, () -> produtoDAO.excluir(codigo),
                    "Produto excluído com sucesso.");
        }
    }

    private void carregar(boolean estoqueBaixo) {
        executar(estoqueBaixo, null, null);
    }

    private Dados consultar(boolean estoqueBaixo) throws SQLException {
        List<Produto> todos = produtoDAO.listarTodos();
        List<Produto> abaixo = todos.stream()
                .filter(p -> p.getQuantidade() < LIMITE_ESTOQUE_BAIXO)
                .toList();
        long unidades = todos.stream().mapToLong(Produto::getQuantidade).sum();
        return new Dados(estoqueBaixo ? abaixo : todos, todos.size(), unidades, abaixo.size());
    }

    private void executar(boolean estoqueBaixo, Escrita escrita, String sucesso) {
        if (ocupado || (escrita != null && !dadosAtualizados)) {
            return;
        }
        ocupado = true;
        ajustarControles();
        status.setText(escrita == null ? "Carregando produtos." : "Processando operação.");

        new SwingWorker<Resultado, Void>() {
            @Override
            protected Resultado doInBackground() throws SQLException {
                if (escrita == null) {
                    return new Resultado(consultar(estoqueBaixo), true);
                }
                if (!escrita.executar()) {
                    return new Resultado(null, false);
                }
                try {
                    return new Resultado(consultar(estoqueBaixo), true);
                } catch (SQLException | RuntimeException erro) {
                    return new Resultado(null, true);
                }
            }

            @Override
            protected void done() {
                try {
                    apresentarResultado(get(), estoqueBaixo, sucesso);
                } catch (InterruptedException erro) {
                    try {
                        tratarFalha(escrita != null);
                    } finally {
                        Thread.currentThread().interrupt();
                    }
                } catch (ExecutionException erro) {
                    tratarFalha(escrita != null);
                } finally {
                    ocupado = false;
                    ajustarControles();
                }
            }
        }.execute();
    }

    private void apresentarResultado(Resultado resultado, boolean estoqueBaixo, String sucesso) {
        if (!resultado.encontrado()) {
            invalidarDados();
            avisar("Produto não encontrado. Dados desatualizados. Recarregue a lista.");
            return;
        }
        if (resultado.dados() == null) {
            limparFormulario();
            invalidarDados();
            avisar(sucesso + " Falha ao recarregar. Dados desatualizados. Selecione um filtro.");
            return;
        }

        limparFormulario();
        Dados dados = resultado.dados();
        estoqueBaixoAtivo = estoqueBaixo;
        filtroExibido.setText(estoqueBaixo ? "Filtro: Estoque baixo" : "Filtro: Listar todos");
        modelo.setRowCount(0);
        for (Produto produto : dados.produtos()) {
            modelo.addRow(new Object[]{produto.getCodigo(), produto.getNome(), produto.getQuantidade()});
        }
        NumberFormat formato = NumberFormat.getIntegerInstance(Locale.forLanguageTag("pt-BR"));
        totalProdutos.setText(formato.format(dados.cadastrados()));
        totalUnidades.setText(formato.format(dados.unidades()));
        totalBaixo.setText(formato.format(dados.estoqueBaixo()));

        String mensagem = dados.produtos().isEmpty() ? "Nenhum produto encontrado." : "Sistema pronto.";
        dadosAtualizados = true;
        if (escritaIncerta) {
            escritaIncerta = false;
            status.setText("Dados atualizados. Verifique a alteração anterior antes de tentar novamente.");
        } else {
            status.setText(sucesso == null ? mensagem
                    : dados.produtos().isEmpty() ? sucesso + " " + mensagem : sucesso);
        }
    }

    private void tratarFalha(boolean falhaNaEscrita) {
        invalidarDados();
        if (falhaNaEscrita) {
            escritaIncerta = true;
            avisar("Não foi possível confirmar o resultado da escrita. Dados desatualizados. "
                    + "Recarregue a lista e verifique se a alteração foi efetivada antes de tentar novamente.");
        } else if (escritaIncerta) {
            avisar("Dados desatualizados. Falha na consulta. O resultado da escrita continua incerto.");
        } else {
            avisar("Dados desatualizados. Falha na consulta. Verifique a conexão e tente listar novamente.");
        }
    }

    private void invalidarDados() {
        dadosAtualizados = false;
        tabela.clearSelection();
        campoCodigo.setText("Automático");
        modelo.setRowCount(0);
        totalProdutos.setText("—");
        totalUnidades.setText("—");
        totalBaixo.setText("—");
    }

    private void avisar(String mensagem) {
        status.setText(mensagem);
        JOptionPane.showMessageDialog(this, mensagem, "Gerenciador de Estoque", JOptionPane.WARNING_MESSAGE);
    }
}

package br.com.estoque.dao;

import br.com.estoque.model.Produto;
import java.sql.SQLException;
import java.util.List;
import java.util.Map;
import java.util.TreeMap;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;
import javax.swing.SwingUtilities;

public class ProdutoDAO {
    public record Registro(int codigo, String nome, int quantidade) {}
    public record Pausa(CountDownLatch iniciou, CountDownLatch liberar) {
        public Pausa() {
            this(new CountDownLatch(1), new CountDownLatch(1));
        }
    }

    private static final Map<Integer, Registro> dados = new TreeMap<>();
    private static int escritas;
    private static int consultasTodos;
    private static int consultasBaixo;
    private static int proximoCodigo;
    public static volatile boolean falharConsulta;
    public static volatile boolean lancarAntesDeEscrever;
    public static volatile boolean lancarDepoisDeInserir;
    public static volatile boolean falharAposEscrita;
    public static volatile Pausa pausarEscrita;
    public static volatile Pausa pausarConsulta;

    public static synchronized void reiniciar() {
        dados.clear();
        dados.put(1, new Registro(1, "Teclado", 15));
        dados.put(2, new Registro(2, "Mouse", 20));
        dados.put(3, new Registro(3, "Monitor", 3));
        dados.put(4, new Registro(4, "Cabo HDMI", 10));
        proximoCodigo = 5;
        escritas = 0;
        consultasTodos = 0;
        consultasBaixo = 0;
        lancarAntesDeEscrever = false;
        lancarDepoisDeInserir = false;
        falharConsulta = false;
        falharAposEscrita = false;
        pausarEscrita = null;
        pausarConsulta = null;
    }

    public static synchronized List<Registro> snapshot() {
        return List.copyOf(dados.values());
    }

    public static synchronized int escritas() {
        return escritas;
    }

    public static synchronized List<Integer> contagemConsultas() {
        return List.of(consultasTodos, consultasBaixo);
    }

    public static synchronized int adicionar(String nome, int quantidade) {
        int codigo = proximoCodigo++;
        dados.put(codigo, new Registro(codigo, nome, quantidade));
        return codigo;
    }

    public static synchronized void removerExternamente(int codigo) {
        dados.remove(codigo);
    }

    public List<Produto> listarTodos() throws SQLException {
        return consultar(false);
    }

    public List<Produto> listarEstoqueBaixo() throws SQLException {
        return consultar(true);
    }

    private List<Produto> consultar(boolean abaixoDeDez) throws SQLException {
        exigirForaDaEdt();
        synchronized (ProdutoDAO.class) {
            if (abaixoDeDez) {
                consultasBaixo++;
            } else {
                consultasTodos++;
            }
        }
        Pausa pausa = pausarConsulta;
        if (pausa != null) {
            pausa.iniciou().countDown();
            try {
                if (!pausa.liberar().await(20, TimeUnit.SECONDS)) {
                    throw new SQLException("Tempo limite da consulta simulada");
                }
            } catch (InterruptedException erro) {
                Thread.currentThread().interrupt();
                throw new SQLException("Consulta simulada interrompida", erro);
            }
        }
        if (falharConsulta) {
            falharConsulta = false;
            throw new SQLException("Falha de conexão simulada", "08001");
        }
        return snapshot().stream()
                .filter(p -> !abaixoDeDez || p.quantidade() < 10)
                .map(p -> new Produto(p.codigo(), p.nome(), p.quantidade()))
                .toList();
    }

    public Produto inserir(Produto produto) throws SQLException {
        prepararEscrita();
        int codigo = adicionar(produto.getNome(), produto.getQuantidade());
        if (lancarDepoisDeInserir) {
            lancarDepoisDeInserir = false;
            throw new SQLException("Resposta perdida após inserir");
        }
        return new Produto(codigo, produto.getNome(), produto.getQuantidade());
    }

    public boolean atualizarQuantidade(int codigo, int quantidade) throws SQLException {
        prepararEscrita();
        synchronized (ProdutoDAO.class) {
            Registro produto = dados.get(codigo);
            if (produto == null) {
                return false;
            }
            dados.put(codigo, new Registro(codigo, produto.nome(), quantidade));
            return true;
        }
    }

    public boolean excluir(int codigo) throws SQLException {
        prepararEscrita();
        synchronized (ProdutoDAO.class) {
            return dados.remove(codigo) != null;
        }
    }

    private static void prepararEscrita() throws SQLException {
        exigirForaDaEdt();
        Pausa pausa = pausarEscrita;
        if (pausa != null) {
            pausa.iniciou().countDown();
            try {
                if (!pausa.liberar().await(20, TimeUnit.SECONDS)) {
                    throw new SQLException("Tempo limite da escrita simulada");
                }
            } catch (InterruptedException erro) {
                Thread.currentThread().interrupt();
                throw new SQLException("Escrita simulada interrompida", erro);
            }
        }
        synchronized (ProdutoDAO.class) {
            escritas++;
            if (lancarAntesDeEscrever) {
                lancarAntesDeEscrever = false;
                throw new SQLException("Falha antes da escrita");
            }
            if (falharAposEscrita) {
                falharAposEscrita = false;
                falharConsulta = true;
            }
        }
    }

    private static void exigirForaDaEdt() {
        if (SwingUtilities.isEventDispatchThread()) {
            throw new AssertionError("DAO chamado na EDT");
        }
    }
}

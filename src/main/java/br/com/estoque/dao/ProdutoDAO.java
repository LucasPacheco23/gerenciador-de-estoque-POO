package br.com.estoque.dao;

import br.com.estoque.database.Conexao;
import br.com.estoque.model.Produto;
import java.sql.Connection;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Statement;
import java.util.ArrayList;
import java.util.List;

public class ProdutoDAO {
    public Produto inserir(Produto produto) throws SQLException {
        if (produto == null) {
            throw new IllegalArgumentException("O produto é obrigatório.");
        }
        if (produto.getCodigo() != 0) {
            throw new IllegalArgumentException("O produto a inserir deve ter código zero.");
        }

        String nome = produto.getNome();
        int quantidade = produto.getQuantidade();
        String sql = "INSERT INTO produtos (nome, quantidade) VALUES (?, ?)";
        try (Connection conexao = Conexao.getConnection();
             PreparedStatement comando = conexao.prepareStatement(sql, Statement.RETURN_GENERATED_KEYS)) {
            comando.setString(1, nome);
            comando.setInt(2, quantidade);
            if (comando.executeUpdate() != 1) {
                throw new SQLException("A inserção deveria afetar exatamente um produto.");
            }

            try (ResultSet chaves = comando.getGeneratedKeys()) {
                if (!chaves.next()) {
                    throw new SQLException("O banco não retornou o código do produto inserido.");
                }
                int codigo = chaves.getInt(1);
                if (codigo <= 0) {
                    throw new SQLException("O banco retornou um código inválido para o produto inserido.");
                }
                return new Produto(codigo, nome, quantidade);
            }
        }
    }

    public boolean excluir(int codigo) throws SQLException {
        validarCodigo(codigo);

        String sql = "DELETE FROM produtos WHERE codigo = ?";
        try (Connection conexao = Conexao.getConnection();
             PreparedStatement comando = conexao.prepareStatement(sql)) {
            comando.setInt(1, codigo);
            return comando.executeUpdate() == 1;
        }
    }

    public boolean atualizarQuantidade(int codigo, int quantidade) throws SQLException {
        validarCodigo(codigo);
        if (quantidade < 0) {
            throw new IllegalArgumentException("A quantidade do produto não pode ser negativa.");
        }

        String sql = "UPDATE produtos SET quantidade = ? WHERE codigo = ?";
        try (Connection conexao = Conexao.getConnection()) {
            conexao.setAutoCommit(false);
            try {
                // Mantém a linha existente bloqueada até a conclusão da atualização.
                boolean existe = bloquearProduto(conexao, codigo);
                if (existe) {
                    try (PreparedStatement comando = conexao.prepareStatement(sql)) {
                        comando.setInt(1, quantidade);
                        comando.setInt(2, codigo);
                        comando.executeUpdate();
                    }
                }
                conexao.commit();
                return existe;
            } catch (SQLException erro) {
                try {
                    conexao.rollback();
                } catch (SQLException erroRollback) {
                    erro.addSuppressed(erroRollback);
                }
                throw erro;
            }
        }
    }

    public List<Produto> listarTodos() throws SQLException {
        return listar("SELECT codigo, nome, quantidade FROM produtos ORDER BY codigo");
    }

    public List<Produto> listarEstoqueBaixo() throws SQLException {
        return listar("SELECT codigo, nome, quantidade FROM produtos WHERE quantidade < 10 ORDER BY codigo");
    }

    private List<Produto> listar(String sql) throws SQLException {
        List<Produto> produtos = new ArrayList<>();
        try (Connection conexao = Conexao.getConnection();
             PreparedStatement comando = conexao.prepareStatement(sql);
             ResultSet resultados = comando.executeQuery()) {
            while (resultados.next()) {
                produtos.add(mapearProduto(resultados));
            }
        }
        return produtos;
    }

    private boolean bloquearProduto(Connection conexao, int codigo) throws SQLException {
        String sql = "SELECT codigo FROM produtos WHERE codigo = ? FOR UPDATE";
        try (PreparedStatement comando = conexao.prepareStatement(sql)) {
            comando.setInt(1, codigo);
            try (ResultSet resultado = comando.executeQuery()) {
                return resultado.next();
            }
        }
    }

    private Produto mapearProduto(ResultSet rs) throws SQLException {
        return new Produto(rs.getInt("codigo"), rs.getString("nome"), rs.getInt("quantidade"));
    }

    private void validarCodigo(int codigo) {
        if (codigo <= 0) {
            throw new IllegalArgumentException("O código do produto deve ser positivo.");
        }
    }
}

package br.com.estoque.database;

import java.sql.Connection;
import java.sql.DriverManager;
import java.sql.SQLException;

public final class Conexao {
    private Conexao() {
    }

    public static Connection getConnection() throws SQLException {
        String url = obterVariavel("ESTOQUE_DB_URL");
        String usuario = obterVariavel("ESTOQUE_DB_USER");
        String senha = obterVariavel("ESTOQUE_DB_PASSWORD");

        return DriverManager.getConnection(url, usuario, senha);
    }

    private static String obterVariavel(String nome) throws SQLException {
        String valor = System.getenv(nome);
        if (valor == null || valor.isBlank()) {
            throw new SQLException("Configure a variável de ambiente " + nome + " com um valor não vazio.");
        }
        return valor;
    }
}

package br.com.estoque.model;

public class Produto {
    private final int codigo;
    private final String nome;
    private int quantidade;

    public Produto(String nome, int quantidade) {
        this(nome, quantidade, 0);
    }

    public Produto(int codigo, String nome, int quantidade) {
        this(nome, quantidade, validarCodigo(codigo));
    }

    private Produto(String nome, int quantidade, int codigo) {
        this.codigo = codigo;
        this.nome = normalizarNome(nome);
        this.quantidade = validarQuantidade(quantidade);
    }

    public int getCodigo() {
        return codigo;
    }

    public String getNome() {
        return nome;
    }

    public int getQuantidade() {
        return quantidade;
    }

    public void setQuantidade(int quantidade) {
        this.quantidade = validarQuantidade(quantidade);
    }

    private static int validarCodigo(int codigo) {
        if (codigo <= 0) {
            throw new IllegalArgumentException("O código do produto cadastrado deve ser positivo.");
        }
        return codigo;
    }

    private static String normalizarNome(String nome) {
        if (nome == null) {
            throw new IllegalArgumentException("O nome do produto é obrigatório.");
        }

        String normalizado = nome.strip();
        if (normalizado.isEmpty()) {
            throw new IllegalArgumentException("O nome do produto não pode estar em branco.");
        }
        if (normalizado.codePointCount(0, normalizado.length()) > 150) {
            throw new IllegalArgumentException("O nome do produto deve ter no máximo 150 caracteres.");
        }
        return normalizado;
    }

    private static int validarQuantidade(int quantidade) {
        if (quantidade < 0) {
            throw new IllegalArgumentException("A quantidade do produto não pode ser negativa.");
        }
        return quantidade;
    }
}

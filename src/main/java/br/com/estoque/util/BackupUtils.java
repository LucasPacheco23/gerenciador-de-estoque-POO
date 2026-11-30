package br.com.estoque.util;

import br.com.estoque.model.Produto;
import java.io.BufferedWriter;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.FileAlreadyExistsException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashSet;
import java.util.List;
import java.util.Set;

public final class BackupUtils {
    private BackupUtils() {
    }

    public static void gerarBackup(List<Produto> produtos, Path destino) throws IOException {
        if (produtos == null || destino == null) {
            throw new IllegalArgumentException("A lista de produtos e o destino são obrigatórios.");
        }
        List<Produto> ordenados = validarEOrdenar(produtos);
        Path arquivo = destino.toAbsolutePath();
        if (arquivo.getParent() == null) {
            throw new FileAlreadyExistsException(arquivo.toString());
        }
        Path temporario = Files.createTempFile(arquivo.getParent(), ".backup-", ".tmp");
        try {
            gravarCsv(ordenados, temporario);
            // Cria o nome definitivo sem substituir uma entrada existente.
            try {
                Files.createLink(arquivo, temporario);
            } catch (UnsupportedOperationException erro) {
                throw new IOException("O sistema de arquivos não permite publicar o backup por link físico.", erro);
            }
        } catch (IOException | RuntimeException | Error erro) {
            try {
                Files.deleteIfExists(temporario);
            } catch (IOException | RuntimeException falhaLimpeza) {
                erro.addSuppressed(falhaLimpeza);
            }
            throw erro;
        }
        Files.delete(temporario);
    }

    private static List<Produto> validarEOrdenar(List<Produto> produtos) {
        List<Produto> ordenados = new ArrayList<>(produtos);
        Set<Integer> codigos = new HashSet<>();
        for (Produto produto : ordenados) {
            if (produto == null || produto.getCodigo() <= 0) {
                throw new IllegalArgumentException("Cada produto deve estar cadastrado e ter código positivo.");
            }
            if (!codigos.add(produto.getCodigo())) {
                throw new IllegalArgumentException("A lista contém códigos de produto duplicados.");
            }
        }
        ordenados.sort(Comparator.comparingInt(Produto::getCodigo));
        return ordenados;
    }

    private static void gravarCsv(List<Produto> produtos, Path arquivo) throws IOException {
        try (BufferedWriter escritor = Files.newBufferedWriter(arquivo, StandardCharsets.UTF_8)) {
            escritor.write("codigo;nome;quantidade\n");
            for (Produto produto : produtos) {
                escritor.write(Integer.toString(produto.getCodigo()));
                escritor.write(';');
                escritor.write(escapar(produto.getNome()));
                escritor.write(';');
                escritor.write(Integer.toString(produto.getQuantidade()));
                escritor.write('\n');
            }
        }
    }

    private static String escapar(String nome) {
        if (nome.indexOf(';') >= 0 || nome.indexOf('"') >= 0
                || nome.indexOf('\r') >= 0 || nome.indexOf('\n') >= 0) {
            return "\"" + nome.replace("\"", "\"\"") + "\"";
        }
        return nome;
    }
}

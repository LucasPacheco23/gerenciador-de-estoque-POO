import br.com.estoque.model.Produto;
import br.com.estoque.util.BackupUtils;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.FileAlreadyExistsException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.Set;
import java.util.stream.Collectors;

public class VerificarBackup {
    private static final String CABECALHO = "codigo;nome;quantidade\n";
    private static final String REFERENCIA = CABECALHO
            + "1;Teclado;15\n2;Mouse;20\n3;Monitor;3\n4;Cabo HDMI;10\n";
    private static final List<Produto> PRODUTOS = List.of(new Produto(1, "Teclado", 15),
            new Produto(2, "Mouse", 20), new Produto(3, "Monitor", 3), new Produto(4, "Cabo HDMI", 10));

    private final Path raiz;
    private int aprovados;
    private int reprovados;

    private VerificarBackup(Path raiz) {
        this.raiz = raiz;
    }

    public static void main(String[] args) throws IOException {
        Path base = Path.of("target", "testes-backup");
        VerificarBackup suite = new VerificarBackup(Files.createTempDirectory(base, "execucao-"));
        System.out.println("Diretório de resultados: " + suite.raiz);
        suite.executar();
        System.out.printf("TOTAL aprovados=%d reprovados=%d não executados=%d%n",
                suite.aprovados, suite.reprovados, 24 - suite.aprovados - suite.reprovados);
        if (suite.aprovados != 24) {
            System.exit(1);
        }
    }

    private void executar() {
        caso("A01", dir -> igual(CABECALHO + "1;Teclado;15\n", exportar(dir, List.of(PRODUTOS.getFirst()))));
        caso("A02", dir -> igual(REFERENCIA, exportar(dir, PRODUTOS)));
        caso("A03", dir -> verificar(exportar(dir, PRODUTOS).startsWith(CABECALHO), "Cabeçalho incorreto"));
        caso("A04", dir -> igual(CABECALHO + "27;Peça;406\n",
                exportar(dir, List.of(new Produto(27, "Peça", 406)))));
        caso("A05", dir -> igual(REFERENCIA, exportar(dir, PRODUTOS.reversed())));
        caso("A06", dir -> igual(CABECALHO, exportar(dir, List.of())));

        nome("B01", "Câmera óptica", "Câmera óptica");
        nome("B02", "Controle 🎮 𐐷", "Controle 🎮 𐐷");
        nome("B03", "Cabo;HDMI", "\"Cabo;HDMI\"");
        nome("B04", "Tela \"4K\"", "\"Tela \"\"4K\"\"\"");
        nome("B05", "Linha 1\nLinha 2", "\"Linha 1\nLinha 2\"");
        nome("B06", "Linha 1\r\nLinha 2", "\"Linha 1\r\nLinha 2\"");
        nome("B07", "Peça;\"A\"\rB\nC", "\"Peça;\"\"A\"\"\rB\nC\"");
        caso("B08", dir -> {
            Path arquivo = dir.resolve("backup.csv");
            BackupUtils.gerarBackup(List.of(new Produto(1, "é🎮", 0)), arquivo);
            byte[] esperado = (CABECALHO + "1;é🎮;0\n").getBytes(StandardCharsets.UTF_8);
            verificar(Arrays.equals(esperado, Files.readAllBytes(arquivo)), "Bytes diferentes de UTF-8 sem BOM");
        });

        invalido("C01", null);
        caso("C02", dir -> {
            esperar(IllegalArgumentException.class, () -> BackupUtils.gerarBackup(PRODUTOS, null));
            igual(Set.of(), arquivos(dir));
        });
        invalido("C03", Arrays.asList(PRODUTOS.getFirst(), null));
        invalido("C04", List.of(new Produto("Sem código", 5)));
        invalido("C05", List.of(PRODUTOS.getFirst(), new Produto(1, "Duplicado", 0)));
        caso("C06", dir -> {
            List<Produto> entrada = new ArrayList<>(List.of(new Produto(2, "B", 15), new Produto(1, "A", 8)));
            List<Produto> objetos = List.copyOf(entrada);
            List<List<?>> antes = valores(entrada);
            igual(CABECALHO + "1;A;8\n2;B;15\n", exportar(dir, entrada));
            verificar(entrada.size() == objetos.size() && entrada.get(0) == objetos.get(0)
                    && entrada.get(1) == objetos.get(1), "Ordem ou identidade alterada");
            igual(antes, valores(entrada));
        });

        caso("D01", dir -> {
            Path destino = dir.resolve("backup.csv");
            byte[] original = {0, 1, -1, 36};
            Files.write(destino, original);
            esperar(FileAlreadyExistsException.class, () -> BackupUtils.gerarBackup(PRODUTOS, destino));
            verificar(Arrays.equals(original, Files.readAllBytes(destino)), "Conteúdo original alterado");
        });
        caso("D02", dir -> {
            Path pai = dir.resolve("ausente");
            esperar(IOException.class, () -> BackupUtils.gerarBackup(PRODUTOS, pai.resolve("backup.csv")));
            igual(Set.of(), arquivos(dir));
        });
        caso("D03", dir -> {
            Path destino = Files.createDirectory(dir.resolve("pasta.csv"));
            esperar(FileAlreadyExistsException.class, () -> BackupUtils.gerarBackup(PRODUTOS, destino));
            verificar(Files.isDirectory(destino), "O diretório foi alterado");
            igual(Set.of(), arquivos(destino));
        });
        caso("D04", dir -> {
            igual(REFERENCIA, exportar(dir, PRODUTOS));
            igual(Set.of("backup.csv"), arquivos(dir));
            // A segunda chamada grava o temporário antes de falhar na criação do link.
            esperar(FileAlreadyExistsException.class,
                    () -> BackupUtils.gerarBackup(List.of(), dir.resolve("backup.csv")));
            igual(Set.of("backup.csv"), arquivos(dir));
            igual(REFERENCIA, Files.readString(dir.resolve("backup.csv"), StandardCharsets.UTF_8));
        });
    }

    private void nome(String id, String bruto, String campo) {
        // Compara o arquivo inteiro. LF e CRLF internos pertencem ao mesmo campo.
        caso(id, dir -> igual(CABECALHO + "1;" + campo + ";8\n2;Seguinte;9\n",
                exportar(dir, List.of(new Produto(1, bruto, 8), new Produto(2, "Seguinte", 9)))));
    }

    private void invalido(String id, List<Produto> produtos) {
        caso(id, dir -> {
            esperar(IllegalArgumentException.class, () -> BackupUtils.gerarBackup(produtos, dir.resolve("backup.csv")));
            igual(Set.of(), arquivos(dir));
        });
    }

    private void caso(String id, Cenario cenario) {
        try {
            cenario.executar(Files.createDirectory(raiz.resolve(id)));
            aprovados++;
            System.out.println(id + " APROVADO");
        } catch (Exception | AssertionError erro) {
            reprovados++;
            System.out.println(id + " REPROVADO | " + erro);
        }
    }

    private static String exportar(Path dir, List<Produto> produtos) throws IOException {
        Path arquivo = dir.resolve("backup.csv");
        BackupUtils.gerarBackup(produtos, arquivo);
        return Files.readString(arquivo, StandardCharsets.UTF_8);
    }

    private static Set<String> arquivos(Path dir) throws IOException {
        try (var caminhos = Files.list(dir)) {
            return caminhos.map(path -> path.getFileName().toString()).collect(Collectors.toSet());
        }
    }

    private static List<List<?>> valores(List<Produto> produtos) {
        List<List<?>> linhas = new ArrayList<>();
        for (Produto produto : produtos) {
            linhas.add(List.of(produto.getCodigo(), produto.getNome(), produto.getQuantidade()));
        }
        return linhas;
    }

    private static void esperar(Class<? extends Exception> tipo, Acao acao) throws Exception {
        try {
            acao.executar();
        } catch (Exception erro) {
            if (tipo.isInstance(erro)) {
                return;
            }
            throw erro;
        }
        throw new AssertionError("Esperada " + tipo.getSimpleName());
    }

    private static void igual(Object esperado, Object obtido) {
        verificar(esperado.equals(obtido), "Esperado: " + esperado + " | Obtido: " + obtido);
    }

    private static void verificar(boolean condicao, String mensagem) {
        if (!condicao) {
            throw new AssertionError(mensagem);
        }
    }

    @FunctionalInterface
    private interface Cenario {
        void executar(Path diretorio) throws Exception;
    }

    @FunctionalInterface
    private interface Acao {
        void executar() throws Exception;
    }
}

package br.com.estoque;

import br.com.estoque.view.TelaPrincipal;
import javax.swing.SwingUtilities;
import javax.swing.UIManager;
import javax.swing.UnsupportedLookAndFeelException;

public class Main {
    public static void main(String[] args) {
        SwingUtilities.invokeLater(() -> {
            configurarAparencia();
            new TelaPrincipal().setVisible(true);
        });
    }

    private static void configurarAparencia() {
        try {
            UIManager.setLookAndFeel(UIManager.getSystemLookAndFeelClassName());
        } catch (ReflectiveOperationException | UnsupportedLookAndFeelException erro) {
            // Mantém a aparência padrão do Swing quando a nativa está indisponível.
        }
    }
}

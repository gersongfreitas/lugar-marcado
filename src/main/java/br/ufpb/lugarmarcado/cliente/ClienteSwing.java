package br.ufpb.lugarmarcado.cliente;

import java.awt.BorderLayout;
import java.awt.Color;
import java.awt.GridLayout;
import java.io.IOException;
import java.util.HashSet;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.Callable;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.function.Consumer;
import javax.swing.BorderFactory;
import javax.swing.JButton;
import javax.swing.JFrame;
import javax.swing.JLabel;
import javax.swing.JPanel;
import javax.swing.SwingUtilities;
import javax.swing.WindowConstants;

/**
 * Cliente gráfico: um botão por assento, colorido pelo estado.
 *
 * Regra do Swing: a interface só pode ser lida e alterada pela Event Dispatch Thread (EDT).
 * Por isso os campos de estado abaixo são usados só na EDT, e toda chamada de rede roda fora dela
 * (senão a janela congelaria esperando o servidor) e devolve o resultado com invokeLater.
 */
public class ClienteSwing {

    static final int COLUNAS = 20;

    /** Texto e cor de um assento. O texto (letra) garante que a informação não depende só da cor. */
    record Aparencia(String rotulo, Color cor) {}

    static Aparencia aparencia(char estado, boolean meu, boolean selecionado) {
        Aparencia base = meu ? new Aparencia("SEU", new Color(0x4A90E2))
                : switch (estado) {
                    case 'L' -> new Aparencia("L", new Color(0x7ED321));
                    case 'R' -> new Aparencia("R", new Color(0xF5A623));
                    default -> new Aparencia("V", new Color(0xD0021B));
                };
        return selecionado ? new Aparencia("[" + base.rotulo() + "]", base.cor().darker()) : base;
    }

    private final ConexaoServidor conexao;
    private final int sessao;

    // Rede fora da EDT. UMA thread (virtual) para a conexão principal: ConexaoServidor não é thread-safe,
    // então os pedidos precisam sair um de cada vez, na ordem em que o usuário clicou.
    private final ExecutorService rede = Executors.newSingleThreadExecutor(Thread.ofVirtual().factory());

    // Estado da tela: só a EDT lê e escreve, então não precisa de trava.
    private String estados = "";
    private final Set<Integer> selecionados = new HashSet<>();
    private final Set<Integer> meus = new HashSet<>();
    private JButton[] botoes = new JButton[0];

    private final JFrame janela = new JFrame();
    private final JPanel grade = new JPanel(new GridLayout(0, COLUNAS, 2, 2));
    private final JLabel status = new JLabel(" ");

    public ClienteSwing(ConexaoServidor conexao, int sessao) {
        this.conexao = conexao;
        this.sessao = sessao;
    }

    /** Monta a janela. Chamado na EDT. */
    private void mostrar() {
        janela.setTitle("Lugar Marcado - sessão " + sessao);
        janela.setDefaultCloseOperation(WindowConstants.DISPOSE_ON_CLOSE);
        janela.addWindowListener(new java.awt.event.WindowAdapter() {
            @Override
            public void windowClosed(java.awt.event.WindowEvent e) {
                fechar();
            }
        });
        JLabel legenda = new JLabel("Legenda: L = livre (verde)   R = reservado (laranja)   V = vendido (vermelho)"
                + "   SEU = sua reserva (azul)   [ ] = selecionado");
        legenda.setBorder(BorderFactory.createEmptyBorder(4, 4, 4, 4));
        janela.add(legenda, BorderLayout.NORTH);
        janela.add(grade, BorderLayout.CENTER);
        janela.add(status, BorderLayout.SOUTH);
        janela.setSize(1100, 600);
        janela.setVisible(true);
        naRede(() -> conexao.mapa(sessao), this::desenhar);
    }

    /**
     * Roda o pedido na thread de rede e entrega a resposta na EDT (invokeLater), que é a única
     * thread que pode mexer nos componentes.
     */
    private void naRede(Callable<String> pedido, Consumer<String> naTela) {
        rede.execute(() -> {
            try {
                String resposta = pedido.call();
                SwingUtilities.invokeLater(() -> naTela.accept(resposta));
            } catch (Exception e) {
                SwingUtilities.invokeLater(() -> status.setText("Erro de comunicação: " + e.getMessage()));
            }
        });
    }

    /** Recria a grade com o mapa recebido. Na EDT. */
    private void desenhar(String mapa) {
        estados = mapa;
        grade.removeAll();
        botoes = new JButton[mapa.length()];
        for (int i = 0; i < mapa.length(); i++) {
            int numero = i + 1;
            JButton b = new JButton();
            b.setOpaque(true);
            b.setBorderPainted(false);
            b.addActionListener(e -> alternarSelecao(numero));
            botoes[i] = b;
            grade.add(b);
            pintar(numero);
        }
        grade.revalidate();
        grade.repaint();
    }

    private void pintar(int numero) {
        Aparencia a = aparencia(estados.charAt(numero - 1), meus.contains(numero), selecionados.contains(numero));
        JButton b = botoes[numero - 1];
        b.setText("<html><center>" + numero + "<br>" + a.rotulo() + "</center></html>");
        b.setBackground(a.cor());
        b.setToolTipText("Assento " + numero + ": " + a.rotulo());
    }

    private void alternarSelecao(int numero) {
        if (!selecionados.remove(numero)) {
            selecionados.add(numero);
        }
        pintar(numero);
        status.setText("Selecionados: " + selecionados);
    }

    private void fechar() {
        rede.execute(() -> {
            try {
                conexao.sair();
            } catch (IOException e) {
                // a conexão já caiu; nada a avisar
            }
        });
        rede.shutdown();
    }

    public static void main(String[] args) throws IOException {
        Map<String, String> a = Argumentos.ler(args);
        String host = a.getOrDefault("host", "localhost");
        int porta = Integer.parseInt(a.getOrDefault("porta", "5000"));
        int sessao = Integer.parseInt(a.getOrDefault("sessao", "1"));
        ClienteSwing cliente = new ClienteSwing(new ConexaoServidor(host, porta), sessao);
        SwingUtilities.invokeLater(cliente::mostrar); // a janela nasce na EDT
    }
}

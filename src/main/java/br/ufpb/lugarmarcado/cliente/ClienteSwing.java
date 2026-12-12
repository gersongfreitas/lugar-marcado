package br.ufpb.lugarmarcado.cliente;

import java.awt.BorderLayout;
import java.awt.Color;
import java.awt.GridLayout;
import java.io.IOException;
import java.util.HashSet;
import java.util.List;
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
import javax.swing.Timer;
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

    /** Uma notificação UDP "ASSENTO <sessao> <numero> <ESTADO>" já interpretada. */
    record Mudanca(int sessao, int numero, char letra) {

        static Mudanca de(String linha) {
            String[] p = linha.trim().split(" ");
            if (p.length != 4 || !p[0].equals("ASSENTO")) {
                throw new IllegalArgumentException("notificação inválida: " + linha);
            }
            return new Mudanca(Integer.parseInt(p[1]), Integer.parseInt(p[2]), p[3].charAt(0));
        }
    }

    /** Id da reserva numa resposta "OK <id> ...". */
    static long idReserva(String respostaOk) {
        return Long.parseLong(respostaOk.split(" ")[1]);
    }

    private final String host;
    private final int porta;
    private final int sessao;
    private final int prazoSegundos;
    private final ConexaoServidor conexao;
    private final OuvinteUdp ouvinte;

    // Rede fora da EDT. UMA thread (virtual) para a conexão principal: ConexaoServidor não é thread-safe,
    // então os pedidos precisam sair um de cada vez, na ordem em que o usuário clicou.
    private final ExecutorService rede = Executors.newSingleThreadExecutor(Thread.ofVirtual().factory());

    // Estado da tela: só a EDT lê e escreve, então não precisa de trava.
    private String estados = "";
    private final Set<Integer> selecionados = new HashSet<>();
    private final Set<Integer> meus = new HashSet<>();
    private JButton[] botoes = new JButton[0];
    private long reservaAtual; // 0 = nenhuma reserva aguardando confirmação
    private List<Integer> assentosDaReserva = List.of();
    private int segundosRestantes;

    // javax.swing.Timer dispara na própria EDT (diferente de java.util.Timer), então pode mexer na tela.
    private final Timer contagem = new Timer(1000, e -> contarUmSegundo());

    private final JFrame janela = new JFrame();
    private final JPanel grade = new JPanel(new GridLayout(0, COLUNAS, 2, 2));
    private final JLabel status = new JLabel(" ");
    private final JLabel prazo = new JLabel(" ");

    public ClienteSwing(String host, int porta, int sessao, int prazoSegundos) throws IOException {
        this.host = host;
        this.porta = porta;
        this.sessao = sessao;
        this.prazoSegundos = prazoSegundos;
        this.conexao = new ConexaoServidor(host, porta);
        // O ouvinte recebe na thread DELE; a tela só pode ser alterada na EDT, então cada
        // notificação é entregue à EDT com invokeLater.
        this.ouvinte = new OuvinteUdp(linha -> SwingUtilities.invokeLater(() -> aplicar(linha)));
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

        JPanel acoes = new JPanel();
        acoes.add(botao("Reservar", this::reservar));
        acoes.add(botao("Confirmar", this::confirmar));
        acoes.add(botao("Cancelar", this::cancelar));
        acoes.add(botao("Entrar na fila", this::entrarNaFila));
        acoes.add(prazo);
        JPanel rodape = new JPanel(new BorderLayout());
        rodape.add(acoes, BorderLayout.NORTH);
        rodape.add(status, BorderLayout.SOUTH);
        janela.add(rodape, BorderLayout.SOUTH);
        janela.setSize(1100, 600);
        janela.setVisible(true);
        naRede(() -> conexao.inscrever(ouvinte.porta()), resposta -> {});
        naRede(() -> conexao.mapa(sessao), this::desenhar);
    }

    /** Aplica uma mudança vinda por UDP: repinta só aquele assento. Na EDT. */
    private void aplicar(String linha) {
        Mudanca m;
        try {
            m = Mudanca.de(linha);
        } catch (IllegalArgumentException e) {
            return; // datagrama estranho: ignora
        }
        if (m.sessao() != sessao || m.numero() > botoes.length) {
            return; // outra sessão, ou o mapa ainda não chegou
        }
        estados = estados.substring(0, m.numero() - 1) + m.letra() + estados.substring(m.numero());
        pintar(m.numero());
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

    private static JButton botao(String texto, Runnable acao) {
        JButton b = new JButton(texto);
        b.addActionListener(e -> acao.run());
        return b;
    }

    /** Pede o mapa de novo e redesenha. */
    private void recarregar() {
        naRede(() -> conexao.mapa(sessao), this::desenhar);
    }

    /** Desenha o mapa recebido (cria os botões na primeira vez). Na EDT. */
    private void desenhar(String mapa) {
        estados = mapa;
        if (botoes.length != mapa.length()) {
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
            }
            grade.revalidate();
        }
        for (int numero = 1; numero <= mapa.length(); numero++) {
            pintar(numero);
        }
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

    private void reservar() {
        if (reservaAtual != 0) {
            status.setText("Confirme ou cancele a reserva atual primeiro.");
            return;
        }
        if (selecionados.isEmpty()) {
            status.setText("Clique nos assentos que quer reservar.");
            return;
        }
        List<Integer> pedido = selecionados.stream().sorted().toList();
        naRede(() -> conexao.reservar(sessao, pedido), resposta -> {
            selecionados.clear();
            if (resposta.startsWith("OK ")) {
                assumirReserva(idReserva(resposta), pedido);
            } else {
                status.setText("Não deu: " + resposta + " (alguém pegou antes)");
            }
            recarregar();
        });
    }

    private void confirmar() {
        if (reservaAtual == 0) {
            status.setText("Nenhuma reserva para confirmar.");
            return;
        }
        long id = reservaAtual;
        naRede(() -> conexao.confirmar(id), resposta -> {
            boolean vendido = resposta.equals("VENDIDO");
            status.setText(vendido ? "Compra confirmada: assentos " + assentosDaReserva : "A reserva expirou.");
            encerrarReserva(vendido);
            recarregar();
        });
    }

    private void cancelar() {
        if (reservaAtual == 0) {
            status.setText("Nenhuma reserva para cancelar.");
            return;
        }
        long id = reservaAtual;
        naRede(() -> conexao.cancelar(id), resposta -> {
            status.setText(resposta.equals("CANCELADA") ? "Reserva cancelada." : "A reserva já tinha expirado.");
            encerrarReserva(false);
            recarregar();
        });
    }

    /**
     * ESPERAR bloqueia por até 60 s, então usa uma conexão PRÓPRIA numa thread virtual separada:
     * na conexão principal, ele travaria todos os outros pedidos da janela atrás dele.
     */
    private void entrarNaFila() {
        if (reservaAtual != 0) {
            status.setText("Confirme ou cancele a reserva atual primeiro.");
            return;
        }
        status.setText("Na fila da sessão " + sessao + "...");
        Thread.ofVirtual().start(() -> {
            String resposta;
            try (ConexaoServidor fila = new ConexaoServidor(host, porta)) {
                resposta = fila.esperar(sessao);
                fila.enviar("SAIR");
            } catch (IOException e) {
                resposta = "ERRO " + e.getMessage();
            }
            String r = resposta;
            SwingUtilities.invokeLater(() -> {
                if (r.startsWith("OK ")) {
                    int assento = Integer.parseInt(r.split(" ")[2]);
                    assumirReserva(idReserva(r), List.of(assento));
                    status.setText("Sua vez na fila: assento " + assento + ". Confirme!");
                    recarregar();
                } else {
                    status.setText(r.equals("TIMEOUT") ? "Ninguém liberou assento a tempo." : r);
                }
            });
        });
    }

    private void assumirReserva(long id, List<Integer> assentos) {
        reservaAtual = id;
        assentosDaReserva = assentos;
        meus.addAll(assentos);
        segundosRestantes = prazoSegundos;
        prazo.setText("Confirme em " + segundosRestantes + " s");
        contagem.restart();
        status.setText("Reserva " + id + " feita: assentos " + assentos);
    }

    /** Fim da reserva atual. Se foi vendida, os assentos continuam marcados como seus. */
    private void encerrarReserva(boolean vendido) {
        contagem.stop();
        prazo.setText(" ");
        if (!vendido) {
            meus.removeAll(assentosDaReserva);
        }
        reservaAtual = 0;
        assentosDaReserva = List.of();
    }

    private void contarUmSegundo() {
        segundosRestantes--;
        if (segundosRestantes > 0) {
            prazo.setText("Confirme em " + segundosRestantes + " s");
            return;
        }
        status.setText("O prazo acabou: a reserva expirou.");
        encerrarReserva(false);
        recarregar();
    }

    private void fechar() {
        contagem.stop();
        ouvinte.close();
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
        int prazo = Integer.parseInt(a.getOrDefault("ttl", "60")); // o mesmo --ttl do servidor
        ClienteSwing cliente = new ClienteSwing(host, porta, sessao, prazo);
        SwingUtilities.invokeLater(cliente::mostrar); // a janela nasce na EDT
    }
}

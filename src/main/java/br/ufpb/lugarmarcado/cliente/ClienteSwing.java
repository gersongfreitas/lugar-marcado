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
// APRESENTAÇÃO 3 — CLIENTE SWING (PARTE MAIS IMPORTANTE)
// FALA: O Swing é uma biblioteca Java para criar interfaces gráficas.
// Aqui temos botões que representam assentos. Se a rede bloquear a thread gráfica, a janela congela.
// Por isso, separamos as tarefas de rede da EDT, a thread responsável pelos eventos e pela tela.
// Para apresentar, procure primeiro o comentário APRESENTAÇÃO 3.1 abaixo.
public class ClienteSwing {

    static final int COLUNAS = 20;

    /** Texto e cor de um assento. O texto (letra) garante que a informação não depende só da cor. */
    record Aparencia(String rotulo, Color cor) {}

    // Define o texto e a cor do assento conforme seu estado e sua seleção.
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

        // Interpreta uma notificação UDP: sessão, número do assento e estado.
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
    // APRESENTAÇÃO 3.1 — EXECUTORS E THREAD VIRTUAL
    // FALA: Usamos um ExecutorService com uma única thread virtual para executar as operações de rede.
    // Assim, os pedidos passam um de cada vez pela conexão principal e as respostas não se misturam.
    // A thread de rede pode esperar uma resposta sem congelar a tela.
    // Thread virtual: uma thread leve do Java, útil para operações com muita espera.
    private final ExecutorService rede = Executors.newSingleThreadExecutor(Thread.ofVirtual().factory());

    // Estado da tela: só a EDT lê e escreve, então não precisa de trava.
    // FALA (se perguntarem): Estes dados da tela são usados somente na EDT.
    // Por isso, não precisamos colocar travas nesses dados para a comunicação entre threads.
    private String estados = "";
    private final Set<Integer> selecionados = new HashSet<>();
    private final Set<Integer> meus = new HashSet<>();
    private JButton[] botoes = new JButton[0];
    private long reservaAtual; // 0 = nenhuma reserva aguardando confirmação
    private List<Integer> assentosDaReserva = List.of();
    private int segundosRestantes;

    // javax.swing.Timer dispara na própria EDT (diferente de java.util.Timer), então pode mexer na tela.
    // APRESENTAÇÃO 3.2 — TIMER (pode explicar rapidamente ou deixar para o final)
    // FALA: Este Timer chama o método contarUmSegundo a cada segundo.
    // É um Timer do Swing: seu evento roda na EDT. A expiração real da reserva é controlada pelo servidor.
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
        // APRESENTAÇÃO 3.3 — NOTIFICAÇÕES UDP
        // FALA: O ouvinte recebe notificações em outra thread. Usamos invokeLater para aplicar a mudança na EDT.
        // Depois explicarei a criação da thread UDP no arquivo OuvinteUdp.java.
        this.ouvinte = new OuvinteUdp(linha -> SwingUtilities.invokeLater(() -> aplicar(linha)));
    }

    /** Monta a janela. Chamado na EDT. */
    // Monta a janela e associa cada botão à sua ação.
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
        // A inscrição avisa ao servidor em qual porta UDP o cliente escuta.
        naRede(() -> conexao.inscrever(ouvinte.porta()), resposta -> {});
        // Pede o mapa inicial via TCP; a resposta será desenhada na EDT.
        naRede(() -> conexao.mapa(sessao), this::desenhar);
    }

    /** Aplica uma mudança vinda por UDP: repinta só aquele assento. Na EDT. */
    // Atualiza o estado de um assento quando chega uma notificação UDP válida para esta sessão.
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
    // APRESENTAÇÃO 3.4 — MÉTODO naRede (PRINCIPAL TRECHO)
    // FALA: Este método separa a comunicação com o servidor da interface gráfica.
    // Recebe a operação de rede (Callable) e o que fazer com a resposta na tela (Consumer).
    private void naRede(Callable<String> pedido, Consumer<String> naTela) {
        // FALA: O execute coloca o pedido na fila do executor, para rodar fora da EDT.
        rede.execute(() -> {
            try {
                // FALA: Aqui executamos o pedido de rede. A thread de rede espera a resposta do servidor.
                String resposta = pedido.call();
                // FALA: Quando chega a resposta, o invokeLater agenda a atualização na EDT.
                // Assim, a janela continua respondendo aos cliques enquanto a rede trabalha.
                SwingUtilities.invokeLater(() -> naTela.accept(resposta));
            } catch (Exception e) {
                // Se ocorrer um erro, mostramos a mensagem na EDT também.
                SwingUtilities.invokeLater(() -> status.setText("Erro de comunicação: " + e.getMessage()));
            }
        });
    }

    // Associa uma ação ao clique de um botão. Os eventos do Swing são processados na EDT.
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
    // Cria um botão por assento quando necessário e pinta cada um com o estado recebido.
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

    // Atualiza o texto, a cor e a descrição de um botão de assento.
    private void pintar(int numero) {
        Aparencia a = aparencia(estados.charAt(numero - 1), meus.contains(numero), selecionados.contains(numero));
        JButton b = botoes[numero - 1];
        b.setText("<html><center>" + numero + "<br>" + a.rotulo() + "</center></html>");
        b.setBackground(a.cor());
        b.setToolTipText("Assento " + numero + ": " + a.rotulo());
    }

    // Adiciona ou remove o assento da lista de selecionados ao clicar nele.
    private void alternarSelecao(int numero) {
        if (!selecionados.remove(numero)) {
            selecionados.add(numero);
        }
        pintar(numero);
        status.setText("Selecionados: " + selecionados);
    }

    // APRESENTAÇÃO 3.5 — EXEMPLO: RESERVAR
    // FALA: Quando o usuário clica em Reservar, verificamos se já existe uma reserva e se selecionou assentos.
    private void reservar() {
        if (reservaAtual != 0) {
            status.setText("Confirme ou cancele a reserva atual primeiro.");
            return;
        }
        if (selecionados.isEmpty()) {
            status.setText("Clique nos assentos que quer reservar.");
            return;
        }
        // Cria uma lista ordenada com os assentos selecionados, antes de ir para a thread de rede.
        List<Integer> pedido = selecionados.stream().sorted().toList();
        // FALA: O método naRede envia o pedido em outra thread. A resposta é tratada na EDT.
        naRede(() -> conexao.reservar(sessao, pedido), resposta -> {
            selecionados.clear();
            // Se o servidor responder OK, obtivemos a reserva. Caso contrário, mostramos a falha.
            if (resposta.startsWith("OK ")) {
                assumirReserva(idReserva(resposta), pedido);
            } else {
                status.setText("Não deu: " + resposta + " (alguém pegou antes)");
            }
            // Consulta o mapa novamente após a tentativa de reserva.
            recarregar();
        });
    }

    // Confirma a compra pelo ID da reserva e atualiza a interface com a resposta.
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

    // Cancela a reserva pelo ID e atualiza o mapa.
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
    // APRESENTAÇÃO 3.6 — FILA DE ESPERA
    // FALA: A espera por um assento pode durar até 60 segundos.
    // Se usássemos a mesma conexão, os próximos pedidos de rede ficariam esperando atrás dela.
    private void entrarNaFila() {
        if (reservaAtual != 0) {
            status.setText("Confirme ou cancele a reserva atual primeiro.");
            return;
        }
        status.setText("Na fila da sessão " + sessao + "...");
        // FALA: Criamos outra thread virtual para realizar a espera sem bloquear a janela.
        Thread.ofVirtual().start(() -> {
            String resposta;
            // FALA: Criamos uma conexão TCP própria para a fila. Assim a conexão principal fica livre
            // para executar outros pedidos enquanto esta espera.
            try (ConexaoServidor fila = new ConexaoServidor(host, porta)) {
                // A thread da fila fica esperando a resposta do servidor.
                resposta = fila.esperar(sessao);
                fila.enviar("SAIR");
            } catch (IOException e) {
                resposta = "ERRO " + e.getMessage();
            }
            String r = resposta;
            // FALA: Depois da espera, voltamos à EDT para informar ao usuário o resultado.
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

    // Guarda o ID da reserva, marca os assentos do usuário e inicia a contagem regressiva.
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

    // Decrementa o tempo exibido. Quando chega a zero, encerra o estado local e consulta o servidor.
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

    // Para o temporizador, fecha o ouvinte UDP, agenda a saída TCP e encerra o executor.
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

    // Lê os argumentos, cria o cliente e agenda a montagem da janela na EDT.
    public static void main(String[] args) throws IOException {
        Map<String, String> a = Argumentos.ler(args);
        String host = a.getOrDefault("host", "localhost");
        int porta = Integer.parseInt(a.getOrDefault("porta", "5000"));
        int sessao = Integer.parseInt(a.getOrDefault("sessao", "1"));
        int prazo = Integer.parseInt(a.getOrDefault("ttl", "60")); // o mesmo --ttl do servidor
        ClienteSwing cliente = new ClienteSwing(host, porta, sessao, prazo);
        // PRÓXIMO ARQUIVO: OuvinteUdp.java.
        // Nota técnica: invokeLater agenda a montagem/exibição; a conexão inicial e a criação
        // dos componentes no construtor ocorrem antes, na thread main, neste código original.
        SwingUtilities.invokeLater(cliente::mostrar); // a janela nasce na EDT
    }
}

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
 * O cliente Swing oferece uma interface gráfica para consultar e reservar assentos.
 * Cada assento é representado por um botão, cuja cor indica seu estado.
 *
 * A EDT (Event Dispatch Thread) é a thread responsável pelos eventos e pelas
 * atualizações da interface gráfica. Para evitar que a janela fique congelada
 * enquanto aguarda uma resposta do servidor, executamos os pedidos de rede em
 * outra thread. Quando a resposta chega, utilizamos SwingUtilities.invokeLater
 * para atualizar a interface na EDT de forma segura.
 */
public class ClienteSwing {

    static final int COLUNAS = 20;

    /** Guarda a cor e o texto de um assento, para que o estado não seja indicado apenas pela cor. */
    record Aparencia(String rotulo, Color cor) {}

    // Aqui definimos a cor e o texto de cada botão de acordo com o estado do assento. Verde
    // representa um assento livre, laranja um reservado, vermelho um vendido e azul um assento
    // do próprio usuário.
    static Aparencia aparencia(char estado, boolean meu, boolean selecionado) {
        Aparencia base = meu ? new Aparencia("SEU", new Color(0x4A90E2))
                : switch (estado) {
                    case 'L' -> new Aparencia("L", new Color(0x7ED321));
                    case 'R' -> new Aparencia("R", new Color(0xF5A623));
                    default -> new Aparencia("V", new Color(0xD0021B));
                };
        return selecionado ? new Aparencia("[" + base.rotulo() + "]", base.cor().darker()) : base;
    }

    /** Guarda as informações de uma notificação UDP: sessão, assento e novo estado. */
    record Mudanca(int sessao, int numero, char letra) {

        // Este método interpreta a notificação UDP recebida do servidor, identificando a sessão,
        // o número do assento e seu novo estado.
        static Mudanca de(String linha) {
            String[] p = linha.trim().split(" ");
            if (p.length != 4 || !p[0].equals("ASSENTO")) {
                throw new IllegalArgumentException("notificação inválida: " + linha);
            }
            return new Mudanca(Integer.parseInt(p[1]), Integer.parseInt(p[2]), p[3].charAt(0));
        }
    }

    /** Obtém o identificador da reserva a partir da resposta OK do servidor. */
    static long idReserva(String respostaOk) {
        return Long.parseLong(respostaOk.split(" ")[1]);
    }

    private final String host;
    private final int porta;
    private final int sessao;
    private final int prazoSegundos;
    private final ConexaoServidor conexao;
    private final OuvinteUdp ouvinte;

    // A conexão principal não é thread-safe: se duas threads a utilizarem ao mesmo
    // tempo, os pedidos e as respostas podem se misturar.
    // Aqui utilizamos ExecutorService para executar as operações de rede em uma thread virtual
    // separada. Utilizamos uma única thread para a conexão principal, para que os pedidos sejam
    // executados um de cada vez e as respostas não sejam misturadas. Dessa forma, a interface
    // continua funcionando mesmo quando a thread de rede está esperando uma resposta.
    private final ExecutorService rede = Executors.newSingleThreadExecutor(Thread.ofVirtual().factory());

    // Os dados da interface gráfica são acessados pela EDT, que é a thread responsável pelos
    // eventos e pelas atualizações da tela. Como esses dados são usados apenas nessa thread, não
    // precisamos utilizar travas para protegê-los entre threads.
    private String estados = "";
    private final Set<Integer> selecionados = new HashSet<>();
    private final Set<Integer> meus = new HashSet<>();
    private JButton[] botoes = new JButton[0];
    private long reservaAtual; // 0 = nenhuma reserva aguardando confirmação
    private List<Integer> assentosDaReserva = List.of();
    private int segundosRestantes;

    // Utilizamos um Timer do Swing para mostrar o tempo restante da reserva. A cada segundo, o
    // método contarUmSegundo atualiza a contagem regressiva na EDT. A expiração real da reserva
    // é controlada pelo servidor.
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
        // Como o ouvinte UDP funciona em outra thread, utilizamos SwingUtilities.invokeLater
        // para atualizar a interface gráfica na EDT de forma segura.
        this.ouvinte = new OuvinteUdp(linha -> SwingUtilities.invokeLater(() -> aplicar(linha)));
    }

    // Este método monta a janela do cliente gráfico e associa os botões às operações de
    // reservar, confirmar, cancelar e entrar na fila.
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
        // Aqui informamos ao servidor a porta UDP utilizada pelo cliente para receber
        // notificações.
        naRede(() -> conexao.inscrever(ouvinte.porta()), resposta -> {});
        // Depois, solicitamos o mapa inicial ao servidor, através do método naRede, e desenhamos
        // o estado dos assentos na interface.
        naRede(() -> conexao.mapa(sessao), this::desenhar);
    }

    // Quando recebemos uma notificação UDP, verificamos se ela pertence à sessão atual. Se for
    // válida, atualizamos apenas o assento correspondente, sem precisar consultar todo o mapa
    // novamente.
    private void aplicar(String linha) {
        Mudanca m;
        try {
            m = Mudanca.de(linha);
        } catch (IllegalArgumentException e) {
            return; // Ignora uma mensagem UDP inválida.
        }
        if (m.sessao() != sessao || m.numero() > botoes.length) {
            return; // Ignora mensagens de outra sessão ou recebidas antes do mapa.
        }
        estados = estados.substring(0, m.numero() - 1) + m.letra() + estados.substring(m.numero());
        pintar(m.numero());
    }

    // Este método é responsável por separar a comunicação com o servidor da interface gráfica. O
    // Callable representa a tarefa que vai consultar o servidor e o Consumer representa a ação
    // que será realizada com a resposta na tela.
    private void naRede(Callable<String> pedido, Consumer<String> naTela) {
        // O rede.execute executa o pedido em outra thread, sem bloquear a thread da interface
        // gráfica.
        rede.execute(() -> {
            try {
                // O pedido.call executa a operação de rede e espera a resposta do servidor.
                String resposta = pedido.call();
                // Quando recebemos a resposta, utilizamos SwingUtilities.invokeLater para
                // atualizar a interface na thread correta, chamada EDT. Dessa forma, a janela
                // não fica congelada enquanto espera o servidor.
                SwingUtilities.invokeLater(() -> naTela.accept(resposta));
            } catch (Exception e) {
                // Se ocorrer um erro de comunicação, utilizamos também invokeLater para mostrar
                // a mensagem na interface gráfica.
                SwingUtilities.invokeLater(() -> status.setText("Erro de comunicação: " + e.getMessage()));
            }
        });
    }

    // Aqui criamos um botão e associamos uma ação que é executada quando o usuário clica nele.
    private static JButton botao(String texto, Runnable acao) {
        JButton b = new JButton(texto);
        b.addActionListener(e -> acao.run());
        return b;
    }

    /** Solicita novamente o mapa dos assentos ao servidor e atualiza a interface gráfica. */
    private void recarregar() {
        naRede(() -> conexao.mapa(sessao), this::desenhar);
    }

    // Este método recebe o mapa de assentos, cria os botões quando necessário e atualiza sua
    // aparência de acordo com os estados recebidos do servidor.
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

    // Atualizamos o texto e a cor do botão que representa um assento específico.
    private void pintar(int numero) {
        Aparencia a = aparencia(estados.charAt(numero - 1), meus.contains(numero), selecionados.contains(numero));
        JButton b = botoes[numero - 1];
        b.setText("<html><center>" + numero + "<br>" + a.rotulo() + "</center></html>");
        b.setBackground(a.cor());
        b.setToolTipText("Assento " + numero + ": " + a.rotulo());
    }

    // Quando o usuário clica num assento, adicionamos ou retiramos esse assento da lista de
    // selecionados e atualizamos sua aparência.
    private void alternarSelecao(int numero) {
        if (!selecionados.remove(numero)) {
            selecionados.add(numero);
        }
        pintar(numero);
        status.setText("Selecionados: " + selecionados);
    }

    // Quando o usuário clica em reservar, verificamos se ele já possui uma reserva ativa e se
    // selecionou algum assento.
    private void reservar() {
        if (reservaAtual != 0) {
            status.setText("Confirme ou cancele a reserva atual primeiro.");
            return;
        }
        if (selecionados.isEmpty()) {
            status.setText("Clique nos assentos que quer reservar.");
            return;
        }
        // Organizamos os assentos selecionados em uma lista ordenada, antes de enviar o pedido
        // pela thread de rede.
        List<Integer> pedido = selecionados.stream().sorted().toList();
        // Enviamos a solicitação de reserva ao servidor usando o método naRede. Assim, o usuário
        // pode continuar interagindo com a janela enquanto aguarda a resposta.
        naRede(() -> conexao.reservar(sessao, pedido), resposta -> {
            selecionados.clear();
            // Se a resposta começa com OK, a reserva foi realizada. Caso contrário, mostramos
            // que não foi possível reservar. Depois, solicitamos novamente o mapa dos assentos.
            if (resposta.startsWith("OK ")) {
                assumirReserva(idReserva(resposta), pedido);
            } else {
                status.setText("Não deu: " + resposta + " (alguém pegou antes)");
            }
            recarregar();
        });
    }

    // Este método envia o identificador da reserva ao servidor para confirmar a compra. A
    // resposta é utilizada para atualizar o estado da reserva e o mapa.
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

    // Este método envia o pedido de cancelamento ao servidor e depois atualiza a situação da
    // reserva na interface gráfica.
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

    // A fila de espera pode bloquear a comunicação por até 60 segundos. Por isso, utilizamos uma
    // thread virtual separada e uma conexão independente com o servidor.
    private void entrarNaFila() {
        if (reservaAtual != 0) {
            status.setText("Confirme ou cancele a reserva atual primeiro.");
            return;
        }
        status.setText("Na fila da sessão " + sessao + "...");
        // Aqui iniciamos uma nova thread virtual para aguardar um assento disponível.
        Thread.ofVirtual().start(() -> {
            String resposta;
            // Criamos outra conexão TCP exclusivamente para a fila de espera. Assim, enquanto o
            // cliente espera um assento, as outras operações da conexão principal continuam
            // funcionando.
            try (ConexaoServidor fila = new ConexaoServidor(host, porta)) {
                // A thread da fila espera a resposta do servidor, sem bloquear a interface.
                resposta = fila.esperar(sessao);
                fila.enviar("SAIR");
            } catch (IOException e) {
                resposta = "ERRO " + e.getMessage();
            }
            String r = resposta;
            // Quando a espera termina, utilizamos invokeLater para mostrar o resultado ao
            // usuário na EDT.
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

    // Quando a reserva é realizada, guardamos seu identificador, marcamos os assentos como
    // pertencentes ao usuário e iniciamos a contagem regressiva.
    private void assumirReserva(long id, List<Integer> assentos) {
        reservaAtual = id;
        assentosDaReserva = assentos;
        meus.addAll(assentos);
        segundosRestantes = prazoSegundos;
        prazo.setText("Confirme em " + segundosRestantes + " s");
        contagem.restart();
        status.setText("Reserva " + id + " feita: assentos " + assentos);
    }

    /** Encerra a reserva atual e mantém os assentos marcados como seus se a compra foi confirmada. */
    private void encerrarReserva(boolean vendido) {
        contagem.stop();
        prazo.setText(" ");
        if (!vendido) {
            meus.removeAll(assentosDaReserva);
        }
        reservaAtual = 0;
        assentosDaReserva = List.of();
    }

    // A cada segundo, diminuímos o tempo restante da reserva. Quando chega a zero, encerramos a
    // reserva na interface e consultamos novamente o servidor.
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

    // Ao fechar a janela, paramos o Timer, fechamos o ouvinte UDP, encerramos a conexão TCP e
    // desligamos o executor.
    private void fechar() {
        contagem.stop();
        ouvinte.close();
        rede.execute(() -> {
            try {
                conexao.sair();
            } catch (IOException e) {
                // A conexão já foi encerrada; não é necessário mostrar outro aviso.
            }
        });
        rede.shutdown();
    }

    // Aqui lemos os argumentos para criar o cliente, informando endereço, porta, sessão e prazo
    // da reserva.
    public static void main(String[] args) throws IOException {
        Map<String, String> a = Argumentos.ler(args);
        String host = a.getOrDefault("host", "localhost");
        int porta = Integer.parseInt(a.getOrDefault("porta", "5000"));
        int sessao = Integer.parseInt(a.getOrDefault("sessao", "1"));
        int prazo = Integer.parseInt(a.getOrDefault("ttl", "60")); // o mesmo --ttl do servidor
        ClienteSwing cliente = new ClienteSwing(host, porta, sessao, prazo);
        // Utilizamos invokeLater para executar o método mostrar na EDT, responsável pela
        // interface gráfica. A conexão inicial foi criada anteriormente na thread principal.
        SwingUtilities.invokeLater(cliente::mostrar); // Monta e exibe a janela na EDT.
    }
}

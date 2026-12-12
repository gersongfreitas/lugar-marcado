package br.ufpb.lugarmarcado.servidor.rede;

import br.ufpb.lugarmarcado.dominio.Sessao;
import br.ufpb.lugarmarcado.servidor.Config;
import br.ufpb.lugarmarcado.servidor.GerenciadorAssentos;
import br.ufpb.lugarmarcado.servidor.Painel;
import br.ufpb.lugarmarcado.servidor.notificacao.NotificadorUdp;
import java.io.IOException;
import java.net.ServerSocket;
import java.net.Socket;
import java.time.Duration;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;

/**
 * O servidor TCP. Uma thread (lugar-aceitador) fica no accept() do socket de ACESSO; cada accept()
 * devolve um socket de CONEXÃO, entregue a um Atendente executado pela EstrategiaAtendimento escolhida.
 */
public class ServidorReservas {

    static final int BACKLOG = 1000;

    private final Config config;
    private final GerenciadorAssentos gerenciador;
    private final EstrategiaAtendimento estrategia;
    private final NotificadorUdp notificador;

    // Sockets de conexão abertos. O encerramento fecha todos para destravar quem está bloqueado em readUTF.
    // newKeySet (ConcurrentHashMap): o aceitador adiciona enquanto as threads de conexão removem.
    private final Set<Socket> conexoes = ConcurrentHashMap.newKeySet();

    private ServerSocket socketAcesso;
    private Thread aceitador;

    public ServidorReservas(Config config) throws IOException {
        this.config = config;
        this.gerenciador = new GerenciadorAssentos(config, new Sessao(1, "Matine", 200), new Sessao(2, "Noite", 200));
        this.estrategia = EstrategiaAtendimento.de(config);
        this.notificador = new NotificadorUdp();
        gerenciador.aoMudarAssento(notificador::publicar);
    }

    public GerenciadorAssentos gerenciador() {
        return gerenciador;
    }

    public int conexoesAtivas() {
        return conexoes.size();
    }

    /** Abre o socket de acesso e começa a aceitar conexões. Devolve a porta (útil com --porta=0). */
    public int iniciar() throws IOException {
        // Backlog: conexões que o sistema operacional já aceitou e que esperam o accept(). O padrão (50)
        // recusaria clientes quando o servidor está ocupado (ex.: modelo iterativo sob carga).
        socketAcesso = new ServerSocket(config.porta(), BACKLOG);
        // Thread de plataforma dedicada ao accept(). No modelo iterativo, é ela mesma que atende cada cliente.
        aceitador = Thread.ofPlatform().name("lugar-aceitador").start(this::aceitar);
        return socketAcesso.getLocalPort();
    }

    private void aceitar() {
        boolean esperaPermitida = !config.modelo().equals("iterativo");
        while (!socketAcesso.isClosed()) {
            try {
                Socket conexao = socketAcesso.accept(); // bloqueia até um cliente conectar
                conexoes.add(conexao);
                Protocolo protocolo = new Protocolo(gerenciador, notificador, conexao.getInetAddress(), esperaPermitida);
                Atendente atendente = new Atendente(conexao, protocolo);
                estrategia.atender(() -> {
                    try {
                        atendente.run();
                    } finally {
                        conexoes.remove(conexao);
                    }
                });
            } catch (IOException e) {
                // accept() lança exceção quando o encerramento fecha o socket de acesso: o laço termina.
                if (!socketAcesso.isClosed()) {
                    System.err.println("falha ao aceitar conexão: " + e.getMessage());
                }
            }
        }
    }

    /**
     * Encerramento gracioso, nesta ordem:
     * 1. fecha o socket de acesso: o accept() sai com exceção e ninguém novo entra;
     * 2. fecha os sockets de conexão: quem está bloqueado em readUTF sai com exceção;
     * 3. espera o aceitador terminar (no modelo iterativo, ele estava atendendo alguém);
     * 4. encerra a estratégia: shutdown/awaitTermination ou interrupt/join nas threads de conexão
     *    (interrupt acorda quem está parado num ESPERAR);
     * 5. desliga o agendador de expiração e, por último, o notificador (pílula de veneno),
     *    para que os eventos dos passos anteriores ainda sejam enviados.
     * Uma venda confirmada já está na memória do gerenciador: fechar o socket só impede a resposta.
     */
    public void encerrar() throws InterruptedException {
        try {
            socketAcesso.close();
        } catch (IOException e) {
            // já estava fechado
        }
        // Repete até o aceitador terminar: uma conexão aceita no instante do fechamento também é fechada.
        do {
            fecharConexoes();
        } while (!aceitador.join(Duration.ofMillis(100)));
        fecharConexoes();
        estrategia.encerrar();
        gerenciador.encerrar();
        notificador.encerrar();
    }

    private void fecharConexoes() {
        for (Socket s : conexoes) {
            try {
                s.close(); // readUTF da thread de conexão sai com exceção e o atendimento termina
            } catch (IOException e) {
                // nada a fazer: a conexão já caiu
            }
        }
    }

    public static void main(String[] args) throws IOException {
        Config config = Config.de(args);
        ServidorReservas servidor = new ServidorReservas(config);
        Painel painel = new Painel(servidor.gerenciador(), servidor::conexoesAtivas);

        // Ctrl+C dispara os shutdown hooks: o encerramento gracioso roda nesta thread antes de a JVM sair.
        Runtime.getRuntime().addShutdownHook(Thread.ofPlatform().name("lugar-encerramento").unstarted(() -> {
            System.out.println("Encerrando...");
            try {
                painel.encerrar();
                servidor.encerrar();
            } catch (InterruptedException e) {
                Thread.currentThread().interrupt();
            }
            System.out.printf("Servidor encerrado. Vendas confirmadas: %d%n", servidor.gerenciador().vendas());
        }));

        int porta = servidor.iniciar();
        painel.iniciar();
        System.out.printf("Lugar Marcado no ar na porta %d (modelo %s, modo %s). Ctrl+C encerra.%n",
                porta, config.modelo(), config.modo());
    }
}

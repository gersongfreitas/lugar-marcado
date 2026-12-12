package br.ufpb.lugarmarcado.servidor.notificacao;

import java.io.IOException;
import java.net.DatagramPacket;
import java.net.DatagramSocket;
import java.net.InetSocketAddress;
import java.net.SocketException;
import java.nio.charset.StandardCharsets;
import java.util.Set;
import java.util.concurrent.BlockingQueue;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.LinkedBlockingQueue;

/**
 * Produtor-consumidor. PRODUTORES: as threads que mudam assentos (segurando a trava) só fazem offer
 * na fila, que é rápido e não toca na rede. CONSUMIDOR: uma única thread tira da fila e envia os
 * datagramas. Assim nenhuma trava de assento fica presa esperando I/O de rede (invariante 3).
 */
public class NotificadorUdp {

    // LinkedBlockingQueue sem limite: offer nunca bloqueia quem está segurando trava.
    private final BlockingQueue<Evento> eventos = new LinkedBlockingQueue<>();

    // Endereços UDP dos clientes inscritos. newKeySet: atendentes inscrevem e removem enquanto o
    // notificador percorre o conjunto (o iterador não lança ConcurrentModificationException).
    private final Set<InetSocketAddress> inscritos = ConcurrentHashMap.newKeySet();

    private final DatagramSocket socket;
    private final Thread thread;

    public NotificadorUdp() throws SocketException {
        socket = new DatagramSocket();
        // Thread de plataforma dedicada: vive o tempo todo do servidor, quase sempre bloqueada em take().
        thread = Thread.ofPlatform().name("lugar-notificador").start(this::enviarEventos);
    }

    /** Chamado pelos produtores. Pode ser chamado segurando trava: só enfileira. */
    public void publicar(Evento evento) {
        eventos.offer(evento);
    }

    public void inscrever(InetSocketAddress endereco) {
        inscritos.add(endereco);
    }

    /** Chamado quando o cliente desconecta: para de mandar datagramas para ele. */
    public void desinscrever(InetSocketAddress endereco) {
        inscritos.remove(endereco);
    }

    public int totalInscritos() {
        return inscritos.size();
    }

    private void enviarEventos() {
        try {
            while (true) {
                Evento evento = eventos.take(); // bloqueia até haver evento
                if (evento == Evento.FIM) {
                    return;
                }
                byte[] dados = evento.texto().getBytes(StandardCharsets.UTF_8);
                for (InetSocketAddress destino : inscritos) {
                    try {
                        socket.send(new DatagramPacket(dados, dados.length, destino));
                    } catch (IOException e) {
                        // UDP não garante entrega mesmo; um cliente com problema não para os outros.
                    }
                }
            }
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
        } finally {
            socket.close();
        }
    }

    /** Pílula de veneno no FIM da fila: os eventos já enfileirados ainda são enviados antes de parar. */
    public void encerrar() throws InterruptedException {
        eventos.offer(Evento.FIM);
        thread.join(5000);
    }
}

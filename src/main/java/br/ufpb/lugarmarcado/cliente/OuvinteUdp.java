package br.ufpb.lugarmarcado.cliente;

import java.io.IOException;
import java.net.DatagramPacket;
import java.net.DatagramSocket;
import java.net.SocketException;
import java.nio.charset.StandardCharsets;
import java.util.function.Consumer;

/** Escuta as notificações UDP do servidor ("ASSENTO s n ESTADO") e repassa cada uma. */
// APRESENTAÇÃO 4 — NOTIFICAÇÕES UDP
// FALA: Esta classe recebe notificações quando o estado de um assento muda.
// Por exemplo, quando outro cliente reserva um assento, podemos atualizar a tela sem pedir todo o mapa.
public class OuvinteUdp implements AutoCloseable {

    private final DatagramSocket socket;

    /** aoReceber roda na thread do ouvinte, não na thread de quem criou (no Swing, use invokeLater). */
    public OuvinteUdp(Consumer<String> aoReceber) throws SocketException {
        // APRESENTAÇÃO 4.1 — SOCKET UDP
        // FALA: Criamos um DatagramSocket para receber mensagens UDP. A porta é escolhida pelo sistema.
        socket = new DatagramSocket(); // porta livre escolhida pelo sistema; informe-a com INSCREVER
        // Daemon: é só um ouvinte; não deve impedir o programa de terminar quando o usuário sai.
        // APRESENTAÇÃO 4.2 — THREAD DE ESCUTA
        // FALA: Criamos uma thread de plataforma separada para escutar as notificações.
        // Daemon significa que essa thread, sozinha, não impede o encerramento da aplicação.
        Thread.ofPlatform().name("ouvinte-udp").daemon(true).start(() -> escutar(aoReceber));
    }

    // Retorna a porta local, que será informada ao servidor pelo comando INSCREVER via TCP.
    public int porta() {
        return socket.getLocalPort();
    }

    // APRESENTAÇÃO 4.3 — RECEBIMENTO
    // FALA: O while mantém o ouvinte esperando mensagens enquanto o socket está aberto.
    private void escutar(Consumer<String> aoReceber) {
        byte[] buffer = new byte[512];
        while (!socket.isClosed()) {
            DatagramPacket pacote = new DatagramPacket(buffer, buffer.length);
            try {
                // FALA: O receive é bloqueante. Ele espera uma mensagem do servidor.
                // Como está numa thread separada, não congela a interface gráfica.
                socket.receive(pacote); // bloqueia até chegar um datagrama
                // FALA: Convertemos a mensagem recebida em texto e entregamos ao cliente Swing.
                // O Swing usa invokeLater para fazer a atualização da tela na EDT.
                // UDP não garante entrega nem ordem; uma consulta TCP do mapa ajuda a corrigir a tela.
                aoReceber.accept(new String(pacote.getData(), 0, pacote.getLength(), StandardCharsets.UTF_8));
            } catch (IOException e) {
                // close() fecha o socket e o receive sai com exceção: o laço termina.
            }
        }
    }

    @Override
    // Fecha o socket, libera o receive bloqueado e permite que o laço termine.
    // CONCLUSÃO — FALA: Usamos TCP para pedidos e respostas e UDP para notificações.
    // No Swing, usamos threads separadas e a EDT para manter a interface responsiva.
    // Quem garante que o mesmo assento não seja vendido duas vezes é o servidor, no modo seguro.
    public void close() {
        socket.close();
    }
}

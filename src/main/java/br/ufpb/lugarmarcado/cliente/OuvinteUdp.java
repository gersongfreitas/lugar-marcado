package br.ufpb.lugarmarcado.cliente;

import java.io.IOException;
import java.net.DatagramPacket;
import java.net.DatagramSocket;
import java.net.SocketException;
import java.nio.charset.StandardCharsets;
import java.util.function.Consumer;

/** Escuta as notificações UDP do servidor ("ASSENTO s n ESTADO") e repassa cada uma. */
public class OuvinteUdp implements AutoCloseable {

    private final DatagramSocket socket;

    /** aoReceber roda na thread do ouvinte, não na thread de quem criou (no Swing, use invokeLater). */
    public OuvinteUdp(Consumer<String> aoReceber) throws SocketException {
        socket = new DatagramSocket(); // porta livre escolhida pelo sistema; informe-a com INSCREVER
        // Daemon: é só um ouvinte; não deve impedir o programa de terminar quando o usuário sai.
        Thread.ofPlatform().name("ouvinte-udp").daemon(true).start(() -> escutar(aoReceber));
    }

    public int porta() {
        return socket.getLocalPort();
    }

    private void escutar(Consumer<String> aoReceber) {
        byte[] buffer = new byte[512];
        while (!socket.isClosed()) {
            DatagramPacket pacote = new DatagramPacket(buffer, buffer.length);
            try {
                socket.receive(pacote); // bloqueia até chegar um datagrama
                aoReceber.accept(new String(pacote.getData(), 0, pacote.getLength(), StandardCharsets.UTF_8));
            } catch (IOException e) {
                // close() fecha o socket e o receive sai com exceção: o laço termina.
            }
        }
    }

    @Override
    public void close() {
        socket.close();
    }
}

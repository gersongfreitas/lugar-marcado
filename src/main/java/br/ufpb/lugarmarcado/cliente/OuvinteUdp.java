package br.ufpb.lugarmarcado.cliente;

import java.io.IOException;
import java.net.DatagramPacket;
import java.net.DatagramSocket;
import java.net.SocketException;
import java.nio.charset.StandardCharsets;
import java.util.function.Consumer;

/**
 * Esta classe recebe notificações UDP do servidor quando o estado de um assento muda.
 * Por exemplo, quando outro cliente reserva um lugar, recebemos uma mensagem
 * com a sessão, o número do assento e seu novo estado (livre, reservado ou vendido).
 * Utilizamos uma thread separada para esperar essas mensagens sem bloquear a interface.
 * O cliente Swing utiliza essa informação para atualizar os assentos na tela.
 */
public class OuvinteUdp implements AutoCloseable {

    private final DatagramSocket socket;

    /**
     * O parâmetro aoReceber representa a ação executada quando uma mensagem chega.
     * Essa ação ocorre na thread do ouvinte. No Swing, utilizamos invokeLater
     * para agendar a atualização da tela na EDT.
     */
    public OuvinteUdp(Consumer<String> aoReceber) throws SocketException {
        // Aqui criamos um socket UDP para receber as notificações enviadas pelo servidor. A
        // porta local é escolhida pelo sistema.
        socket = new DatagramSocket(); // O sistema escolhe uma porta livre automaticamente.
        // Utilizamos uma thread separada para escutar as notificações. A thread é do tipo
        // daemon, ou seja, ela sozinha não impede o encerramento do programa quando o usuário
        // sai.
        Thread.ofPlatform().name("ouvinte-udp").daemon(true).start(() -> escutar(aoReceber));
    }

    // Este método retorna a porta UDP do cliente, que será informada ao servidor pelo comando
    // INSCREVER.
    public int porta() {
        return socket.getLocalPort();
    }

    // O método escutar continua recebendo mensagens enquanto o socket estiver aberto.
    private void escutar(Consumer<String> aoReceber) {
        byte[] buffer = new byte[512];
        while (!socket.isClosed()) {
            DatagramPacket pacote = new DatagramPacket(buffer, buffer.length);
            try {
                // O método receive fica esperando uma notificação do servidor. Como é executado
                // em outra thread, ele pode ficar bloqueado sem congelar a interface gráfica.
                socket.receive(pacote); // Aguarda a chegada de uma mensagem UDP.
                // Quando uma notificação chega, convertemos os dados em texto e entregamos a
                // mensagem ao cliente Swing, que utiliza invokeLater para atualizar a interface
                // na EDT. O UDP não garante a entrega nem a ordem das mensagens.
                aoReceber.accept(new String(pacote.getData(), 0, pacote.getLength(), StandardCharsets.UTF_8));
            } catch (IOException e) {
                // Ao fechar o socket, o receive deixa de esperar e lança uma exceção.
                // O while termina porque o socket está fechado.
            }
        }
    }

    @Override
    // Aqui fechamos o socket UDP. Se o método receive estiver esperando uma mensagem, o
    // fechamento interrompe essa espera e permite que a thread termine.
    public void close() {
        socket.close();
    }
}

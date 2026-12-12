package br.ufpb.lugarmarcado.servidor.notificacao;

import static org.junit.jupiter.api.Assertions.*;

import br.ufpb.lugarmarcado.cliente.ConexaoServidor;
import br.ufpb.lugarmarcado.servidor.Config;
import br.ufpb.lugarmarcado.servidor.rede.ServidorReservas;
import java.net.DatagramPacket;
import java.net.DatagramSocket;
import java.nio.charset.StandardCharsets;
import java.util.List;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.Timeout;

class NotificadorUdpTest {

    private static String receber(DatagramSocket socket) throws Exception {
        DatagramPacket pacote = new DatagramPacket(new byte[512], 512);
        socket.receive(pacote);
        return new String(pacote.getData(), 0, pacote.getLength(), StandardCharsets.UTF_8);
    }

    @Test
    @Timeout(10)
    void inscritoRecebeAsMudancasDeAssento() throws Exception {
        ServidorReservas servidor = new ServidorReservas(Config.de(new String[] {"--porta=0"}));
        int porta = servidor.iniciar();
        try (DatagramSocket udp = new DatagramSocket();
             ConexaoServidor conexao = new ConexaoServidor("localhost", porta)) {
            udp.setSoTimeout(5000);
            assertEquals("INSCRITO", conexao.inscrever(udp.getLocalPort()));

            String ok = conexao.reservar(1, List.of(7));
            assertEquals("ASSENTO 1 7 RESERVADO", receber(udp));
            conexao.cancelar(Long.parseLong(ok.split(" ")[1]));
            assertEquals("ASSENTO 1 7 LIVRE", receber(udp));
        } finally {
            servidor.encerrar();
        }
    }
}

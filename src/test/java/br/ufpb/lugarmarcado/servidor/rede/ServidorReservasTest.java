package br.ufpb.lugarmarcado.servidor.rede;

import static br.ufpb.lugarmarcado.Concorrencia.emParalelo;
import static org.junit.jupiter.api.Assertions.*;

import br.ufpb.lugarmarcado.servidor.Config;
import java.io.DataInputStream;
import java.io.DataOutputStream;
import java.io.IOException;
import java.io.UncheckedIOException;
import java.net.Socket;
import org.junit.jupiter.api.Timeout;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

class ServidorReservasTest {

    /** Cliente mínimo: manda os pedidos em sequência numa conexão e devolve a última resposta. */
    static String conversar(int porta, String... pedidos) {
        try (Socket s = new Socket("localhost", porta)) {
            DataOutputStream saida = new DataOutputStream(s.getOutputStream());
            DataInputStream entrada = new DataInputStream(s.getInputStream());
            String resposta = null;
            for (String pedido : pedidos) {
                saida.writeUTF(pedido);
                resposta = entrada.readUTF();
            }
            return resposta;
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        }
    }

    @ParameterizedTest
    @ValueSource(strings = {"iterativo", "thread", "pool", "virtual"})
    @Timeout(30)
    void cinquentaClientesDisputandoDezAssentosSemDuplicar(String modelo) throws Exception {
        ServidorReservas servidor = new ServidorReservas(Config.de(new String[] {"--modelo=" + modelo, "--porta=0"}));
        int porta = servidor.iniciar();
        try {
            emParalelo(50, i -> {
                try (Socket s = new Socket("localhost", porta)) {
                    DataOutputStream saida = new DataOutputStream(s.getOutputStream());
                    DataInputStream entrada = new DataInputStream(s.getInputStream());
                    saida.writeUTF("RESERVAR 1 " + (i % 10 + 1));
                    String resposta = entrada.readUTF();
                    if (resposta.startsWith("OK ")) {
                        saida.writeUTF("CONFIRMAR " + resposta.split(" ")[1]);
                        assertEquals("VENDIDO", entrada.readUTF());
                    }
                    saida.writeUTF("SAIR");
                    assertEquals("TCHAU", entrada.readUTF());
                } catch (IOException e) {
                    throw new UncheckedIOException(e);
                }
            });
            assertEquals("AUDITORIA vendidos=10 duplicados=0", conversar(porta, "AUDITAR 1"));
        } finally {
            servidor.encerrar();
        }
    }
}

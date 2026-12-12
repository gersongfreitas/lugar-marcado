package br.ufpb.lugarmarcado.cliente;

import static org.junit.jupiter.api.Assertions.*;

import br.ufpb.lugarmarcado.servidor.Config;
import br.ufpb.lugarmarcado.servidor.rede.ServidorReservas;
import java.util.List;
import java.util.concurrent.LinkedBlockingQueue;
import java.util.concurrent.TimeUnit;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.Timeout;

class OuvinteUdpTest {

    @Test
    @Timeout(10)
    void recebeOMapaEmTempoReal() throws Exception {
        ServidorReservas servidor = new ServidorReservas(Config.de(new String[] {"--porta=0"}));
        int porta = servidor.iniciar();
        LinkedBlockingQueue<String> recebidos = new LinkedBlockingQueue<>();
        try (OuvinteUdp ouvinte = new OuvinteUdp(recebidos::add);
             ConexaoServidor conexao = new ConexaoServidor("localhost", porta)) {
            conexao.inscrever(ouvinte.porta());
            String ok = conexao.reservar(2, List.of(10));
            conexao.confirmar(Long.parseLong(ok.split(" ")[1]));
            assertEquals("ASSENTO 2 10 RESERVADO", recebidos.poll(5, TimeUnit.SECONDS));
            assertEquals("ASSENTO 2 10 VENDIDO", recebidos.poll(5, TimeUnit.SECONDS));
        } finally {
            servidor.encerrar();
        }
    }
}

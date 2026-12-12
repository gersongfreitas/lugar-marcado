package br.ufpb.lugarmarcado.carga;

import static org.junit.jupiter.api.Assertions.*;

import br.ufpb.lugarmarcado.servidor.Config;
import br.ufpb.lugarmarcado.servidor.rede.ServidorReservas;
import java.util.List;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.Timeout;

class ClienteSimuladoTest {

    @Test
    @Timeout(10)
    void compraEMedeCadaPedido() throws Exception {
        ServidorReservas servidor = new ServidorReservas(Config.de(new String[] {"--porta=0"}));
        int porta = servidor.iniciar();
        try {
            Resultado primeiro = new ClienteSimulado("localhost", porta, 1, List.of(3, 4)).call();
            assertTrue(primeiro.sucesso());
            assertEquals(2, primeiro.latenciasNs().size()); // RESERVAR e CONFIRMAR

            Resultado segundo = new ClienteSimulado("localhost", porta, 1, List.of(4)).call();
            assertFalse(segundo.sucesso());
            assertEquals(1, segundo.latenciasNs().size()); // só RESERVAR, que falhou
        } finally {
            servidor.encerrar();
        }
    }
}

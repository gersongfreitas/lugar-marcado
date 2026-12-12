package br.ufpb.lugarmarcado.carga;

import static org.junit.jupiter.api.Assertions.*;

import br.ufpb.lugarmarcado.servidor.Config;
import br.ufpb.lugarmarcado.servidor.rede.ServidorReservas;
import java.time.Duration;
import java.util.List;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.Timeout;

class RoboCargaTest {

    private static long sucessos(List<Resultado> resultados) {
        return resultados.stream().filter(Resultado::sucesso).count();
    }

    @Test
    @Timeout(30)
    void cargaNormalNaoDuplicaEVendeOQueAuditoriaConta() throws Exception {
        ServidorReservas servidor = new ServidorReservas(Config.de(new String[] {"--porta=0"}));
        int porta = servidor.iniciar();
        try {
            List<Resultado> resultados = RoboCarga.executar("localhost", porta, 300, "normal", Duration.ofSeconds(20));
            assertEquals(300, resultados.size());
            assertEquals(0, servidor.gerenciador().auditar(1).duplicados());
            assertEquals(servidor.gerenciador().vendas(), sucessos(resultados));
        } finally {
            servidor.encerrar();
        }
    }

    @Test
    @Timeout(30)
    void doubleBookingNoModoSeguroVendeUmaVezSo() throws Exception {
        ServidorReservas servidor = new ServidorReservas(Config.de(new String[] {"--porta=0"}));
        int porta = servidor.iniciar();
        try {
            List<Resultado> resultados = RoboCarga.executar("localhost", porta, 200, "double-booking", Duration.ofSeconds(20));
            assertEquals(1, sucessos(resultados));
        } finally {
            servidor.encerrar();
        }
    }

    @Test
    void cenarioDeadlockCruzaOsPedidos() {
        assertEquals(List.of(5, 6), RoboCarga.pedido("deadlock", 0));
        assertEquals(List.of(6, 5), RoboCarga.pedido("deadlock", 1));
        List<Integer> normal = RoboCarga.pedido("normal", 0);
        assertTrue(normal.size() == 1 || normal.size() == 2);
        assertThrows(IllegalArgumentException.class, () -> RoboCarga.pedido("outro", 0));
    }
}

package br.ufpb.lugarmarcado.servidor.rede;

import static org.junit.jupiter.api.Assertions.*;

import br.ufpb.lugarmarcado.cliente.ConexaoServidor;
import br.ufpb.lugarmarcado.servidor.Config;
import java.util.ArrayList;
import java.util.List;
import java.util.Set;
import java.util.stream.Collectors;
import org.junit.jupiter.api.Timeout;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

class EncerramentoTest {

    private static Set<Thread> threadsDoServidor() {
        return Thread.getAllStackTraces().keySet().stream()
                .filter(t -> t.getName().startsWith("lugar-") && t.isAlive())
                .collect(Collectors.toSet());
    }

    @ParameterizedTest
    @ValueSource(strings = {"iterativo", "thread", "pool", "virtual"})
    @Timeout(20)
    void encerraComCemClientesConectadosEmMenosDeCincoSegundos(String modelo) throws Exception {
        Set<Thread> antes = threadsDoServidor(); // sobras de outros testes não contam
        ServidorReservas servidor = new ServidorReservas(Config.de(new String[] {"--modelo=" + modelo, "--porta=0"}));
        int porta = servidor.iniciar();
        List<ConexaoServidor> clientes = new ArrayList<>();
        try {
            for (int i = 0; i < 100; i++) {
                clientes.add(new ConexaoServidor("localhost", porta));
            }
            // Uma venda feita antes do encerramento precisa continuar registrada.
            String ok = clientes.get(0).reservar(1, List.of(1));
            assertEquals("VENDIDO", clientes.get(0).confirmar(Long.parseLong(ok.split(" ")[1])));

            long inicio = System.nanoTime();
            servidor.encerrar();
            long ms = (System.nanoTime() - inicio) / 1_000_000;

            assertTrue(ms < 5000, "encerrar levou " + ms + " ms");
            Set<Thread> vivas = threadsDoServidor();
            vivas.removeAll(antes);
            assertEquals(Set.of(), vivas, "threads do servidor ainda vivas");
            assertEquals(1, servidor.gerenciador().vendas());
        } finally {
            for (ConexaoServidor c : clientes) {
                c.close();
            }
        }
    }
}

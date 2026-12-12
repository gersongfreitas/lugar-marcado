package br.ufpb.lugarmarcado.servidor.rede;

import static org.junit.jupiter.api.Assertions.*;

import br.ufpb.lugarmarcado.dominio.Sessao;
import br.ufpb.lugarmarcado.servidor.Config;
import br.ufpb.lugarmarcado.servidor.GerenciadorAssentos;
import br.ufpb.lugarmarcado.servidor.notificacao.NotificadorUdp;
import java.net.InetAddress;
import java.net.SocketException;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;

class ProtocoloTest {

    private final GerenciadorAssentos gerenciador = new GerenciadorAssentos(
            Config.padrao(), new Sessao(1, "Matine", 5), new Sessao(2, "Noite", 3));
    private final NotificadorUdp notificador = criarNotificador();
    private final Protocolo protocolo = new Protocolo(gerenciador, notificador, InetAddress.getLoopbackAddress(), true);

    private static NotificadorUdp criarNotificador() {
        try {
            return new NotificadorUdp();
        } catch (SocketException e) {
            throw new IllegalStateException(e);
        }
    }

    @AfterEach
    void encerrar() throws InterruptedException {
        gerenciador.encerrar();
        notificador.encerrar();
    }

    private String id(String respostaOk) {
        assertTrue(respostaOk.startsWith("OK "), respostaOk);
        return respostaOk.split(" ")[1];
    }

    @Test
    void listarEMapa() {
        protocolo.processarLinha("RESERVAR 1 2");
        assertEquals("SESSOES 1:Matine:4;2:Noite:3", protocolo.processarLinha("LISTAR"));
        assertEquals("MAPA 1 LRLLL", protocolo.processarLinha("MAPA 1"));
    }

    @Test
    void reservarConfirmarECancelar() {
        String vendida = id(protocolo.processarLinha("RESERVAR 1 1,2"));
        assertEquals("FALHA 2", protocolo.processarLinha("RESERVAR 1 2,3"));
        assertEquals("VENDIDO", protocolo.processarLinha("CONFIRMAR " + vendida));
        assertEquals("INEXISTENTE", protocolo.processarLinha("CANCELAR " + vendida));

        String cancelada = id(protocolo.processarLinha("RESERVAR 1 3"));
        assertEquals("CANCELADA", protocolo.processarLinha("CANCELAR " + cancelada));
        assertEquals("EXPIRADA", protocolo.processarLinha("CONFIRMAR " + cancelada));
        assertEquals("MAPA 1 VVLLL", protocolo.processarLinha("MAPA 1"));
        assertEquals("AUDITORIA vendidos=2 duplicados=0", protocolo.processarLinha("AUDITAR 1"));
    }

    @Test
    void esperar() {
        assertTrue(protocolo.processarLinha("ESPERAR 2 1").matches("OK \\d+ 1"));
        protocolo.processarLinha("RESERVAR 2 2,3");
        assertEquals("TIMEOUT", protocolo.processarLinha("ESPERAR 2 1"));
        assertEquals("ERRO indisponivel no modo iterativo",
                new Protocolo(gerenciador, notificador, InetAddress.getLoopbackAddress(), false)
                        .processarLinha("ESPERAR 2"));
    }

    @Test
    void inscrever() {
        assertEquals("INSCRITO", protocolo.processarLinha("INSCREVER 40000"));
        assertEquals("INSCRITO", protocolo.processarLinha("INSCREVER 40001")); // troca, não acumula
        assertEquals(1, notificador.totalInscritos());
        assertTrue(protocolo.processarLinha("INSCREVER 99999").startsWith("ERRO"));
        assertEquals(1, notificador.totalInscritos()); // o erro não derruba a inscrição válida

        protocolo.encerrar(); // conexão terminou
        assertEquals(0, notificador.totalInscritos());
    }

    @Test
    void sairELinhasInvalidas() {
        assertEquals("TCHAU", protocolo.processarLinha("sair"));
        assertTrue(protocolo.processarLinha("VOAR").startsWith("ERRO"));
        assertTrue(protocolo.processarLinha("").startsWith("ERRO"));
        assertTrue(protocolo.processarLinha("RESERVAR 1").startsWith("ERRO"));
        assertTrue(protocolo.processarLinha("RESERVAR 1 x").startsWith("ERRO"));
        assertTrue(protocolo.processarLinha("RESERVAR 1 99").startsWith("ERRO"));
        assertTrue(protocolo.processarLinha("MAPA 9").startsWith("ERRO"));
    }
}

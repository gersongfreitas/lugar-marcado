package br.ufpb.lugarmarcado.cliente;

import static org.junit.jupiter.api.Assertions.*;

import org.junit.jupiter.api.Test;

/** Testa só a lógica sem janela (roda em máquina sem tela). */
class ClienteSwingTest {

    @Test
    void cadaEstadoTemRotuloEmTextoAlemDaCor() {
        assertEquals("L", ClienteSwing.aparencia('L', false, false).rotulo());
        assertEquals("R", ClienteSwing.aparencia('R', false, false).rotulo());
        assertEquals("V", ClienteSwing.aparencia('V', false, false).rotulo());
        assertEquals("SEU", ClienteSwing.aparencia('R', true, false).rotulo());
        assertEquals("[L]", ClienteSwing.aparencia('L', false, true).rotulo());
        assertNotEquals(ClienteSwing.aparencia('L', false, false).cor(), ClienteSwing.aparencia('V', false, false).cor());
    }

    @Test
    void idDaReservaNaRespostaOk() {
        assertEquals(42, ClienteSwing.idReserva("OK 42"));
        assertEquals(7, ClienteSwing.idReserva("OK 7 15")); // resposta do ESPERAR: id e assento
    }

    @Test
    void interpretaANotificacaoUdp() {
        assertEquals(new ClienteSwing.Mudanca(1, 7, 'R'), ClienteSwing.Mudanca.de("ASSENTO 1 7 RESERVADO"));
        assertEquals(new ClienteSwing.Mudanca(2, 200, 'L'), ClienteSwing.Mudanca.de("ASSENTO 2 200 LIVRE"));
        assertThrows(IllegalArgumentException.class, () -> ClienteSwing.Mudanca.de("OI"));
    }
}

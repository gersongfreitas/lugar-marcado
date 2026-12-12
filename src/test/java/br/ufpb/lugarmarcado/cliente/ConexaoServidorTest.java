package br.ufpb.lugarmarcado.cliente;

import static org.junit.jupiter.api.Assertions.*;

import br.ufpb.lugarmarcado.servidor.Config;
import br.ufpb.lugarmarcado.servidor.rede.ServidorReservas;
import java.util.List;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.Timeout;

class ConexaoServidorTest {

    private ServidorReservas servidor;
    private int porta;

    @BeforeEach
    void subir() throws Exception {
        servidor = new ServidorReservas(Config.de(new String[] {"--porta=0"}));
        porta = servidor.iniciar();
    }

    @AfterEach
    void derrubar() throws InterruptedException {
        servidor.encerrar();
    }

    @Test
    @Timeout(10)
    void doisClientesDisputamOMesmoAssentoESoUmConsegue() throws Exception {
        try (ConexaoServidor ana = new ConexaoServidor("localhost", porta);
             ConexaoServidor beto = new ConexaoServidor("localhost", porta)) {
            assertTrue(ana.listar().startsWith("SESSOES 1:Matine:200"));
            String ok = ana.reservar(1, List.of(7, 8));
            assertTrue(ok.startsWith("OK "));
            assertEquals("FALHA 8", beto.reservar(1, List.of(8, 9)));
            assertEquals("VENDIDO", ana.confirmar(Long.parseLong(ok.split(" ")[1])));
            assertEquals("LLLLLLVVL", beto.mapa(1).substring(0, 9));
            ana.sair();
        }
    }

    @Test
    @Timeout(10)
    void erroDoServidorNoMapaNaoDerrubaAConexao() throws Exception {
        try (ConexaoServidor conexao = new ConexaoServidor("localhost", porta)) {
            IllegalArgumentException erro = assertThrows(IllegalArgumentException.class, () -> conexao.mapa(9));
            assertTrue(erro.getMessage().startsWith("ERRO"));
            assertEquals(200, conexao.mapa(2).length()); // a mesma conexão segue funcionando
        }
    }
}

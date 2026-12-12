package br.ufpb.lugarmarcado.servidor.rede;

import static org.junit.jupiter.api.Assertions.*;

import br.ufpb.lugarmarcado.dominio.Sessao;
import br.ufpb.lugarmarcado.servidor.Config;
import br.ufpb.lugarmarcado.servidor.GerenciadorAssentos;
import java.io.DataInputStream;
import java.io.DataOutputStream;
import java.io.EOFException;
import java.net.ServerSocket;
import java.net.Socket;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.Timeout;

class AtendenteTest {

    @Test
    @Timeout(10)
    void respondeCadaPedidoEFechaNoSair() throws Exception {
        GerenciadorAssentos g = new GerenciadorAssentos(Config.padrao(), new Sessao(1, "Matine", 3));
        try (ServerSocket acesso = new ServerSocket(0);
             Socket cliente = new Socket("localhost", acesso.getLocalPort())) {
            Socket conexao = acesso.accept();
            Thread.ofPlatform().start(new Atendente(conexao, new Protocolo(g, null, conexao.getInetAddress(), true)));

            DataOutputStream saida = new DataOutputStream(cliente.getOutputStream());
            DataInputStream entrada = new DataInputStream(cliente.getInputStream());
            saida.writeUTF("MAPA 1");
            assertEquals("MAPA 1 LLL", entrada.readUTF());
            saida.writeUTF("SAIR");
            assertEquals("TCHAU", entrada.readUTF());
            assertThrows(EOFException.class, entrada::readUTF); // o servidor fechou a conexão
        } finally {
            g.encerrar();
        }
    }
}

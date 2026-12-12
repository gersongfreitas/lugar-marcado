package br.ufpb.lugarmarcado.servidor.rede;

import java.io.DataInputStream;
import java.io.DataOutputStream;
import java.io.IOException;
import java.net.Socket;

/**
 * Atende UMA conexão: lê um pedido, responde, repete até SAIR ou até o cliente desconectar.
 * É Runnable para que a EstrategiaAtendimento decida em qual thread ele roda.
 */
public class Atendente implements Runnable {

    private final Socket conexao;
    private final Protocolo protocolo;

    public Atendente(Socket conexao, Protocolo protocolo) {
        this.conexao = conexao;
        this.protocolo = protocolo;
    }

    @Override
    public void run() {
        // try-with-resources: socket e streams fecham sempre, mesmo com erro.
        try (conexao;
             DataInputStream entrada = new DataInputStream(conexao.getInputStream());
             DataOutputStream saida = new DataOutputStream(conexao.getOutputStream())) {
            String resposta;
            do {
                // readUTF bloqueia esta thread até chegar um pedido (é aqui que ela passa quase todo o tempo).
                resposta = protocolo.processarLinha(entrada.readUTF());
                saida.writeUTF(resposta);
                saida.flush();
            } while (!resposta.equals("TCHAU"));
        } catch (IOException e) {
            // Cliente desconectou (EOFException) ou o servidor fechou o socket no encerramento: fim do atendimento.
        } finally {
            protocolo.encerrar();
        }
    }
}

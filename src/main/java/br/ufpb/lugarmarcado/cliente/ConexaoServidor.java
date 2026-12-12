package br.ufpb.lugarmarcado.cliente;

import java.io.DataInputStream;
import java.io.DataOutputStream;
import java.io.IOException;
import java.net.Socket;
import java.util.List;
import java.util.stream.Collectors;

/**
 * Lado cliente do protocolo: uma conexão TCP e um método por comando.
 * Não é thread-safe: cada pedido espera a sua resposta, então só uma thread deve usar cada conexão.
 */
public class ConexaoServidor implements AutoCloseable {

    private final Socket socket;
    private final DataInputStream entrada;
    private final DataOutputStream saida;

    public ConexaoServidor(String host, int porta) throws IOException {
        socket = new Socket(host, porta);
        entrada = new DataInputStream(socket.getInputStream());
        saida = new DataOutputStream(socket.getOutputStream());
    }

    /** Envia uma linha e bloqueia até a resposta chegar (uma requisição, uma resposta). */
    public String enviar(String pedido) throws IOException {
        saida.writeUTF(pedido);
        saida.flush();
        return entrada.readUTF();
    }

    public String listar() throws IOException {
        return enviar("LISTAR");
    }

    /**
     * Só as letras do mapa (ex.: "LLRV..."), sem o cabeçalho "MAPA <sessao>".
     * Se o servidor recusar (ex.: sessão inexistente), lança IllegalArgumentException com o ERRO:
     * o pedido foi inválido, mas a conexão continua boa (IOException ficaria para falha de rede).
     */
    public String mapa(int sessao) throws IOException {
        String resposta = enviar("MAPA " + sessao);
        String[] partes = resposta.split(" ");
        if (!partes[0].equals("MAPA")) {
            throw new IllegalArgumentException(resposta);
        }
        return partes[2];
    }

    public String reservar(int sessao, List<Integer> assentos) throws IOException {
        return enviar("RESERVAR " + sessao + " "
                + assentos.stream().map(String::valueOf).collect(Collectors.joining(",")));
    }

    public String confirmar(long idReserva) throws IOException {
        return enviar("CONFIRMAR " + idReserva);
    }

    public String cancelar(long idReserva) throws IOException {
        return enviar("CANCELAR " + idReserva);
    }

    public String esperar(int sessao) throws IOException {
        return enviar("ESPERAR " + sessao);
    }

    public String inscrever(int portaUdp) throws IOException {
        return enviar("INSCREVER " + portaUdp);
    }

    public String auditar(int sessao) throws IOException {
        return enviar("AUDITAR " + sessao);
    }

    /** Despede-se do servidor e fecha a conexão. */
    public void sair() throws IOException {
        try {
            enviar("SAIR");
        } finally {
            close();
        }
    }

    @Override
    public void close() throws IOException {
        socket.close();
    }
}

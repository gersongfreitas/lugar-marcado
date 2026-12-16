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
// APRESENTAÇÃO 1 — COMUNICAÇÃO TCP
// FALA: Os clientes Console e Swing usam esta classe para conversar com o servidor.
// O cliente envia pedidos, mas é o servidor que controla as reservas e a concorrência.
public class ConexaoServidor implements AutoCloseable {

    private final Socket socket;
    private final DataInputStream entrada;
    private final DataOutputStream saida;

    // APRESENTAÇÃO 1.1 — CONEXÃO
    // FALA: Aqui criamos um socket TCP. O host é o endereço e a porta identifica o serviço.
    // A entrada recebe as respostas e a saída envia os pedidos.
    public ConexaoServidor(String host, int porta) throws IOException {
        socket = new Socket(host, porta);
        entrada = new DataInputStream(socket.getInputStream());
        saida = new DataOutputStream(socket.getOutputStream());
    }

    /** Envia uma linha e bloqueia até a resposta chegar (uma requisição, uma resposta). */
    // APRESENTAÇÃO 1.2 — ENVIO E RESPOSTA
    // FALA: Este método envia um pedido e espera a resposta.
    // A conexão não é thread-safe: duas threads usando a mesma conexão poderiam misturar pedidos e respostas.
    // Por isso, usamos uma thread por vez em cada conexão.
    public String enviar(String pedido) throws IOException {
        // Envia a mensagem no formato UTF utilizado pelo protocolo do projeto.
        saida.writeUTF(pedido);
        // Força o envio de dados pendentes na saída.
        saida.flush();
        // Espera a resposta; é uma operação bloqueante para a thread que chamou o método.
        return entrada.readUTF();
    }

    // LISTAR: solicita a lista de sessões ao servidor.
    public String listar() throws IOException {
        return enviar("LISTAR");
    }

    /**
     * Só as letras do mapa (ex.: "LLRV..."), sem o cabeçalho "MAPA <sessao>".
     * Se o servidor recusar (ex.: sessão inexistente), lança IllegalArgumentException com o ERRO:
     * o pedido foi inválido, mas a conexão continua boa (IOException ficaria para falha de rede).
     */
    // MAPA: consulta o estado de cada assento. L = livre, R = reservado, V = vendido.
    public String mapa(int sessao) throws IOException {
        String resposta = enviar("MAPA " + sessao);
        String[] partes = resposta.split(" ");
        if (!partes[0].equals("MAPA")) {
            throw new IllegalArgumentException(resposta);
        }
        return partes[2];
    }

    // APRESENTAÇÃO 1.3 — COMANDOS (mostre rapidamente)
    // FALA: Este método monta a mensagem de reserva com o número da sessão e a lista de assentos.
    // Por exemplo: RESERVAR 1 5,6. Depois envia a mensagem na conexão TCP.
    public String reservar(int sessao, List<Integer> assentos) throws IOException {
        return enviar("RESERVAR " + sessao + " "
                + assentos.stream().map(String::valueOf).collect(Collectors.joining(",")));
    }

    // CONFIRMAR: pede ao servidor para efetivar a compra.
    public String confirmar(long idReserva) throws IOException {
        return enviar("CONFIRMAR " + idReserva);
    }

    // CANCELAR: pede ao servidor para cancelar a reserva.
    public String cancelar(long idReserva) throws IOException {
        return enviar("CANCELAR " + idReserva);
    }

    // ESPERAR: aguarda um assento disponível; pode bloquear por até 60 segundos por padrão.
    public String esperar(int sessao) throws IOException {
        return enviar("ESPERAR " + sessao);
    }

    // INSCREVER: informa ao servidor a porta UDP em que o cliente recebe notificações.
    public String inscrever(int portaUdp) throws IOException {
        return enviar("INSCREVER " + portaUdp);
    }

    // AUDITAR: pede ao servidor informações de vendas e duplicações.
    public String auditar(int sessao) throws IOException {
        return enviar("AUDITAR " + sessao);
    }

    /** Despede-se do servidor e fecha a conexão. */
    // Envia SAIR e fecha o socket mesmo se ocorrer um erro.
    // PRÓXIMO ARQUIVO: ClienteConsole.java.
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

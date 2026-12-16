package br.ufpb.lugarmarcado.cliente;

import java.io.DataInputStream;
import java.io.DataOutputStream;
import java.io.IOException;
import java.net.Socket;
import java.util.List;
import java.util.stream.Collectors;

/**
 * Esta classe é responsável pela comunicação TCP entre o cliente e o servidor.
 * Cada operação possui seu próprio método, como listar, reservar,
 * confirmar e cancelar assentos.
 *
 * Esta classe não é thread-safe, porque cada pedido precisa receber
 * sua resposta correspondente. Se várias threads utilizarem a mesma
 * conexão ao mesmo tempo, os pedidos e as respostas podem se misturar.
 * Por isso, utilizamos uma única thread por vez na mesma conexão.
 */
public class ConexaoServidor implements AutoCloseable {

    private final Socket socket;
    private final DataInputStream entrada;
    private final DataOutputStream saida;

    // Nesta classe, criamos uma conexão TCP com o servidor utilizando um socket. O host
    // identifica o servidor e a porta identifica o serviço. Também criamos um fluxo de entrada
    // para receber informações e um fluxo de saída para enviar informações.
    public ConexaoServidor(String host, int porta) throws IOException {
        socket = new Socket(host, porta);
        entrada = new DataInputStream(socket.getInputStream());
        saida = new DataOutputStream(socket.getOutputStream());
    }

    // Este método envia uma solicitação ao servidor e espera uma resposta. O writeUTF envia a
    // mensagem, o flush força o envio dos dados pendentes e o readUTF recebe a resposta.
    // Enquanto a resposta não chega, a thread que chamou o método fica bloqueada.
    public String enviar(String pedido) throws IOException {
        // Envia o pedido ao servidor.
        saida.writeUTF(pedido);
        // Força o envio dos dados pendentes.
        saida.flush();
        // Espera a resposta do servidor.
        return entrada.readUTF();
    }

    // Aqui enviamos o comando LISTAR para consultar as sessões disponíveis.
    public String listar() throws IOException {
        return enviar("LISTAR");
    }

    /**
     * O método retorna apenas as letras que representam a situação dos assentos.
     * Se a sessão não existir ou o pedido for inválido, lançamos IllegalArgumentException.
     * Isso não significa que a conexão foi perdida; IOException indica uma falha de comunicação.
     */
    // Neste método, consultamos o mapa de uma sessão. As letras representam o estado dos
    // assentos: L significa livre, R significa reservado e V significa vendido.
    public String mapa(int sessao) throws IOException {
        String resposta = enviar("MAPA " + sessao);
        String[] partes = resposta.split(" ");
        if (!partes[0].equals("MAPA")) {
            throw new IllegalArgumentException(resposta);
        }
        return partes[2];
    }

    // Aqui montamos o pedido de reserva utilizando o número da sessão e a lista dos assentos
    // escolhidos. Por exemplo, RESERVAR 1 5,6. O pedido é enviado ao servidor, que verifica a
    // disponibilidade e controla a reserva.
    public String reservar(int sessao, List<Integer> assentos) throws IOException {
        return enviar("RESERVAR " + sessao + " "
                + assentos.stream().map(String::valueOf).collect(Collectors.joining(",")));
    }

    // Utilizamos o identificador da reserva para enviar o pedido de confirmação ao servidor.
    public String confirmar(long idReserva) throws IOException {
        return enviar("CONFIRMAR " + idReserva);
    }

    // Aqui enviamos o identificador da reserva que o usuário deseja cancelar.
    public String cancelar(long idReserva) throws IOException {
        return enviar("CANCELAR " + idReserva);
    }

    // Este método envia o pedido para entrar na fila de espera e aguarda um assento disponível
    // ou o fim do prazo.
    public String esperar(int sessao) throws IOException {
        return enviar("ESPERAR " + sessao);
    }

    // Aqui informamos ao servidor a porta UDP do cliente para que ele possa enviar notificações
    // sobre mudanças nos assentos.
    public String inscrever(int portaUdp) throws IOException {
        return enviar("INSCREVER " + portaUdp);
    }

    // Envia um pedido de auditoria para consultar as vendas e possíveis duplicações da sessão.
    public String auditar(int sessao) throws IOException {
        return enviar("AUDITAR " + sessao);
    }

    // Enviamos o comando SAIR e fechamos a conexão. O finally garante o fechamento mesmo se
    // ocorrer um erro no envio.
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

package br.ufpb.lugarmarcado.carga;

import br.ufpb.lugarmarcado.cliente.ConexaoServidor;
import java.io.IOException;
import java.net.ConnectException;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.Callable;

/**
 * Um comprador: conecta, RESERVAR, CONFIRMAR se conseguiu, SAIR.
 * É Callable (e não Runnable) porque devolve um Resultado para o robô juntar.
 */
public class ClienteSimulado implements Callable<Resultado> {

    static final int TENTATIVAS_CONEXAO = 10;

    private final String host;
    private final int porta;
    private final int sessao;
    private final List<Integer> assentos;

    public ClienteSimulado(String host, int porta, int sessao, List<Integer> assentos) {
        this.host = host;
        this.porta = porta;
        this.sessao = sessao;
        this.assentos = assentos;
    }

    @Override
    public Resultado call() throws Exception {
        List<Long> latencias = new ArrayList<>();
        try (ConexaoServidor conexao = conectar()) {
            long inicio = System.nanoTime();
            String resposta = conexao.reservar(sessao, assentos);
            latencias.add(System.nanoTime() - inicio);

            boolean vendido = false;
            if (resposta.startsWith("OK ")) {
                inicio = System.nanoTime();
                vendido = conexao.confirmar(Long.parseLong(resposta.split(" ")[1])).equals("VENDIDO");
                latencias.add(System.nanoTime() - inicio);
            }
            conexao.enviar("SAIR");
            return new Resultado(vendido, latencias);
        }
    }

    /**
     * Se a fila de conexões do servidor estiver cheia, a conexão é recusada: tenta de novo,
     * esperando cada vez o dobro (10 ms, 20 ms, 40 ms...), para não martelar o servidor.
     */
    private ConexaoServidor conectar() throws IOException, InterruptedException {
        long espera = 10;
        for (int tentativa = 1; ; tentativa++) {
            try {
                return new ConexaoServidor(host, porta);
            } catch (ConnectException e) {
                if (tentativa == TENTATIVAS_CONEXAO) {
                    throw e;
                }
                Thread.sleep(espera);
                espera = Math.min(espera * 2, 1000);
            }
        }
    }
}

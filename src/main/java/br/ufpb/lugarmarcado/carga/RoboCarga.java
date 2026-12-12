package br.ufpb.lugarmarcado.carga;

import br.ufpb.lugarmarcado.cliente.Argumentos;
import br.ufpb.lugarmarcado.cliente.ConexaoServidor;
import java.io.IOException;
import java.time.Duration;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutionException;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.ThreadLocalRandom;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.TimeoutException;

/** Dispara N clientes simulados ao mesmo tempo contra o servidor. */
public class RoboCarga {

    static final int SESSAO = 1;
    static final int ASSENTOS = 200;

    /**
     * Pedido de cada cliente conforme o cenário:
     * normal = 1 ou 2 assentos aleatórios; double-booking = todos no assento 7;
     * deadlock = pares cruzados, metade pede 5,6 e metade pede 6,5.
     */
    static List<Integer> pedido(String cenario, int cliente) {
        return switch (cenario) {
            case "normal" -> {
                ThreadLocalRandom aleatorio = ThreadLocalRandom.current();
                int primeiro = aleatorio.nextInt(1, ASSENTOS + 1);
                int segundo = aleatorio.nextInt(1, ASSENTOS + 1);
                yield aleatorio.nextBoolean() || primeiro == segundo ? List.of(primeiro) : List.of(primeiro, segundo);
            }
            case "double-booking" -> List.of(7);
            case "deadlock" -> cliente % 2 == 0 ? List.of(5, 6) : List.of(6, 5);
            default -> throw new IllegalArgumentException("cenário inválido: " + cenario);
        };
    }

    /**
     * Roda os clientes e espera os resultados até o limite. Quem não terminar a tempo
     * (ex.: preso num deadlock) vira Resultado.SEM_RESPOSTA.
     */
    public static List<Resultado> executar(String host, int porta, int clientes, String cenario, Duration limite)
            throws InterruptedException {
        // Threads virtuais: cada cliente passa quase todo o tempo esperando a rede, e milhares delas
        // custam pouco. Assim o robô não vira o gargalo do benchmark.
        ExecutorService executor = Executors.newVirtualThreadPerTaskExecutor();
        // Largada: todos os clientes esperam no latch e saem juntos, para disputarem de verdade.
        CountDownLatch largada = new CountDownLatch(1);
        List<Future<Resultado>> futuros = new ArrayList<>();
        for (int i = 0; i < clientes; i++) {
            ClienteSimulado cliente = new ClienteSimulado(host, porta, SESSAO, pedido(cenario, i));
            futuros.add(executor.submit(() -> {
                largada.await();
                return cliente.call();
            }));
        }
        largada.countDown();

        long prazo = System.nanoTime() + limite.toNanos();
        List<Resultado> resultados = new ArrayList<>();
        for (Future<Resultado> futuro : futuros) {
            try {
                resultados.add(futuro.get(Math.max(0, prazo - System.nanoTime()), TimeUnit.NANOSECONDS));
            } catch (TimeoutException e) {
                resultados.add(Resultado.SEM_RESPOSTA);
            } catch (ExecutionException e) {
                resultados.add(new Resultado(false, List.of())); // falha de conexão
            }
        }
        // shutdownNow interrompe quem ficou preso; em thread virtual isso também fecha o socket bloqueado.
        executor.shutdownNow();
        return resultados;
    }

    public static void main(String[] args) throws InterruptedException, IOException {
        Map<String, String> a = Argumentos.ler(args);
        String host = a.getOrDefault("host", "localhost");
        int porta = Integer.parseInt(a.getOrDefault("porta", "5000"));
        int clientes = Integer.parseInt(a.getOrDefault("clientes", "500"));
        String cenario = a.getOrDefault("cenario", "normal");
        Duration limite = Duration.ofSeconds(Long.parseLong(a.getOrDefault("limite", "15")));

        System.out.printf("Disparando %d clientes, cenário %s...%n", clientes, cenario);
        List<Resultado> resultados = executar(host, porta, clientes, cenario, limite);
        long sucessos = resultados.stream().filter(Resultado::sucesso).count();
        long semResposta = resultados.stream().filter(r -> r == Resultado.SEM_RESPOSTA).count();
        System.out.printf("Compras confirmadas: %d | recusadas: %d | sem resposta em %d s: %d%n",
                sucessos, clientes - sucessos - semResposta, limite.toSeconds(), semResposta);
        if (semResposta > 0) {
            System.out.println("Clientes sem resposta: possível DEADLOCK no servidor (veja o painel).");
        } else {
            try (ConexaoServidor conexao = new ConexaoServidor(host, porta)) {
                System.out.println(conexao.auditar(SESSAO));
            }
        }
        System.exit(0); // threads de clientes presos num deadlock não seguram o robô
    }
}

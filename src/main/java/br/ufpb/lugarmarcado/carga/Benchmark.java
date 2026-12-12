package br.ufpb.lugarmarcado.carga;

import br.ufpb.lugarmarcado.cliente.Argumentos;
import br.ufpb.lugarmarcado.servidor.Config;
import br.ufpb.lugarmarcado.servidor.rede.ServidorReservas;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Duration;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.Locale;
import java.util.Map;

/**
 * Compara os 4 modelos de servidor: para cada modelo e cada quantidade de clientes, sobe o servidor
 * nesta mesma JVM, roda o robô algumas vezes e tira a média. Saída em tabela e em CSV.
 */
public class Benchmark {

    static final String CABECALHO =
            "modelo,clientes,tempo_total_ms,vazao_req_s,latencia_media_ms,latencia_p95_ms,sucessos,falhas,duplicados";

    record Linha(String modelo, int clientes, double tempoTotalMs, double vazaoReqS, double latenciaMediaMs,
            double latenciaP95Ms, double sucessos, double falhas, long duplicados) {

        String csv() {
            return String.format(Locale.ROOT, "%s,%d,%.1f,%.1f,%.2f,%.2f,%.1f,%.1f,%d", modelo, clientes,
                    tempoTotalMs, vazaoReqS, latenciaMediaMs, latenciaP95Ms, sucessos, falhas, duplicados);
        }

        String tabela() {
            return String.format(Locale.ROOT, "%-9s %8d %12.1f %12.1f %10.2f %10.2f %9.1f %9.1f %5d", modelo,
                    clientes, tempoTotalMs, vazaoReqS, latenciaMediaMs, latenciaP95Ms, sucessos, falhas, duplicados);
        }
    }

    /** Mede um modelo com N clientes, repetindo e tirando a média. */
    static Linha medir(String modelo, int clientes, int repeticoes, int atrasoPagamentoMs) throws Exception {
        double tempoTotalMs = 0;
        double vazao = 0;
        long sucessos = 0;
        long duplicados = 0;
        List<Long> latencias = new ArrayList<>();
        for (int rodada = 0; rodada < repeticoes; rodada++) {
            // Servidor novo a cada rodada: todas começam com os assentos livres e são comparáveis.
            ServidorReservas servidor = new ServidorReservas(Config.de(new String[] {
                    "--modelo=" + modelo, "--porta=0", "--atraso-pagamento=" + atrasoPagamentoMs}));
            int porta = servidor.iniciar();
            try {
                long inicio = System.nanoTime();
                List<Resultado> resultados = RoboCarga.executar("localhost", porta, clientes, "normal", Duration.ofMinutes(10));
                long duracaoNs = System.nanoTime() - inicio;

                long pedidos = resultados.stream().mapToLong(r -> r.latenciasNs().size()).sum();
                tempoTotalMs += duracaoNs / 1e6;
                vazao += pedidos / (duracaoNs / 1e9);
                resultados.forEach(r -> latencias.addAll(r.latenciasNs()));
                sucessos += resultados.stream().filter(Resultado::sucesso).count();
                // Mesma conta do comando AUDITAR, chamada direto porque o servidor está nesta JVM.
                duplicados += servidor.gerenciador().auditar(RoboCarga.SESSAO).duplicados();
            } finally {
                servidor.encerrar();
            }
        }
        latencias.sort(null);
        double mediaMs = latencias.stream().mapToLong(Long::longValue).average().orElse(0) / 1e6;
        double p95Ms = latencias.isEmpty() ? 0 : latencias.get((int) Math.ceil(0.95 * latencias.size()) - 1) / 1e6;
        return new Linha(modelo, clientes, tempoTotalMs / repeticoes, vazao / repeticoes, mediaMs, p95Ms,
                (double) sucessos / repeticoes, (double) (clientes * repeticoes - sucessos) / repeticoes, duplicados);
    }

    static void salvarCsv(List<Linha> linhas, Path arquivo) throws IOException {
        if (arquivo.getParent() != null) {
            Files.createDirectories(arquivo.getParent());
        }
        List<String> texto = new ArrayList<>(List.of(CABECALHO));
        linhas.forEach(l -> texto.add(l.csv()));
        Files.write(arquivo, texto);
    }

    public static void main(String[] args) throws Exception {
        Map<String, String> a = Argumentos.ler(args);
        List<Integer> quantidades = Arrays.stream(a.getOrDefault("clientes", "10,100,1000").split(","))
                .map(Integer::valueOf).toList();
        List<String> modelos = List.of(a.getOrDefault("modelos", "iterativo,thread,pool,virtual").split(","));
        int repeticoes = Integer.parseInt(a.getOrDefault("repeticoes", "3"));
        int atraso = Integer.parseInt(a.getOrDefault("atraso-pagamento", "50"));
        Path saida = Path.of(a.getOrDefault("saida", "resultados/benchmark.csv"));

        System.out.printf("Benchmark: %d repetições, atraso de pagamento %d ms%n", repeticoes, atraso);
        System.out.printf("%-9s %8s %12s %12s %10s %10s %9s %9s %5s%n", "modelo", "clientes", "tempo(ms)",
                "vazão(r/s)", "lat.med", "lat.p95", "sucessos", "falhas", "dupl");
        List<Linha> linhas = new ArrayList<>();
        for (String modelo : modelos) {
            for (int clientes : quantidades) {
                Linha linha = medir(modelo, clientes, repeticoes, atraso);
                System.out.println(linha.tabela());
                linhas.add(linha);
            }
        }
        salvarCsv(linhas, saida);
        System.out.println("CSV salvo em " + saida);
    }
}

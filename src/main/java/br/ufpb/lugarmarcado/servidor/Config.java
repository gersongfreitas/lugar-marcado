package br.ufpb.lugarmarcado.servidor;

import java.time.Duration;
import java.util.Set;

/**
 * Parâmetros do servidor, lidos da linha de comando no formato --chave=valor.
 * É um record (imutável): pode ser compartilhado entre threads sem trava.
 */
public record Config(String modelo, Modo modo, int porta, Duration ttl, int pool, Duration atrasoPagamento) {

    /** Como o GerenciadorAssentos sincroniza. Os modos inseguros existem só para a demonstração. */
    public enum Modo { SEGURO, SEM_SINCRONIZACAO, ORDEM_LIVRE }

    public static final Set<String> MODELOS = Set.of("iterativo", "thread", "pool", "virtual");

    public static Config padrao() {
        return new Config("virtual", Modo.SEGURO, 5000, Duration.ofSeconds(60), 16, Duration.ZERO);
    }

    public static Config de(String[] args) {
        Config c = padrao();
        for (String arg : args) {
            String[] partes = arg.split("=", 2);
            if (partes.length != 2 || !partes[0].startsWith("--")) {
                throw new IllegalArgumentException("parâmetro inválido: " + arg + " (use --chave=valor)");
            }
            String valor = partes[1];
            c = switch (partes[0]) {
                case "--modelo" -> {
                    if (!MODELOS.contains(valor)) throw new IllegalArgumentException("modelo inválido: " + valor);
                    yield new Config(valor, c.modo, c.porta, c.ttl, c.pool, c.atrasoPagamento);
                }
                case "--modo" -> new Config(c.modelo, modo(valor), c.porta, c.ttl, c.pool, c.atrasoPagamento);
                case "--porta" -> new Config(c.modelo, c.modo, Integer.parseInt(valor), c.ttl, c.pool, c.atrasoPagamento);
                case "--ttl" -> new Config(c.modelo, c.modo, c.porta, Duration.ofSeconds(Long.parseLong(valor)), c.pool, c.atrasoPagamento);
                case "--pool" -> new Config(c.modelo, c.modo, c.porta, c.ttl, Integer.parseInt(valor), c.atrasoPagamento);
                case "--atraso-pagamento" -> new Config(c.modelo, c.modo, c.porta, c.ttl, c.pool, Duration.ofMillis(Long.parseLong(valor)));
                default -> throw new IllegalArgumentException("parâmetro desconhecido: " + partes[0]);
            };
        }
        return c;
    }

    private static Modo modo(String valor) {
        return switch (valor) {
            case "seguro" -> Modo.SEGURO;
            case "sem-sync" -> Modo.SEM_SINCRONIZACAO;
            case "ordem-livre" -> Modo.ORDEM_LIVRE;
            default -> throw new IllegalArgumentException("modo inválido: " + valor);
        };
    }
}

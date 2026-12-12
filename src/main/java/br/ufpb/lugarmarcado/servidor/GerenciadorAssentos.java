package br.ufpb.lugarmarcado.servidor;

import br.ufpb.lugarmarcado.dominio.Assento;
import br.ufpb.lugarmarcado.dominio.EstadoAssento;
import br.ufpb.lugarmarcado.dominio.Reserva;
import br.ufpb.lugarmarcado.dominio.Sessao;
import java.util.Arrays;
import java.util.Collection;
import java.util.List;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;
import java.util.function.Function;
import java.util.stream.Collectors;

/**
 * Núcleo concorrente: todas as threads de atendimento chamam este objeto ao mesmo tempo.
 * Regra de ouro: o estado de um assento só muda com a trava daquele assento.
 */
public class GerenciadorAssentos {

    private final Config config;

    // Criado uma vez no construtor e nunca mais alterado: leitura concorrente sem trava.
    private final Map<Integer, Sessao> sessoes;

    // ConcurrentHashMap: várias threads registram e consultam reservas ao mesmo tempo.
    private final Map<Long, Reserva> reservas = new ConcurrentHashMap<>();

    public GerenciadorAssentos(Config config, Sessao... sessoes) {
        this.config = config;
        this.sessoes = Arrays.stream(sessoes)
                .collect(Collectors.toUnmodifiableMap(Sessao::id, Function.identity()));
    }

    public Collection<Sessao> sessoes() {
        return sessoes.values();
    }

    public Sessao sessao(int id) {
        Sessao s = sessoes.get(id);
        if (s == null) {
            throw new IllegalArgumentException("sessão inexistente: " + id);
        }
        return s;
    }

    public Reserva reserva(long id) {
        return reservas.get(id);
    }

    public ResultadoReserva reservar(int idSessao, List<Integer> numeros) {
        if (numeros.size() != 1) {
            throw new IllegalArgumentException("por enquanto, um assento por pedido");
        }
        Assento assento = sessao(idSessao).assento(numeros.get(0));

        assento.trava().lock();
        try {
            // REGIÃO CRÍTICA. "Está livre?" e "marcar como reservado" ficam sob a MESMA trava.
            // Sem ela, duas threads podiam ver LIVRE ao mesmo tempo e as duas reservariam (double booking).
            if (assento.estado() != EstadoAssento.LIVRE) {
                return ResultadoReserva.falha(List.of(assento.numero()));
            }
            Reserva reserva = new Reserva(idSessao, List.of(assento.numero()));
            assento.mudar(EstadoAssento.RESERVADO, reserva.id());
            reservas.put(reserva.id(), reserva);
            return ResultadoReserva.ok(reserva);
        } finally {
            // finally: a trava é solta mesmo se algo lançar exceção, senão o assento ficaria preso para sempre.
            assento.trava().unlock();
        }
    }

    /** Estados atuais. Lê sem trava (campos volatile): é uma foto, pode mudar logo depois. */
    public List<EstadoAssento> mapa(int idSessao) {
        return sessao(idSessao).assentos().stream().map(Assento::estado).toList();
    }

    /**
     * Conta vendidos e duplicados. Duplicado = assento reivindicado por mais de uma reserva válida
     * (ATIVA ou CONFIRMADA). Olha as reservas, não o assento, porque o assento só guarda o último dono.
     */
    public Auditoria auditar(int idSessao) {
        Sessao sessao = sessao(idSessao);
        long vendidos = sessao.assentos().stream().filter(a -> a.estado() == EstadoAssento.VENDIDO).count();
        Map<Integer, Long> donosPorAssento = reservas.values().stream()
                .filter(r -> r.sessao() == idSessao)
                .filter(r -> r.estado() == Reserva.Estado.ATIVA || r.estado() == Reserva.Estado.CONFIRMADA)
                .flatMap(r -> r.assentos().stream())
                .collect(Collectors.groupingBy(Function.identity(), Collectors.counting()));
        long duplicados = donosPorAssento.values().stream().filter(donos -> donos > 1).count();
        return new Auditoria(vendidos, duplicados);
    }
}

package br.ufpb.lugarmarcado.servidor;

import br.ufpb.lugarmarcado.dominio.Assento;
import br.ufpb.lugarmarcado.dominio.EstadoAssento;
import br.ufpb.lugarmarcado.dominio.Reserva;
import br.ufpb.lugarmarcado.dominio.Sessao;
import br.ufpb.lugarmarcado.servidor.notificacao.Evento;
import java.time.Duration;
import java.util.Arrays;
import java.util.Collection;
import java.util.List;
import java.util.Map;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.ExecutionException;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.TimeoutException;
import java.util.concurrent.atomic.LongAdder;
import java.util.function.Consumer;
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

    // Vigia de reservas presas: thread que está reservando -> instante (nanoTime) em que começou.
    private final Map<Thread, Long> emAndamento = new ConcurrentHashMap<>();

    private final AgendadorExpiracao agendador = new AgendadorExpiracao();

    // Uma fila de espera por sessão. O mapa é fixo; cada fila é thread-safe.
    private final Map<Integer, FilaEspera> filas;

    // Quem quer saber das mudanças de assento (o NotificadorUdp). volatile: definido uma vez,
    // na subida do servidor, e lido por todas as threads de atendimento.
    private volatile Consumer<Evento> aoMudarAssento = evento -> {};

    // Contadores do painel. LongAdder: muitas threads somam ao mesmo tempo e o painel lê só 1 vez por
    // segundo; cada thread soma numa célula própria, sem disputar um único AtomicLong.
    private final LongAdder reservasFeitas = new LongAdder();
    private final LongAdder vendas = new LongAdder();
    private final LongAdder conflitosEvitados = new LongAdder();

    public GerenciadorAssentos(Config config, Sessao... sessoes) {
        this.config = config;
        this.sessoes = Arrays.stream(sessoes)
                .collect(Collectors.toUnmodifiableMap(Sessao::id, Function.identity()));
        this.filas = Arrays.stream(sessoes)
                .collect(Collectors.toUnmodifiableMap(Sessao::id, s -> new FilaEspera()));
    }

    /**
     * Registra quem recebe as mudanças de assento. É chamado COM a trava do assento, então
     * precisa ser rápido e sem I/O: o NotificadorUdp só enfileira.
     */
    public void aoMudarAssento(Consumer<Evento> ouvinte) {
        this.aoMudarAssento = ouvinte;
    }

    private void avisar(int idSessao, Assento a) {
        aoMudarAssento.accept(new Evento(idSessao, a.numero(), a.estado()));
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

    /**
     * Reserva todos os assentos pedidos ou nenhum (tudo ou nada).
     * Devolve a reserva criada ou a lista dos assentos que já estavam ocupados.
     */
    public ResultadoReserva reservar(int idSessao, List<Integer> numeros) {
        Sessao sessao = sessao(idSessao);
        if (numeros.isEmpty()) {
            throw new IllegalArgumentException("nenhum assento pedido");
        }
        List<Assento> assentos = numeros.stream().distinct().sorted().map(sessao::assento).toList();
        List<Assento> travas = switch (config.modo()) {
            // Ordem crescente: todas as threads travam na mesma ordem, então nunca há espera circular
            // (A segura 5 e quer 6 enquanto B segura 6 e quer 5). Isso elimina o deadlock.
            case SEGURO -> assentos;
            // Demonstração: trava na ordem do cliente. "5,6" e "6,5" ao mesmo tempo = deadlock.
            case ORDEM_LIVRE -> numeros.stream().distinct().map(sessao::assento).toList();
            // Demonstração: nenhuma trava, a região crítica fica desprotegida.
            case SEM_SINCRONIZACAO -> List.of();
        };

        // Vigia: registra quando esta thread começou a reservar. Se ela ficar presa num deadlock,
        // o registro envelhece e reservasPresas() acusa. ConcurrentHashMap: muitas threads ao mesmo tempo.
        emAndamento.put(Thread.currentThread(), System.nanoTime());
        try {
            for (Assento a : travas) {
                if (config.modo() == Config.Modo.ORDEM_LIVRE && a != travas.get(0)) {
                    dormir(50); // alarga a janela para as duas threads pegarem a primeira trava
                }
                a.trava().lock();
            }
            return reservarComTravas(idSessao, assentos);
        } finally {
            // finally: as travas são soltas mesmo se algo lançar exceção, senão os assentos ficariam presos.
            destravar(travas);
            emAndamento.remove(Thread.currentThread());
        }
    }

    /** Chamado com as travas de todos os assentos já seguras (exceto no modo SEM_SINCRONIZACAO). */
    private ResultadoReserva reservarComTravas(int idSessao, List<Assento> assentos) {
        // REGIÃO CRÍTICA. "Estão livres?" e "marcar como reservados" ficam sob as MESMAS travas.
        // Sem elas, duas threads podiam ver LIVRE ao mesmo tempo e as duas reservariam (double booking).
        List<Integer> ocupados = assentos.stream()
                .filter(a -> a.estado() != EstadoAssento.LIVRE)
                .map(Assento::numero)
                .toList();
        if (!ocupados.isEmpty()) {
            conflitosEvitados.increment();
            return ResultadoReserva.falha(ocupados);
        }
        if (config.modo() == Config.Modo.SEM_SINCRONIZACAO) {
            // Alarga a janela entre "verificar" e "marcar": outras threads também veem LIVRE
            // e reservam o mesmo assento. É o double booking da demonstração.
            dormir(1);
        }
        Reserva reserva = new Reserva(idSessao, assentos.stream().map(Assento::numero).toList());
        for (Assento a : assentos) {
            a.mudar(EstadoAssento.RESERVADO, reserva.id());
            avisar(idSessao, a);
        }
        registrar(reserva);
        reservasFeitas.increment();
        return ResultadoReserva.ok(reserva);
    }

    /** Guarda a reserva e agenda a expiração dela para daqui a ttl. */
    private void registrar(Reserva reserva) {
        reservas.put(reserva.id(), reserva);
        reserva.definirExpiracao(agendador.agendar(() -> expirar(reserva.id()), config.ttl()));
    }

    /**
     * Pede um assento qualquer da sessão. Se não houver livre, entra na fila e BLOQUEIA até um
     * assento ser liberado para esta thread ou o tempo acabar. Devolve a reserva, ou null no timeout.
     */
    public Reserva esperar(int idSessao, Duration timeout) {
        for (Assento a : sessao(idSessao).assentos()) {
            if (a.estado() == EstadoAssento.LIVRE) {
                ResultadoReserva r = reservar(idSessao, List.of(a.numero()));
                if (r.sucesso()) {
                    return r.reserva();
                }
            }
        }
        // shortcut: um assento liberado entre a busca acima e a entrada na fila fica LIVRE sem ir
        // para ninguém; o cliente espera até o próximo ou até o timeout. Raro, e não quebra nenhuma invariante.
        FilaEspera fila = filas.get(idSessao);
        CompletableFuture<Reserva> espera = fila.entrar();
        try {
            return espera.get(timeout.toNanos(), TimeUnit.NANOSECONDS);
        } catch (TimeoutException | InterruptedException e) {
            if (e instanceof InterruptedException) {
                Thread.currentThread().interrupt(); // preserva o pedido de interrupção (encerramento)
            }
            // Desiste. Se o cancel falhar é porque o liberador entregou a reserva neste exato instante:
            // fica com ela, senão o assento ficaria reservado para ninguém.
            if (espera.cancel(false)) {
                fila.sair(espera);
                return null;
            }
            return espera.join();
        } catch (ExecutionException e) {
            throw new IllegalStateException(e);
        }
    }

    public int tamanhoFila(int idSessao) {
        return filas.get(idSessao).tamanho();
    }

    public long reservasFeitas() {
        return reservasFeitas.sum();
    }

    public long vendas() {
        return vendas.sum();
    }

    /** Pedidos recusados porque o assento já tinha dono: cada um seria um double booking sem as travas. */
    public long conflitosEvitados() {
        return conflitosEvitados.sum();
    }

    /** Quantas reservas estão em andamento há mais tempo que o limite (sinal de deadlock). */
    public long reservasPresas(Duration limite) {
        long agora = System.nanoTime();
        return emAndamento.values().stream().filter(inicio -> agora - inicio > limite.toNanos()).count();
    }

    /**
     * Confirma (paga) uma reserva ATIVA: os assentos viram VENDIDO.
     * Devolve true se a reserva terminou CONFIRMADA; false se ela expirou, foi cancelada ou não existe.
     */
    public boolean confirmar(long idReserva) {
        Reserva reserva = reservas.get(idReserva);
        if (reserva == null) {
            return false;
        }
        // Simula o gateway de pagamento ANTES de travar. Dormir segurando a trava faria todo mundo
        // que quer estes assentos esperar o pagamento alheio.
        if (!config.atrasoPagamento().isZero()) {
            dormir(config.atrasoPagamento().toMillis());
        }
        List<Assento> assentos = assentosDe(reserva);
        travar(assentos);
        try {
            // Conferido DENTRO da região crítica: confirmar e expirar podem disputar a mesma reserva,
            // e só quem encontrar ATIVA vence.
            if (reserva.estado() != Reserva.Estado.ATIVA) {
                return reserva.estado() == Reserva.Estado.CONFIRMADA;
            }
            reserva.mudar(Reserva.Estado.CONFIRMADA);
            vendas.increment();
            for (Assento a : assentos) {
                a.mudar(EstadoAssento.VENDIDO, reserva.id());
                avisar(reserva.sessao(), a);
            }
            reserva.cancelarExpiracao();
            return true;
        } finally {
            destravar(assentos);
        }
    }

    /** Cancela uma reserva ATIVA: os assentos voltam a LIVRE. Devolve false se não havia o que cancelar. */
    public boolean cancelar(long idReserva) {
        return terminar(idReserva, Reserva.Estado.CANCELADA);
    }

    /** Chamado pelo agendador quando o ttl acaba. Pacote: os testes forçam a corrida com confirmar. */
    void expirar(long idReserva) {
        terminar(idReserva, Reserva.Estado.EXPIRADA);
    }

    private boolean terminar(long idReserva, Reserva.Estado estadoFinal) {
        Reserva reserva = reservas.get(idReserva);
        if (reserva == null) {
            return false;
        }
        // reserva.assentos() já está em ordem crescente: mesma ordem de travas do reservar.
        List<Assento> assentos = assentosDe(reserva);
        travar(assentos);
        try {
            // O estado da reserva é conferido DENTRO da região crítica: se duas threads tentarem
            // encerrar a mesma reserva, só a primeira encontra ATIVA.
            if (reserva.estado() != Reserva.Estado.ATIVA) {
                return false;
            }
            reserva.mudar(estadoFinal);
            reserva.cancelarExpiracao();
            for (Assento a : assentos) {
                if (a.idReserva() == reserva.id()) {
                    liberar(reserva.sessao(), a);
                }
            }
            return true;
        } finally {
            destravar(assentos);
        }
    }

    /**
     * Chamado COM a trava do assento. Entrega o assento ao primeiro da fila que ainda espera
     * (criando a reserva dele aqui dentro, sem soltar a trava); se a fila estiver vazia, marca LIVRE.
     * Por estar na região crítica, ninguém "fura a fila" reservando o assento no meio do caminho.
     */
    private void liberar(int idSessao, Assento assento) {
        FilaEspera fila = filas.get(idSessao);
        CompletableFuture<Reserva> espera;
        while ((espera = fila.proximo()) != null) {
            Reserva nova = new Reserva(idSessao, List.of(assento.numero()));
            assento.mudar(EstadoAssento.RESERVADO, nova.id());
            // Registra ANTES de entregar: quem recebe pode confirmar na hora e precisa achar a reserva.
            registrar(nova);
            if (espera.complete(nova)) {
                avisar(idSessao, assento);
                return;
            }
            // O cliente desistiu entre proximo() e complete(): desfaz e tenta o próximo da fila.
            nova.cancelarExpiracao();
            reservas.remove(nova.id());
        }
        assento.mudar(EstadoAssento.LIVRE, 0);
        avisar(idSessao, assento);
    }

    /** Desliga o agendador de expiração. */
    public void encerrar() throws InterruptedException {
        agendador.encerrar();
    }

    private List<Assento> assentosDe(Reserva reserva) {
        Sessao sessao = sessao(reserva.sessao());
        return reserva.assentos().stream().map(sessao::assento).toList();
    }

    private static void travar(List<Assento> assentos) {
        for (Assento a : assentos) {
            a.trava().lock();
        }
    }

    private static void destravar(List<Assento> assentos) {
        for (Assento a : assentos) {
            a.trava().unlock();
        }
    }

    /** Pausa usada só nos modos de demonstração. Se interrompida, preserva o sinal de interrupção. */
    private static void dormir(long ms) {
        try {
            Thread.sleep(ms);
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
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

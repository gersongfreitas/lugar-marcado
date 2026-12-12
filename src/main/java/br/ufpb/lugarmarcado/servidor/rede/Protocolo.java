package br.ufpb.lugarmarcado.servidor.rede;

import br.ufpb.lugarmarcado.dominio.EstadoAssento;
import br.ufpb.lugarmarcado.dominio.Reserva;
import br.ufpb.lugarmarcado.dominio.Sessao;
import br.ufpb.lugarmarcado.servidor.Auditoria;
import br.ufpb.lugarmarcado.servidor.GerenciadorAssentos;
import br.ufpb.lugarmarcado.servidor.ResultadoReserva;
import br.ufpb.lugarmarcado.servidor.notificacao.NotificadorUdp;
import java.net.InetAddress;
import java.net.InetSocketAddress;
import java.time.Duration;
import java.util.Arrays;
import java.util.Comparator;
import java.util.List;
import java.util.stream.Collectors;

/**
 * Interpreta uma linha do protocolo e devolve a resposta. Não sabe nada de socket: dá para testar sozinho.
 * Um Protocolo por conexão; o GerenciadorAssentos por trás é compartilhado por todas.
 */
public class Protocolo {

    static final Duration ESPERA_PADRAO = Duration.ofSeconds(60);

    private final GerenciadorAssentos gerenciador;
    private final NotificadorUdp notificador;
    private final InetAddress enderecoCliente;
    private final boolean esperaPermitida;
    private InetSocketAddress inscricao; // só a thread desta conexão usa: não precisa de trava

    /** esperaPermitida = false no modelo iterativo: um ESPERAR bloquearia o servidor inteiro. */
    public Protocolo(GerenciadorAssentos gerenciador, NotificadorUdp notificador, InetAddress enderecoCliente,
            boolean esperaPermitida) {
        this.gerenciador = gerenciador;
        this.notificador = notificador;
        this.enderecoCliente = enderecoCliente;
        this.esperaPermitida = esperaPermitida;
    }

    public String processarLinha(String linha) {
        String[] partes = linha.trim().split("\\s+");
        try {
            return switch (partes[0].toUpperCase()) {
                case "LISTAR" -> listar();
                case "MAPA" -> mapa(inteiro(partes, 1));
                case "RESERVAR" -> reservar(inteiro(partes, 1), numeros(partes, 2));
                case "CONFIRMAR" -> gerenciador.confirmar(longo(partes, 1)) ? "VENDIDO" : "EXPIRADA";
                case "CANCELAR" -> gerenciador.cancelar(longo(partes, 1)) ? "CANCELADA" : "INEXISTENTE";
                case "ESPERAR" -> esperar(partes);
                case "INSCREVER" -> inscrever(inteiro(partes, 1));
                case "AUDITAR" -> auditar(inteiro(partes, 1));
                case "SAIR" -> "TCHAU";
                default -> "ERRO comando desconhecido: " + partes[0];
            };
        } catch (IllegalArgumentException e) { // inclui NumberFormatException
            return "ERRO " + e.getMessage();
        }
    }

    private String listar() {
        return "SESSOES " + gerenciador.sessoes().stream()
                .sorted(Comparator.comparingInt(Sessao::id))
                .map(s -> s.id() + ":" + s.nome() + ":" + livres(s))
                .collect(Collectors.joining(";"));
    }

    private static long livres(Sessao s) {
        return s.assentos().stream().filter(a -> a.estado() == EstadoAssento.LIVRE).count();
    }

    private String mapa(int sessao) {
        StringBuilder sb = new StringBuilder();
        for (EstadoAssento e : gerenciador.mapa(sessao)) {
            sb.append(e.letra());
        }
        return "MAPA " + sessao + " " + sb;
    }

    private String reservar(int sessao, List<Integer> numeros) {
        ResultadoReserva r = gerenciador.reservar(sessao, numeros);
        return r.sucesso() ? "OK " + r.reserva().id() : "FALHA " + juntar(r.ocupados());
    }

    /** ESPERAR <sessao> [segundos]. Bloqueia a thread desta conexão até sair um assento ou o tempo acabar. */
    private String esperar(String[] partes) {
        if (!esperaPermitida) {
            return "ERRO indisponivel no modo iterativo";
        }
        Duration timeout = partes.length > 2 ? Duration.ofSeconds(longo(partes, 2)) : ESPERA_PADRAO;
        Reserva r = gerenciador.esperar(inteiro(partes, 1), timeout);
        return r == null ? "TIMEOUT" : "OK " + r.id() + " " + r.assentos().get(0);
    }

    /** O cliente recebe as mudanças por UDP no mesmo IP da conexão TCP, na porta que ele informou. */
    private String inscrever(int portaUdp) {
        InetSocketAddress nova = new InetSocketAddress(enderecoCliente, portaUdp); // porta inválida lança aqui
        encerrar(); // uma inscrição por conexão: troca a anterior, se houver
        inscricao = nova;
        notificador.inscrever(inscricao);
        return "INSCRITO";
    }

    /** Fim da conexão: desfaz a inscrição UDP deste cliente. */
    public void encerrar() {
        if (inscricao != null) {
            notificador.desinscrever(inscricao);
            inscricao = null;
        }
    }

    private String auditar(int sessao) {
        Auditoria a = gerenciador.auditar(sessao);
        return "AUDITORIA vendidos=" + a.vendidos() + " duplicados=" + a.duplicados();
    }

    private static String parte(String[] partes, int i) {
        if (i >= partes.length) {
            throw new IllegalArgumentException("faltam argumentos");
        }
        return partes[i];
    }

    private static int inteiro(String[] partes, int i) {
        return Integer.parseInt(parte(partes, i));
    }

    private static long longo(String[] partes, int i) {
        return Long.parseLong(parte(partes, i));
    }

    private static List<Integer> numeros(String[] partes, int i) {
        return Arrays.stream(parte(partes, i).split(",")).map(Integer::valueOf).toList();
    }

    private static String juntar(List<Integer> numeros) {
        return numeros.stream().map(String::valueOf).collect(Collectors.joining(","));
    }
}

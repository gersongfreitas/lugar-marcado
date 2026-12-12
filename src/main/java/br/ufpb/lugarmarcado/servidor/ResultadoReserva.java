package br.ufpb.lugarmarcado.servidor;

import br.ufpb.lugarmarcado.dominio.Reserva;
import java.util.List;

/** Resultado de um pedido de reserva: a reserva criada, ou os assentos que já estavam ocupados. */
public record ResultadoReserva(Reserva reserva, List<Integer> ocupados) {

    public static ResultadoReserva ok(Reserva reserva) {
        return new ResultadoReserva(reserva, List.of());
    }

    public static ResultadoReserva falha(List<Integer> ocupados) {
        return new ResultadoReserva(null, List.copyOf(ocupados));
    }

    public boolean sucesso() {
        return reserva != null;
    }
}

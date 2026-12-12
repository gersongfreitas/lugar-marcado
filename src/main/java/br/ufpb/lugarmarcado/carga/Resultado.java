package br.ufpb.lugarmarcado.carga;

import java.util.List;

/** O que um cliente simulado conseguiu e quanto esperou por cada pedido (em nanossegundos). */
public record Resultado(boolean sucesso, List<Long> latenciasNs) {

    /** Cliente que não respondeu dentro do prazo do robô (ex.: preso num deadlock). */
    public static final Resultado SEM_RESPOSTA = new Resultado(false, List.of());
}

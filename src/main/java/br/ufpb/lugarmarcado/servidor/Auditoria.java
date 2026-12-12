package br.ufpb.lugarmarcado.servidor;

/** Resultado do AUDITAR: assentos vendidos e assentos com mais de um dono (no modo SEGURO, sempre 0). */
public record Auditoria(long vendidos, long duplicados) {}

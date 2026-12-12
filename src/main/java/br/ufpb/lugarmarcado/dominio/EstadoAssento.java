package br.ufpb.lugarmarcado.dominio;

/** Estado de um assento. Uma letra por estado aparece no comando MAPA (L, R, V). */
public enum EstadoAssento {
    LIVRE, RESERVADO, VENDIDO;

    public char letra() {
        return name().charAt(0);
    }
}

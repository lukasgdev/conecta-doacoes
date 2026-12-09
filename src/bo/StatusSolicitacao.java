package bo;

public enum StatusSolicitacao {
    ABERTA("Aguardando aceite"),
    PARCIALMENTE_RESERVADA("Parcialmente reservada"),
    ATENDIDA("Atendida"),
    ENTREGUE("Entregue"),
    CANCELADA("Cancelada");

    private final String descricao;

    StatusSolicitacao(String descricao) {
        this.descricao = descricao;
    }

    public String descricao() {
        return descricao;
    }
}
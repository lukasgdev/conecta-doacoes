package bo;

public final class ExcecaoSolicitacaoConfirmada extends IllegalStateException {
    public ExcecaoSolicitacaoConfirmada() {
        super("A solicitação já foi confirmada.");
    }
}

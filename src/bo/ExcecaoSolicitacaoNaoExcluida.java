package bo;

public final class ExcecaoSolicitacaoNaoExcluida extends IllegalStateException {
    public ExcecaoSolicitacaoNaoExcluida() {
        super("Só é possível excluir uma solicitação sua que ainda esteja aguardando aceite.");
    }
}

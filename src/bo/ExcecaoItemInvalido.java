package bo;

public final class ExcecaoItemInvalido extends IllegalArgumentException {
    public ExcecaoItemInvalido(String mensagem) {
        super(mensagem);
    }
}

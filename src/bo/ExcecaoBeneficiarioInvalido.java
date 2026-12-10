package bo;

public final class ExcecaoBeneficiarioInvalido extends IllegalArgumentException {
    public ExcecaoBeneficiarioInvalido() {
        super("Beneficiário inválido.");
    }
}

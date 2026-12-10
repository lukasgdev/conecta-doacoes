package bo;

public final class Beneficiario extends Conta {
    public Beneficiario(long id, String nomeCompleto, String email, String telefone, String logradouro, String numero,
                        String complemento, String bairro, String cep, String municipio, String estado, String hashSenha) {
        super(id, nomeCompleto, email, telefone, logradouro, numero, complemento, bairro, cep, municipio, estado,
                hashSenha);
    }

    @Override
    public TipoConta tipo() {
        return TipoConta.BENEFICIARIO;
    }

    @Override
    public String areaInicial() {
        return "/area-beneficiario";
    }
}

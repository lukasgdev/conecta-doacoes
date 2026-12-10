package bo;

public final class Doador extends Conta {
    public Doador(long id, String nomeCompleto, String email, String telefone, String logradouro, String numero,
                  String complemento, String bairro, String cep, String municipio, String estado, String hashSenha) {
        super(id, nomeCompleto, email, telefone, logradouro, numero, complemento, bairro, cep, municipio, estado,
                hashSenha);
    }

    @Override
    public TipoConta tipo() {
        return TipoConta.DOADOR;
    }

    @Override
    public String areaInicial() {
        return "/area-doador";
    }
}

package bo;

public abstract class Conta extends Usuario {
    private final long id;
    private final String logradouro;
    private final String numero;
    private final String complemento;
    private final String bairro;
    private final String cep;
    private final String municipio;
    private final String estado;
    private final String hashSenha;

    protected Conta(long id, String nomeCompleto, String email, String telefone, String logradouro, String numero,
                    String complemento, String bairro, String cep, String municipio, String estado, String hashSenha) {
        super(nomeCompleto, email, telefone);
        this.id = id;
        this.logradouro = logradouro;
        this.numero = numero;
        this.complemento = complemento;
        this.bairro = bairro;
        this.cep = cep;
        this.municipio = municipio;
        this.estado = estado;
        this.hashSenha = hashSenha;
    }

    public static Conta criar(long id, TipoConta tipo, String nomeCompleto, String email, String telefone,
                              String logradouro, String numero, String complemento, String bairro, String cep,
                              String municipio, String estado, String hashSenha) {
        if (tipo == TipoConta.DOADOR) {
            return new Doador(id, nomeCompleto, email, telefone, logradouro, numero, complemento, bairro, cep,
                    municipio, estado, hashSenha);
        }
        return new Beneficiario(id, nomeCompleto, email, telefone, logradouro, numero, complemento, bairro, cep,
                municipio, estado, hashSenha);
    }

    public long id() {
        return id;
    }

    public String logradouro() {
        return logradouro;
    }

    public String numero() {
        return numero;
    }

    public String complemento() {
        return complemento;
    }

    public String bairro() {
        return bairro;
    }

    public String cep() {
        return cep;
    }

    public String municipio() {
        return municipio;
    }

    public String estado() {
        return estado;
    }

    public String hashSenha() {
        return hashSenha;
    }
}

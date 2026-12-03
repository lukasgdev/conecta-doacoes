package vo;

public record CadastroContaVO(
        String nomeCompleto,
        String email,
        String senha,
        String telefone,
        String logradouro,
        String numero,
        String complemento,
        String bairro,
        String cep,
        String municipio,
        String estado) {
}
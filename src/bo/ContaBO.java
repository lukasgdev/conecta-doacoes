package bo;

import dao.ContaDAO;
import vo.AcessoVO;
import vo.CadastroContaVO;

import java.io.IOException;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Objects;
import java.util.Optional;
import java.util.Set;

public final class ContaBO {
    private static final Set<String> UFS_VALIDAS = Set.of(
            "AC", "AL", "AP", "AM", "BA", "CE", "DF", "ES", "GO",
            "MA", "MT", "MS", "MG", "PA", "PB", "PR", "PE", "PI",
            "RJ", "RN", "RS", "RO", "RR", "SC", "SP", "SE", "TO"
    );

    private final ContaDAO contas;
    private final ProtecaoSenha protecaoSenha;
    private final String hashSemConta;

    public ContaBO(ContaDAO contas, ProtecaoSenha protecaoSenha) {
        this.contas = contas;
        this.protecaoSenha = protecaoSenha;
        this.hashSemConta = protecaoSenha.gerarHash("conta inexistente");
    }

    public void cadastrar(TipoConta tipo, CadastroContaVO dados) throws IOException {
        String nome = limpar(dados.nomeCompleto());
        String email = normalizarEmail(dados.email());
        String telefone = limpar(dados.telefone());
        String logradouro = limpar(dados.logradouro());
        String numero = limpar(dados.numero());
        String complemento = limpar(dados.complemento());
        String bairro = limpar(dados.bairro());
        String cepDigitos = limpar(dados.cep()).replaceAll("[^0-9]", "");
        String municipio = limpar(dados.municipio());
        String estado = limpar(dados.estado()).toUpperCase(Locale.ROOT);
        String senha = Objects.toString(dados.senha(), "");

        List<String> erros = new ArrayList<>();
        if (nome.isEmpty() || nome.length() > 150) {
            erros.add("Informe o nome completo com até 150 caracteres.");
        }
        if (!emailValido(email)) {
            erros.add("Informe um e-mail válido com até 254 caracteres.");
        }
        String digitosTelefone = telefone.replaceAll("[^0-9]", "");
        if (!telefone.matches("[0-9+() .-]{10,30}") || digitosTelefone.length() < 10 || digitosTelefone.length() > 15) {
            erros.add("Informe um telefone com DDD e de 10 a 15 dígitos.");
        }
        if (logradouro.isEmpty() || logradouro.length() > 200) {
            erros.add("Informe o logradouro com até 200 caracteres.");
        }
        boolean numeroSemNumero = numero.equalsIgnoreCase("S/N") || numero.equalsIgnoreCase("SN");
        if (numero.isEmpty() || numero.length() > 20 || (!numeroSemNumero && !numero.matches("[0-9A-Za-z/-]{1,20}"))) {
            erros.add("Informe o número do endereço (ou S/N) com até 20 caracteres.");
        }
        if (complemento.length() > 120) {
            erros.add("Informe um complemento com até 120 caracteres.");
        }
        if (bairro.isEmpty() || bairro.length() > 120) {
            erros.add("Informe o bairro com até 120 caracteres.");
        }
        if (cepDigitos.length() != 8) {
            erros.add("Informe um CEP válido com 8 dígitos.");
        }
        if (municipio.isEmpty() || municipio.length() > 120) {
            erros.add("Informe o município com até 120 caracteres.");
        }
        if (!UFS_VALIDAS.contains(estado)) {
            erros.add("Informe uma UF válida (ex.: AL, SP, RJ).");
        }
        if (senha.isBlank() || senha.length() < 8 || senha.length() > 128) {
            erros.add("Escolha uma senha de 8 a 128 caracteres.");
        }
        if (!erros.isEmpty()) {
            throw new ExcecaoCadastroInvalido(erros);
        }

        String numeroNormalizado = numeroSemNumero ? "S/N" : numero;
        String cepFormatado = cepDigitos.substring(0, 5) + "-" + cepDigitos.substring(5);

        Conta conta = new Conta(
                tipo,
                nome,
                email,
                telefone,
                logradouro,
                numeroNormalizado,
                complemento,
                bairro,
                cepFormatado,
                municipio,
                estado,
                protecaoSenha.gerarHash(senha)
        );

        if (!contas.inserir(conta)) {
            throw new ExcecaoEmailJaCadastrado();
        }
    }

    public Optional<Conta> autenticar(AcessoVO dados) throws IOException {
        Optional<Conta> encontrada = Optional.empty();
        for (TipoConta tipo : TipoConta.values()) {
            Optional<Conta> candidata = autenticar(tipo, dados);
            if (candidata.isPresent()) {
                if (encontrada.isPresent()) return Optional.empty();
                encontrada = candidata;
            }
        }
        return encontrada;
    }

    public Optional<Conta> autenticar(TipoConta tipo, AcessoVO dados) throws IOException {
        String email = normalizarEmail(dados.email());
        String senha = Objects.toString(dados.senha(), "");
        if (!emailValido(email) || senha.isEmpty() || senha.length() > 128) {
            return Optional.empty();
        }

        Optional<Conta> conta = contas.buscarPorEmail(tipo, email);
        String hash = conta.map(Conta::hashSenha).orElse(hashSemConta);
        return protecaoSenha.conferir(senha, hash) ? conta : Optional.empty();
    }

    private String limpar(String valor) {
        return Objects.toString(valor, "").strip();
    }

    private String normalizarEmail(String email) {
        return limpar(email).toLowerCase(Locale.ROOT);
    }

    private boolean emailValido(String email) {
        return email.length() <= 254 && email.matches("[^\\s@]+@[^\\s@.]+(?:\\.[^\\s@.]+)+");
    }
}
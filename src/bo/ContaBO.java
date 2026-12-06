package bo;

import dao.ContaDAO;
import vo.AcessoVO;
import vo.CadastroContaVO;
import vo.PerfilWhatsAppVO;

import java.io.IOException;
import java.text.Normalizer;
import java.time.Instant;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import java.util.stream.Stream;

public final class ContaBO {
    private static final Set<String> UFS_VALIDAS = Set.of(
            "AC", "AL", "AP", "AM", "BA", "CE", "DF", "ES", "GO",
            "MA", "MT", "MS", "MG", "PA", "PB", "PR", "PE", "PI",
            "RJ", "RN", "RS", "RO", "RR", "SC", "SP", "SE", "TO"
    );

    private final ContaDAO contas;
    private final ProtecaoSenha protecaoSenha;
    private final String hashSemConta;
    private final Map<String, List<String>> localidades;
    private final Map<String, CodigoVinculo> codigosVinculo = new HashMap<>();

    private record CodigoVinculo(long contaId, Instant expiraEm) {}

    public ContaBO(ContaDAO contas, ProtecaoSenha protecaoSenha, Map<String, List<String>> localidades) {
        this.contas = contas;
        this.protecaoSenha = protecaoSenha;
        this.localidades = Map.copyOf(localidades);
        this.hashSemConta = protecaoSenha.gerarHash("conta inexistente");
    }

    public void cadastrar(TipoConta tipo, CadastroContaVO dados) throws IOException {
        if (!contas.inserir(prepararConta(tipo, dados, true))) {
            throw new ExcecaoEmailJaCadastrado();
        }
    }

    public boolean conversaCadastrada(String conversa) throws IOException {
        return contas.conversaCadastrada(conversa);
    }

    public Optional<PerfilWhatsAppVO> perfilWhatsApp(String conversa) throws IOException {
        return contas.buscarPelaConversa(conversa);
    }

    public synchronized String gerarCodigoVinculo(long contaId) {
        Instant agora = Instant.now();
        codigosVinculo.values().removeIf(codigo -> codigo.contaId() == contaId || !codigo.expiraEm().isAfter(agora));
        String codigo = UUID.randomUUID().toString();
        codigosVinculo.put(codigo, new CodigoVinculo(contaId, agora.plusSeconds(600)));
        return codigo;
    }

    public synchronized boolean vincularWhatsApp(String conversa, String codigo) throws IOException {
        CodigoVinculo vinculo = codigosVinculo.get(codigo);
        if (vinculo == null || !vinculo.expiraEm().isAfter(Instant.now())) {
            codigosVinculo.remove(codigo);
            return false;
        }
        if (!contas.vincularBeneficiario(vinculo.contaId(), conversa)) return false;
        codigosVinculo.remove(codigo);
        return true;
    }

    public synchronized boolean atualizarPerfilWhatsApp(String conversa, Map<String, String> campos) throws IOException {
        Optional<PerfilWhatsAppVO> perfil = perfilWhatsApp(conversa);
        if (perfil.isEmpty()) return false;
        Conta atual = perfil.get().conta();
        if (campos.containsKey("email") && !emailValido(normalizarEmail(campos.get("email")))) {
            throw new ExcecaoCadastroInvalido(List.of("Informe um e-mail válido com até 254 caracteres."));
        }
        CadastroContaVO dados = new CadastroContaVO(
                campos.getOrDefault("nome", atual.nomeCompleto()), campos.getOrDefault("email", atual.email()),
                null, atual.telefone(), campos.getOrDefault("logradouro", atual.logradouro()),
                campos.getOrDefault("numero", atual.numero()), campos.getOrDefault("complemento", atual.complemento()),
                campos.getOrDefault("bairro", atual.bairro()), campos.getOrDefault("cep", atual.cep()),
                campos.getOrDefault("municipio", atual.municipio()), campos.getOrDefault("estado", atual.estado()));
        Conta validada = prepararConta(atual.id(), TipoConta.BENEFICIARIO, dados, false);
        boolean avisos = campos.containsKey("receberAvisos") ? "true".equals(campos.get("receberAvisos"))
                : perfil.get().receberAvisos();
        if (!contas.atualizarPerfilWhatsApp(conversa, validada, avisos)) throw new ExcecaoEmailJaCadastrado();
        return true;
    }

    public void cadastrarPeloWhatsApp(String conversa, CadastroContaVO dados, boolean receberAvisos) throws IOException {
        if (contas.conversaCadastrada(conversa)) {
            return;
        }
        Conta conta = prepararConta(TipoConta.BENEFICIARIO, dados, false);
        if (!contas.inserirPeloWhatsApp(conta, conversa, receberAvisos)) {
            throw new ExcecaoEmailJaCadastrado();
        }
    }

    public boolean validarCampoWhatsApp(String campo, String valor, String uf, String municipio) throws IOException {
        String estado = limpar("estado".equals(campo) ? valor : uf).toUpperCase(Locale.ROOT);
        String entrada = "email".equals(campo) ? normalizarEmail(valor) : limpar(valor);
        String erro = erroCampo(campo, entrada, estado, false);
        if (erro != null) throw new ExcecaoCadastroInvalido(List.of(erro));
        if ("email".equals(campo) && !entrada.isEmpty() && contas.existeEmail(entrada)) {
            throw new ExcecaoEmailJaCadastrado();
        }
        return "estado".equals(campo) && !limpar(municipio).isEmpty()
                && municipioOficial(estado, municipio).isEmpty();
    }

    private Conta prepararConta(TipoConta tipo, CadastroContaVO dados, boolean comSenha) {
        return prepararConta(0, tipo, dados, comSenha);
    }

    private Conta prepararConta(long id, TipoConta tipo, CadastroContaVO dados, boolean comSenha) {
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

        List<String> erros = new ArrayList<>(Stream.of(
                erroCampo("nome", nome, estado, comSenha),
                erroCampo("email", email, estado, comSenha),
                erroCampo("telefone", telefone, estado, comSenha),
                erroCampo("logradouro", logradouro, estado, comSenha),
                erroCampo("numero", numero, estado, comSenha),
                erroCampo("complemento", complemento, estado, comSenha),
                erroCampo("bairro", bairro, estado, comSenha),
                erroCampo("cep", limpar(dados.cep()), estado, comSenha),
                erroCampo("estado", estado, estado, comSenha),
                UFS_VALIDAS.contains(estado) ? erroCampo("municipio", municipio, estado, comSenha) : null
        ).filter(Objects::nonNull).toList());
        if (comSenha && (senha.isBlank() || senha.length() < 8 || senha.length() > 128)) {
            erros.add("Escolha uma senha de 8 a 128 caracteres.");
        }
        if (!erros.isEmpty()) {
            throw new ExcecaoCadastroInvalido(erros);
        }

        String numeroNormalizado = numero.equalsIgnoreCase("SN") || numero.equalsIgnoreCase("S/N") ? "S/N" : numero;
        String cepFormatado = cepDigitos.substring(0, 5) + "-" + cepDigitos.substring(5);

        return new Conta(
                id,
                tipo,
                nome,
                email,
                telefone,
                logradouro,
                numeroNormalizado,
                complemento,
                bairro,
                cepFormatado,
                municipioOficial(estado, municipio).orElseThrow(),
                estado,
                comSenha ? protecaoSenha.gerarHash(senha) : ""
        );
    }

    private String erroCampo(String campo, String valor, String estado, boolean emailObrigatorio) {
        return switch (campo) {
            case "nome" -> valor.isEmpty() || valor.length() > 150
                    ? "Informe o nome completo com até 150 caracteres." : null;
            case "email" -> (emailObrigatorio || !valor.isEmpty()) && !emailValido(valor)
                    ? "Informe um e-mail válido com até 254 caracteres." : null;
            case "telefone" -> {
                int digitos = valor.replaceAll("[^0-9]", "").length();
                yield !valor.matches("[0-9+() .-]{10,30}") || digitos < 10 || digitos > 15
                        ? "Informe um telefone com DDD e de 10 a 15 dígitos." : null;
            }
            case "logradouro" -> valor.isEmpty() || valor.length() > 200
                    ? "Informe o logradouro com até 200 caracteres." : null;
            case "numero" -> !valor.matches("[0-9A-Za-z/-]{1,20}")
                    ? "Informe o número do endereço (ou S/N) com até 20 caracteres." : null;
            case "complemento" -> valor.length() > 120 ? "Informe um complemento com até 120 caracteres." : null;
            case "bairro" -> valor.isEmpty() || valor.length() > 120
                    ? "Informe o bairro com até 120 caracteres." : null;
            case "cep" -> !valor.matches("[0-9]{5}-?[0-9]{3}")
                    ? "Informe um CEP com 8 dígitos, como 57000-000." : null;
            case "estado" -> !UFS_VALIDAS.contains(estado) ? "Informe uma UF válida (ex.: AL, SP, RJ)." : null;
            case "municipio" -> municipioOficial(estado, valor).isEmpty()
                    ? "Informe um município correspondente à UF." : null;
            case "receberAvisos" -> !valor.equals("true") && !valor.equals("false") ? "Responda Sim ou Não." : null;
            default -> throw new IllegalArgumentException("Campo de cadastro inválido.");
        };
    }

    private Optional<String> municipioOficial(String estado, String municipio) {
        String normalizado = semAcentos(limpar(municipio));
        List<String> nomes = localidades.getOrDefault(estado, List.of());
        if (nomes.contains(municipio)) return Optional.of(municipio);
        return nomes.stream().filter(nome -> semAcentos(nome).equals(normalizado)).findFirst();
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
        Optional<Conta> comSenha = conta.filter(candidata -> !candidata.hashSenha().isEmpty());
        String hash = comSenha.map(Conta::hashSenha).orElse(hashSemConta);
        return protecaoSenha.conferir(senha, hash) ? comSenha : Optional.empty();
    }

    private String semAcentos(String valor) {
        return Normalizer.normalize(valor, Normalizer.Form.NFD)
                .replaceAll("\\p{M}+", "").toLowerCase(Locale.ROOT);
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

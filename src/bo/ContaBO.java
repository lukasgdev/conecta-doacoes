package bo;

import dao.ContaDAO;
import vo.AcessoVO;
import vo.CadastroContaVO;
import vo.PerfilWhatsAppVO;
import vo.ResultadoVinculoWhatsApp;

import java.io.IOException;
import java.net.URI;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.security.SecureRandom;
import java.text.Normalizer;
import java.time.Clock;
import java.time.Instant;
import java.util.ArrayList;
import java.util.Base64;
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
    private static final long DURACAO_LINK_WHATSAPP = 300;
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
    private final Map<String, AcessoWhatsApp> acessosWhatsApp = new HashMap<>();
    private final SecureRandom aleatorio = new SecureRandom();
    private final Clock relogio;

    private record CodigoVinculo(long contaId, Instant expiraEm) {}

    private record AcessoWhatsApp(long contaId, String conversa, URI origem, Instant expiraEm) {}

    public ContaBO(ContaDAO contas, ProtecaoSenha protecaoSenha, Map<String, List<String>> localidades) {
        this(contas, protecaoSenha, localidades, Clock.systemUTC());
    }

    public ContaBO(ContaDAO contas, ProtecaoSenha protecaoSenha, Map<String, List<String>> localidades, Clock relogio) {
        this.contas = contas;
        this.protecaoSenha = protecaoSenha;
        this.localidades = Map.copyOf(localidades);
        this.hashSemConta = protecaoSenha.gerarHash("conta inexistente");
        this.relogio = relogio;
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

    public ResultadoVinculoWhatsApp consultarOuVincularWhatsApp(String conversa, String remetente, String varianteConfirmada)
            throws IOException {
        if (contas.conversaCadastrada(conversa)) return ResultadoVinculoWhatsApp.CADASTRADA;
        String identificador = conversa.endsWith("@c.us") ? conversa : remetente;
        String telefone = telefoneDoWhatsApp(identificador);
        if (telefone.isEmpty()) return ResultadoVinculoWhatsApp.SEM_TELEFONE;
        String variante = telefoneDoWhatsApp(varianteConfirmada);
        if (variante.isEmpty() || !variante.equals(Telefone.varianteBrasileira(telefone))) variante = telefone;
        return contas.vincularBeneficiarioPorTelefone(conversa, telefone, variante);
    }

    private static String telefoneDoWhatsApp(String identificador) {
        if (identificador == null || !identificador.matches("[1-9][0-9]{9,14}@c\\.us")) return "";
        return Telefone.normalizar("+" + identificador.substring(0, identificador.indexOf('@')));
    }

    public synchronized Optional<URI> gerarAcessoWhatsApp(PerfilWhatsAppVO perfil, String conversa, String endereco) {
        URI origem = origemHttps(endereco);
        if (origem == null) return Optional.empty();

        long contaId = perfil.conta().id();
        Instant agora = relogio.instant();
        acessosWhatsApp.values().removeIf(acesso -> acesso.contaId() == contaId || !acesso.expiraEm().isAfter(agora));
        byte[] bytes = new byte[32];
        aleatorio.nextBytes(bytes);
        String codigo = Base64.getUrlEncoder().withoutPadding().encodeToString(bytes);
        acessosWhatsApp.put(hashAcesso(codigo),
                new AcessoWhatsApp(contaId, conversa, origem, agora.plusSeconds(DURACAO_LINK_WHATSAPP)));
        return Optional.of(origem.resolve("/acesso-whatsapp#" + codigo));
    }

    public synchronized Optional<Conta> consumirAcessoWhatsApp(String codigo, String origem) throws IOException {
        if (codigo == null || !codigo.matches("[A-Za-z0-9_-]{43}")) return Optional.empty();

        String hash = hashAcesso(codigo);
        AcessoWhatsApp acesso = acessosWhatsApp.get(hash);
        if (acesso == null) return Optional.empty();
        if (!acesso.expiraEm().isAfter(relogio.instant())) {
            acessosWhatsApp.remove(hash);
            return Optional.empty();
        }
        if (!acesso.origem().toString().equals(origem)) return Optional.empty();

        Optional<Conta> conta = perfilWhatsApp(acesso.conversa()).map(PerfilWhatsAppVO::conta)
                .filter(candidata -> candidata.id() == acesso.contaId());
        acessosWhatsApp.remove(hash);
        return conta;
    }

    private static URI origemHttps(String endereco) {
        if (endereco == null || endereco.isBlank()) return null;
        try {
            URI url = URI.create(endereco);
            String host = url.getHost();
            if (!"https".equalsIgnoreCase(url.getScheme()) || host == null || url.getUserInfo() != null ||
                    url.getRawQuery() != null || url.getRawFragment() != null ||
                    (!url.getPath().isEmpty() && !"/".equals(url.getPath())) ||
                    url.getPort() == 0 || url.getPort() > 65535) return null;
            host = host.toLowerCase(Locale.ROOT);
            if ("localhost".equals(host) || host.startsWith("127.") || "[::1]".equals(host)) return null;
            int porta = url.getPort();
            return URI.create("https://" + host + (porta == -1 || porta == 443 ? "" : ":" + porta));
        } catch (IllegalArgumentException erro) {
            return null;
        }
    }

    private static String hashAcesso(String codigo) {
        try {
            byte[] hash = MessageDigest.getInstance("SHA-256").digest(codigo.getBytes(StandardCharsets.US_ASCII));
            return Base64.getEncoder().encodeToString(hash);
        } catch (NoSuchAlgorithmException erro) {
            throw new IllegalStateException("SHA-256 indisponível.", erro);
        }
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
        Boolean avisos = null;
        if (campos.containsKey("receberAvisos")) {
            validarCampoWhatsApp("receberAvisos", campos.get("receberAvisos"), null, null);
            avisos = Boolean.valueOf(campos.get("receberAvisos"));
            if (avisos && !contas.podeAtivarAvisosPeloWhatsApp(atual.id())) {
                throw new ExcecaoCadastroInvalido(List.of("Confirme o novo número para receber avisos pelo site."));
            }
        }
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
        String telefone = Telefone.normalizar(dados.telefone());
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
                id == 0 ? erroCampo("telefone", telefone, estado, comSenha) : null,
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

        return Conta.criar(
                id,
                tipo,
                nome,
                email,
                telefone.isEmpty() ? limpar(dados.telefone()) : telefone,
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
            case "telefone" -> Telefone.normalizar(valor).isEmpty()
                    ? "Informe um telefone com DDD ou no formato internacional, começando com +." : null;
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
            default -> throw new ExcecaoCadastroInvalido(List.of("Campo de cadastro inválido."));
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

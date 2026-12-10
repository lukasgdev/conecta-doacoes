package bo;

import dao.AvisoWhatsAppDAO;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.SecureRandom;
import java.time.Clock;
import java.util.HashMap;
import java.util.Locale;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import java.util.stream.Collectors;
import javax.crypto.Mac;
import javax.crypto.spec.SecretKeySpec;

public final class AvisoWhatsAppBO {
    public enum EstadoCodigo { SEM_CODIGO, PENDENTE, EM_ENVIO, ENVIADO, INDISPONIVEL, FALHOU, INCERTO }
    public enum ResultadoEnvio { ENVIADO, DESCONECTADO, INVALIDO, CANCELADO, INCERTO }
    public enum TipoEnvio { CODIGO, ACEITE, DECISAO }

    public record Preferencia(String telefone, boolean ativa, boolean conectado, EstadoCodigo codigo) {}
    public record Envio(String chave, TipoEnvio tipo, String destino, String texto) {}

    private static final long VALIDADE = 600;
    private static final long VALIDADE_CONEXAO = 15;
    private final AvisoWhatsAppDAO dao;
    private final Clock relogio;
    private final SecureRandom aleatorio = new SecureRandom();
    private final SecretKeySpec segredo;
    private final Map<Long, Codigo> codigos = new HashMap<>();
    private long ultimoContato;

    public AvisoWhatsAppBO(AvisoWhatsAppDAO dao) {
        this(dao, Clock.systemUTC());
    }

    public AvisoWhatsAppBO(AvisoWhatsAppDAO dao, Clock relogio) {
        this.dao = dao;
        this.relogio = relogio;
        byte[] chave = new byte[32];
        aleatorio.nextBytes(chave);
        segredo = new SecretKeySpec(chave, "HmacSHA256");
    }

    public synchronized Preferencia consultar(long conta) throws IOException {
        var preferencia = dao.consultar(conta);
        var codigo = codigoAtual(conta, preferencia.telefone());
        return new Preferencia(preferencia.telefone(), preferencia.ativa(), conectado(),
                codigo == null ? EstadoCodigo.SEM_CODIGO : codigo.estado);
    }

    public synchronized void solicitarCodigo(long conta) throws IOException, ExcecaoAvisoWhatsApp {
        var preferencia = dao.consultar(conta);
        if (preferencia.ativa()) return;
        String telefone = preferencia.telefone();
        if (!telefone.matches("\\+[1-9][0-9]{9,14}")) {
            throw new ExcecaoAvisoWhatsApp("Confira o número de telefone cadastrado.");
        }
        if (!conectado()) throw new ExcecaoAvisoWhatsApp("WhatsApp desconectado. Tente novamente quando o bot estiver conectado.");
        long agora = agora();
        if (!dao.permitirCodigo(conta, telefone, agora)) {
            throw new ExcecaoAvisoWhatsApp("Aguarde um minuto entre envios. O limite é de cinco códigos em 24 horas por conta e telefone.");
        }
        codigos.values().removeIf(codigo -> codigo.expira <= agora);
        String numero = String.format(Locale.ROOT, "%06d", aleatorio.nextInt(1_000_000));
        String chave = UUID.randomUUID().toString();
        codigos.put(conta, new Codigo(chave, telefone, numero, resumo(chave, numero), agora + VALIDADE));
    }

    public synchronized void confirmar(long conta, String resposta) throws IOException, ExcecaoAvisoWhatsApp {
        var preferencia = dao.consultar(conta);
        var codigo = codigoAtual(conta, preferencia.telefone());
        if (codigo == null || codigo.estado == EstadoCodigo.PENDENTE
                || codigo.estado == EstadoCodigo.INDISPONIVEL || codigo.estado == EstadoCodigo.FALHOU) {
            throw new ExcecaoAvisoWhatsApp("Peça um novo código para confirmar o número.");
        }
        if (!resposta.matches("[0-9]{6}") || !MessageDigest.isEqual(codigo.resumo, resumo(codigo.chave, resposta))) {
            if (--codigo.tentativas == 0) {
                codigos.remove(conta);
                throw new ExcecaoAvisoWhatsApp("Limite de tentativas atingido. Peça um novo código.");
            }
            throw new ExcecaoAvisoWhatsApp("Código incorreto. Confira a mensagem recebida.");
        }
        if (!dao.ativar(conta, codigo.telefone, destino(codigo.telefone))) {
            throw new ExcecaoAvisoWhatsApp("O número cadastrado mudou. Peça um novo código.");
        }
        codigos.remove(conta);
    }

    public synchronized void desativar(long conta) throws IOException {
        dao.desativar(conta);
        codigos.remove(conta);
    }

    public Optional<Envio> proximo() throws IOException {
        synchronized (this) {
            ultimoContato = agora();
            codigos.values().removeIf(codigo -> codigo.expira <= ultimoContato);
            for (var entrada : codigos.entrySet()) {
                Codigo codigo = entrada.getValue();
                if (codigo.estado != EstadoCodigo.PENDENTE) continue;
                if (!dao.consultar(entrada.getKey()).telefone().equals(codigo.telefone)) {
                    codigo.estado = EstadoCodigo.FALHOU;
                    codigo.numero = null;
                    continue;
                }
                codigo.estado = EstadoCodigo.EM_ENVIO;
                String texto = "ConectaDoações. Seu código para ativar os avisos é " + codigo.numero
                        + ". Ele vale por 10 minutos. Digite o código no site e não o compartilhe.";
                codigo.numero = null;
                return Optional.of(new Envio(codigo.chave, TipoEnvio.CODIGO, destino(codigo.telefone), texto));
            }
        }
        String chave = UUID.randomUUID().toString();
        Optional<Envio> aceite = dao.reservar(chave, agora()).map(aviso -> {
            String itens = aviso.itens().stream().map(item -> "- " + item.material() + ": " + item.quantidade() + " un.")
                    .collect(Collectors.joining("\n"));
            String situacao = aviso.completo() ? "Todos os materiais do pedido já estão reservados."
                    : "Ainda faltam materiais para completar o pedido.";
            String texto = "Olá! Um doador reservou materiais da sua solicitação #" + aviso.pedido() + ":\n"
                    + itens + "\n" + situacao + " Você pode acompanhar o pedido no site do ConectaDoações.";
            return new Envio(chave, TipoEnvio.ACEITE, aviso.destino(), texto);
        });
        if (aceite.isPresent()) return aceite;
        return dao.reservarDecisao(chave, agora()).map(aviso -> new Envio(chave, TipoEnvio.DECISAO, aviso.destino(),
                textoDecisao(aviso)));
    }

    private static String textoDecisao(AvisoWhatsAppDAO.AvisoDecisao aviso) {
        String itens = aviso.itens().stream().map(item -> "- " + item.material() + ": " + item.quantidade() + " un.")
                .collect(Collectors.joining("\n"));
        String doacao = "doação #" + aviso.aceite() + " da sua solicitação #" + aviso.pedido();
        String cabecalho = switch (aviso.evento()) {
            case "DOADOR_ENTREGOU" -> "Olá! " + aviso.doador() + " confirmou a entrega da " + doacao + ":";
            case "DOADOR_CANCELOU" -> "Olá! " + aviso.doador() + " pediu o cancelamento da " + doacao + ":";
            case "ENTREGUE" -> "Entrega concluída! Você e " + aviso.doador() + " confirmaram a entrega da " + doacao + ":";
            default -> "Doação cancelada. Você e " + aviso.doador() + " confirmaram o cancelamento da " + doacao + ":";
        };
        String rodape = switch (aviso.evento()) {
            case "DOADOR_ENTREGOU" -> "Se você recebeu os materiais, confirme o recebimento em Minhas solicitações no site.";
            case "DOADOR_CANCELOU" -> "Se concordar, confirme o cancelamento em Minhas solicitações no site.";
            case "ENTREGUE" -> "Obrigado por usar o ConectaDoações!";
            default -> "Os materiais voltaram a ficar disponíveis no seu pedido para outros doadores.";
        };
        return cabecalho + "\n" + itens + "\n" + rodape;
    }

    public synchronized boolean podeEnviar(String chave, TipoEnvio tipo) throws IOException {
        if (tipo == TipoEnvio.ACEITE) return dao.podeEnviar(chave);
        if (tipo == TipoEnvio.DECISAO) return dao.podeEnviarDecisao(chave);
        for (var entrada : codigos.entrySet()) {
            Codigo codigo = entrada.getValue();
            if (codigo.chave.equals(chave) && codigo.estado == EstadoCodigo.EM_ENVIO && codigo.expira > agora()) {
                return dao.consultar(entrada.getKey()).telefone().equals(codigo.telefone);
            }
        }
        return false;
    }

    public synchronized void concluir(String chave, TipoEnvio tipo, ResultadoEnvio resultado) throws IOException {
        if (resultado == ResultadoEnvio.DESCONECTADO) ultimoContato = 0;
        if (tipo == TipoEnvio.CODIGO) {
            for (Codigo codigo : codigos.values()) {
                if (codigo.chave.equals(chave) && codigo.estado == EstadoCodigo.EM_ENVIO) {
                    codigo.estado = switch (resultado) {
                        case ENVIADO -> EstadoCodigo.ENVIADO;
                        case DESCONECTADO, INVALIDO -> EstadoCodigo.INDISPONIVEL;
                        case CANCELADO -> EstadoCodigo.FALHOU;
                        case INCERTO -> EstadoCodigo.INCERTO;
                    };
                    return;
                }
            }
        } else {
            String estado = switch (resultado) {
                case ENVIADO -> "ENVIADO";
                case DESCONECTADO -> "PENDENTE";
                case INVALIDO, CANCELADO -> "CANCELADO";
                case INCERTO -> "INCERTO";
            };
            if (tipo == TipoEnvio.ACEITE) dao.concluir(chave, estado);
            else dao.concluirDecisao(chave, estado);
        }
    }

    private Codigo codigoAtual(long conta, String telefone) {
        Codigo codigo = codigos.get(conta);
        if (codigo == null) return null;
        if (codigo.expira > agora() && codigo.telefone.equals(telefone)) return codigo;
        codigos.remove(conta);
        return null;
    }

    private boolean conectado() {
        return ultimoContato != 0 && agora() - ultimoContato < VALIDADE_CONEXAO;
    }

    private long agora() {
        return relogio.instant().getEpochSecond();
    }

    private static String destino(String telefone) {
        return telefone.substring(1) + "@c.us";
    }

    private byte[] resumo(String chave, String codigo) {
        try {
            Mac mac = Mac.getInstance(segredo.getAlgorithm());
            mac.init(segredo);
            return mac.doFinal((chave + ":" + codigo).getBytes(StandardCharsets.US_ASCII));
        } catch (java.security.GeneralSecurityException erro) {
            throw new IllegalStateException("Não foi possível gerar o código de confirmação.", erro);
        }
    }

    private static final class Codigo {
        private final String chave;
        private final String telefone;
        private final byte[] resumo;
        private final long expira;
        private String numero;
        private EstadoCodigo estado = EstadoCodigo.PENDENTE;
        private int tentativas = 5;

        private Codigo(String chave, String telefone, String numero, byte[] resumo, long expira) {
            this.chave = chave;
            this.telefone = telefone;
            this.numero = numero;
            this.resumo = resumo;
            this.expira = expira;
        }
    }
}

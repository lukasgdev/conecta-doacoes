package view;

import java.io.IOException;
import java.net.URI;
import java.net.UnknownHostException;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.net.http.HttpTimeoutException;
import java.nio.channels.UnresolvedAddressException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Duration;
import java.util.Locale;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.CompletionStage;
import java.util.concurrent.ExecutionException;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.TimeoutException;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.function.BooleanSupplier;
import java.util.function.Function;
import java.util.regex.Pattern;
import javax.net.ssl.SSLException;

final class TunelSite implements AutoCloseable {
    private static final Pattern URL_PUBLICA = Pattern.compile("https://[a-z0-9-]+\\.trycloudflare\\.com(?=\\s|$)");
    private static final Duration PRAZO_PUBLICACAO = Duration.ofMinutes(4);
    private static final Duration PRAZO_ANUNCIO = Duration.ofSeconds(45);
    private static final long INTERVALO_SONDAGEM_MS = 2_000;
    private static final long INTERVALO_ACOMPANHAMENTO_MS = 10_000;
    private final CompletableFuture<Boolean> pronto = new CompletableFuture<>();
    private final Thread verificacao;
    private volatile Process processo;
    private volatile String endereco = "";
    private volatile boolean fechado;

    static TunelSite iniciar(int porta) throws IOException {
        Process processo = iniciarCloudflared(porta, "auto");
        return new TunelSite(processo, () -> iniciarCloudflared(porta, "http2"),
                sondagemHttps(), PRAZO_PUBLICACAO);
    }

    static TunelSite verificarConfigurado(URI url) {
        return new TunelSite(url.toString(), sondagemHttps(), PRAZO_PUBLICACAO);
    }

    private static Function<String, Sondagem> sondagemHttps() {
        HttpClient http = HttpClient.newBuilder().connectTimeout(Duration.ofSeconds(3)).build();
        return url -> sondarSite(http, url);
    }

    private static Process iniciarCloudflared(int porta, String protocolo) throws IOException {
        Path configuracao = Files.createTempFile("conecta-cloudflared-", ".yml");
        configuracao.toFile().deleteOnExit();
        try {
            Files.writeString(configuracao, "{}\n");
            Process processo = new ProcessBuilder("cloudflared", "tunnel", "--config", configuracao.toString(),
                    "--url", "http://127.0.0.1:" + porta, "--http-host-header", "localhost:" + porta,
                    "--protocol", protocolo, "--no-autoupdate").redirectErrorStream(true).start();
            processo.onExit().thenRun(() -> excluirConfiguracao(configuracao));
            return processo;
        } catch (IOException erro) {
            excluirConfiguracao(configuracao);
            throw erro;
        }
    }

    TunelSite(Process processo, InicioDeProcesso iniciarHttp2, Function<String, Sondagem> verificarSite,
              Duration prazo) {
        this.processo = processo;
        verificacao = tarefaEmSegundoPlano("verificar-site-publico",
                () -> verificarTunel(verificarSite, iniciarHttp2, prazo));
        verificacao.start();
    }

    TunelSite(String url, Function<String, Sondagem> verificarSite, Duration prazo) {
        verificacao = tarefaEmSegundoPlano("verificar-endereco-configurado", () -> {
            try {
                Falha falha = verificarEndereco(null, url, verificarSite, System.nanoTime() + prazo.toNanos(),
                        () -> false);
                if (falha != null) informarFalha(falha.motivo());
            } catch (InterruptedException erro) {
                Thread.currentThread().interrupt();
            } finally {
                close();
            }
        });
        verificacao.start();
    }

    CompletionStage<Boolean> pronto() {
        return pronto.minimalCompletionStage();
    }

    private void verificarTunel(Function<String, Sondagem> verificarSite, InicioDeProcesso iniciarHttp2,
                                Duration prazo) {
        long limite = System.nanoTime() + prazo.toNanos();
        try {
            Falha falha = verificarTentativa(processo, verificarSite, limite, iniciarHttp2 != null);
            if (falha != null && falha.tentarHttp2() && iniciarHttp2 != null && !fechado) {
                if (encerrarProcesso(processo) && System.nanoTime() < limite) {
                    Process alternativa = trocarPorHttp2(iniciarHttp2);
                    if (alternativa == null) return;
                    falha = verificarTentativa(alternativa, verificarSite, limite, false);
                }
            }
            if (falha == null) return;
            informarFalha(falha.motivo());
        } catch (IOException erro) {
            informarFalha("não foi possível iniciar a tentativa por HTTP/2 (" + erro.getMessage() + ")");
        } catch (InterruptedException erro) {
            Thread.currentThread().interrupt();
        } finally {
            close();
        }
    }

    private synchronized Process trocarPorHttp2(InicioDeProcesso iniciarHttp2) throws IOException {
        if (fechado) return null;
        System.out.println("A conexão QUIC do túnel falhou. Tentando uma vez por HTTP/2.");
        processo = iniciarHttp2.iniciar();
        return processo;
    }

    private Falha verificarTentativa(Process tentativa, Function<String, Sondagem> verificarSite, long limite,
                                     boolean permiteHttp2) throws InterruptedException {
        CompletableFuture<String> descoberta = new CompletableFuture<>();
        AtomicBoolean falhaQuic = new AtomicBoolean();
        AtomicBoolean conectado = new AtomicBoolean();
        BooleanSupplier tentarHttp2 = () -> permiteHttp2 && falhaQuic.get() && !conectado.get();
        tarefaEmSegundoPlano("ler-endereco-do-tunel", () -> lerEndereco(tentativa, descoberta, falhaQuic, conectado))
                .start();

        try {
            long espera = Math.min(PRAZO_ANUNCIO.toNanos(), limite - System.nanoTime());
            String url = descoberta.get(Math.max(0, espera), TimeUnit.NANOSECONDS);
            return verificarEndereco(tentativa, url, verificarSite, limite, tentarHttp2);
        } catch (TimeoutException erro) {
            return new Falha("o cloudflared não informou um endereço a tempo", tentarHttp2.getAsBoolean());
        } catch (ExecutionException erro) {
            return new Falha(erro.getCause().getMessage(), tentarHttp2.getAsBoolean());
        }
    }

    private Falha verificarEndereco(Process tentativa, String url, Function<String, Sondagem> verificarSite,
                                    long limite, BooleanSupplier tentarHttp2) throws InterruptedException {
        String motivo = "a verificação HTTPS não foi concluída";
        while (ativo(tentativa) && System.nanoTime() < limite) {
            Sondagem sondagem = verificarSite.apply(url);
            if (sondagem.falha() == null) {
                if (System.nanoTime() < limite && publicarEndereco(tentativa, url)) {
                    pronto.complete(true);
                    acompanharEndereco(tentativa, url, verificarSite);
                    return null;
                }
                break;
            }
            motivo = sondagem.falha();
            if (sondagem.falhaTls()) return new Falha(motivo, false);
            if (tentarHttp2.getAsBoolean()) return new Falha(motivo, true);
            long espera = Math.min(INTERVALO_SONDAGEM_MS, TimeUnit.NANOSECONDS.toMillis(limite - System.nanoTime()));
            if (espera > 0) Thread.sleep(espera);
        }
        if (tentativa != null && !tentativa.isAlive()) {
            motivo += " (cloudflared encerrou com código " + tentativa.exitValue() + ")";
        }
        return new Falha(motivo, tentarHttp2.getAsBoolean());
    }

    private synchronized boolean publicarEndereco(Process tentativa, String url) {
        if (!ativo(tentativa)) return false;
        endereco = url;
        System.out.println("Site público para computador e celular: " + url);
        if (tentativa != null) tentativa.onExit().thenRun(this::avisarEncerramento);
        return true;
    }

    private void acompanharEndereco(Process tentativa, String url, Function<String, Sondagem> verificarSite)
            throws InterruptedException {
        while (ativo(tentativa)) {
            Thread.sleep(INTERVALO_ACOMPANHAMENTO_MS);
            if (!ativo(tentativa)) return;
            boolean disponivel = verificarSite.apply(url).falha() == null;
            synchronized (this) {
                if (!ativo(tentativa)) return;
                if (disponivel && endereco.isEmpty()) {
                    endereco = url;
                    System.out.println("Link HTTPS disponível novamente: " + url);
                } else if (!disponivel && !endereco.isEmpty()) {
                    endereco = "";
                    System.err.println("Link HTTPS temporariamente indisponível. O acesso local continua disponível.");
                }
            }
        }
    }

    private boolean ativo(Process tentativa) {
        return !fechado && (tentativa == null || tentativa.isAlive());
    }

    private synchronized void avisarEncerramento() {
        endereco = "";
        if (!fechado) System.out.println("Túnel HTTPS encerrado. O acesso local continua disponível.");
    }

    private void informarFalha(String motivo) {
        if (!fechado) {
            System.err.println("Túnel HTTPS indisponível: " + motivo + ". O acesso local continua disponível.");
            pronto.complete(false);
        }
    }

    String endereco() {
        return ativo(processo) ? endereco : "";
    }

    private void lerEndereco(Process tentativa, CompletableFuture<String> descoberta, AtomicBoolean falhaQuic,
                             AtomicBoolean conectado) {
        try (var saida = tentativa.inputReader(StandardCharsets.UTF_8)) {
            String linha;
            while ((linha = saida.readLine()) != null) {
                var url = URL_PUBLICA.matcher(linha);
                if (url.find()) descoberta.complete(url.group());
                if (linha.contains("Registered tunnel connection")) conectado.set(true);
                if (linha.contains(" ERR ")) {
                    String erro = linha.toLowerCase(Locale.ROOT);
                    if (erro.contains("failed to dial a quic connection") ||
                            (erro.contains("quic") && erro.contains("handshake") && erro.contains("timeout"))) {
                        falhaQuic.set(true);
                    }
                    System.err.println("[cloudflared] " + url.replaceAll("[endereço ainda não verificado]"));
                }
            }
            tentativa.waitFor();
            descoberta.completeExceptionally(new IOException("cloudflared encerrou com código " + tentativa.exitValue()));
        } catch (IOException erro) {
            descoberta.completeExceptionally(erro);
        } catch (InterruptedException erro) {
            Thread.currentThread().interrupt();
        }
    }

    static Sondagem sondarSite(HttpClient http, String url) {
        HttpRequest requisicao = HttpRequest.newBuilder(URI.create(url).resolve("/conta.css"))
                .timeout(Duration.ofSeconds(3)).build();
        try {
            var resposta = http.send(requisicao, HttpResponse.BodyHandlers.discarding());
            if (resposta.statusCode() != 200) {
                return new Sondagem("o endereço público retornou HTTP " + resposta.statusCode(), false);
            }
            String tipo = resposta.headers().firstValue("Content-Type").orElse("");
            if (!tipo.toLowerCase(Locale.ROOT).startsWith("text/css")) {
                return new Sondagem("o endereço respondeu HTTP 200 sem entregar o CSS do site", false);
            }
            return new Sondagem(null, false);
        } catch (IOException erro) {
            return diagnosticarSondagem(erro);
        } catch (InterruptedException erro) {
            Thread.currentThread().interrupt();
            return new Sondagem("a verificação HTTPS foi interrompida", false);
        }
    }

    private static Sondagem diagnosticarSondagem(IOException erro) {
        if (erro instanceof HttpTimeoutException) {
            return new Sondagem("tempo limite ao consultar o endereço público", false);
        }
        for (Throwable causa = erro; causa != null; causa = causa.getCause()) {
            if (causa instanceof SSLException) {
                return new Sondagem("falha de TLS ou certificado ao consultar o endereço público", true);
            }
            if (causa instanceof UnknownHostException || causa instanceof UnresolvedAddressException) {
                return new Sondagem("o DNS ainda não resolveu o endereço público", false);
            }
        }
        return new Sondagem("falha de conexão ao consultar o endereço público (" + erro.getClass().getSimpleName() + ")",
                false);
    }

    private static Thread tarefaEmSegundoPlano(String nome, Runnable tarefa) {
        Thread thread = new Thread(tarefa, nome);
        thread.setDaemon(true);
        return thread;
    }

    private static void excluirConfiguracao(Path configuracao) {
        try {
            Files.deleteIfExists(configuracao);
        } catch (IOException erro) {
            configuracao.toFile().deleteOnExit();
        }
    }

    @Override
    public void close() {
        Process atual;
        synchronized (this) {
            fechado = true;
            endereco = "";
            atual = processo;
        }
        pronto.cancel(false);
        if (Thread.currentThread() != verificacao) verificacao.interrupt();
        if (atual != null) encerrarProcesso(atual);
    }

    private static boolean encerrarProcesso(Process alvo) {
        if (alvo.isAlive()) {
            alvo.destroyForcibly();
            try {
                return alvo.waitFor(2, TimeUnit.SECONDS);
            } catch (InterruptedException erro) {
                Thread.currentThread().interrupt();
                return false;
            }
        }
        return true;
    }

    record Sondagem(String falha, boolean falhaTls) {}

    private record Falha(String motivo, boolean tentarHttp2) {}

    @FunctionalInterface
    interface InicioDeProcesso {
        Process iniciar() throws IOException;
    }
}

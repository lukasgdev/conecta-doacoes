package view;

import java.io.IOException;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Duration;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.ExecutionException;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.TimeoutException;
import java.util.function.Predicate;
import java.util.regex.Pattern;

final class TunelSite implements AutoCloseable {
    private static final Pattern URL_PUBLICA = Pattern.compile("https://[a-z0-9-]+\\.trycloudflare\\.com(?=\\s|$)");
    private final Process processo;
    private volatile String endereco = "";

    static TunelSite iniciar(int porta) throws IOException {
        Path configuracao = Files.createTempFile("conecta-cloudflared-", ".yml");
        configuracao.toFile().deleteOnExit();
        try {
            Files.writeString(configuracao, "{}\n");
            Process processo = new ProcessBuilder("cloudflared", "tunnel", "--config", configuracao.toString(),
                    "--url", "http://127.0.0.1:" + porta, "--http-host-header", "localhost:" + porta,
                    "--no-autoupdate").redirectErrorStream(true).start();
            processo.onExit().thenRun(() -> excluirConfiguracao(configuracao));
            HttpClient http = HttpClient.newBuilder().connectTimeout(Duration.ofSeconds(3)).build();
            return new TunelSite(processo, url -> siteResponde(http, url), Duration.ofSeconds(45));
        } catch (IOException erro) {
            excluirConfiguracao(configuracao);
            throw erro;
        }
    }

    TunelSite(Process processo, Predicate<String> verificarSite, Duration prazo) {
        this.processo = processo;
        CompletableFuture<String> descoberta = new CompletableFuture<>();
        processo.onExit().thenAccept(encerrado -> {
            endereco = "";
            descoberta.completeExceptionally(new IOException("cloudflared encerrou com código " + encerrado.exitValue()));
        });
        executarEmSegundoPlano("ler-endereco-do-tunel", () -> lerEndereco(descoberta));
        executarEmSegundoPlano("verificar-site-publico", () -> verificarEndereco(descoberta, verificarSite, prazo));
    }

    String endereco() {
        return processo.isAlive() ? endereco : "";
    }

    private void lerEndereco(CompletableFuture<String> descoberta) {
        try (var saida = processo.inputReader(StandardCharsets.UTF_8)) {
            String linha;
            while ((linha = saida.readLine()) != null) {
                var url = URL_PUBLICA.matcher(linha);
                if (url.find()) descoberta.complete(url.group());
                if (linha.contains(" ERR ")) System.err.println("[cloudflared] " + linha);
            }
        } catch (IOException erro) {
            descoberta.completeExceptionally(erro);
        }
    }

    private void verificarEndereco(CompletableFuture<String> descoberta, Predicate<String> verificarSite,
                                    Duration prazo) {
        long limite = System.nanoTime() + prazo.toNanos();
        try {
            String url = descoberta.get(prazo.toMillis(), TimeUnit.MILLISECONDS);
            while (processo.isAlive() && System.nanoTime() < limite) {
                if (verificarSite.test(url) && processo.isAlive()) {
                    endereco = url;
                    System.out.println("Site público para computador e celular: " + url);
                    processo.onExit().thenRun(() -> System.out.println(
                            "Túnel HTTPS encerrado. O site local continua disponível enquanto o Java estiver ativo."));
                    return;
                }
                Thread.sleep(500);
            }
            System.err.println("O site não respondeu pelo túnel HTTPS. O acesso local continua disponível.");
        } catch (TimeoutException erro) {
            System.err.println("O cloudflared não informou um endereço a tempo. O acesso local continua disponível.");
        } catch (ExecutionException erro) {
            System.err.println("Túnel indisponível: " + erro.getCause().getMessage());
        } catch (InterruptedException erro) {
            Thread.currentThread().interrupt();
        }
        close();
    }

    private static boolean siteResponde(HttpClient http, String url) {
        HttpRequest requisicao = HttpRequest.newBuilder(URI.create(url + "/conta.css"))
                .timeout(Duration.ofSeconds(3)).build();
        try {
            var resposta = http.send(requisicao, HttpResponse.BodyHandlers.discarding());
            return resposta.statusCode() == 200 && resposta.headers().firstValue("Content-Type")
                    .orElse("").startsWith("text/css");
        } catch (IOException erro) {
            return false;
        } catch (InterruptedException erro) {
            Thread.currentThread().interrupt();
            return false;
        }
    }

    private static void executarEmSegundoPlano(String nome, Runnable tarefa) {
        Thread thread = new Thread(tarefa, nome);
        thread.setDaemon(true);
        thread.start();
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
        endereco = "";
        if (processo.isAlive()) {
            processo.destroyForcibly();
            try {
                processo.waitFor(2, TimeUnit.SECONDS);
            } catch (InterruptedException erro) {
                Thread.currentThread().interrupt();
            }
        }
    }
}

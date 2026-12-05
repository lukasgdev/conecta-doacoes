package view;

import bo.ContaBO;
import bo.ExcecaoCadastroInvalido;
import bo.ExcecaoEmailJaCadastrado;
import bo.ProtecaoSenhaPbkdf2;
import bo.TipoConta;
import com.sun.net.httpserver.HttpServer;
import dao.AdaptadorSqlite;
import dao.ContaSqliteDAO;
import vo.AcessoVO;
import vo.CadastroContaVO;

import java.io.IOException;
import java.net.InetSocketAddress;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.Map;

public final class CadastroWhatsAppTeste {
    private static final String CONVERSA = "5582999990000@c.us";

    public static void main(String[] args) throws Exception {
        Path banco = Files.createTempFile("cadastro-whatsapp-", ".sqlite");
        try {
            AdaptadorSqlite sqlite = new AdaptadorSqlite(banco);
            String esquema = Files.readString(Path.of("banco", "esquema.sql"));
            sqlite.executar(esquema.substring(0, esquema.indexOf("CREATE TABLE IF NOT EXISTS contas_whatsapp")));
            Map<String, List<String>> localidades = Map.of("AL", List.of("Maceió"));
            ContaBO contas = new ContaBO(new ContaSqliteDAO(sqlite), new ProtecaoSenhaPbkdf2(), localidades);
            contas.cadastrar(TipoConta.DOADOR, dados("site@example.com", "Maceió", "senha-do-site"));
            sqlite.executar(esquema);
            exigir(contas.autenticar(new AcessoVO("site@example.com", "senha-do-site")).isPresent());

            try {
                contas.cadastrarPeloWhatsApp(CONVERSA, dados("chat@example.com", "Recife", null), true);
                throw new AssertionError("Município de outra UF aceito");
            } catch (ExcecaoCadastroInvalido esperado) {
                exigir(!contas.conversaCadastrada(CONVERSA));
            }
            try {
                contas.cadastrarPeloWhatsApp(CONVERSA, dados("SITE@example.com", "Maceió", null), true);
                throw new AssertionError("E-mail do site aceito novamente");
            } catch (ExcecaoEmailJaCadastrado esperado) {
                exigir(!contas.conversaCadastrada(CONVERSA));
            }

            CadastroContaVO cadastro = dados("chat@example.com", "maceio", null);
            contas.cadastrarPeloWhatsApp(CONVERSA, cadastro, true);
            contas.cadastrarPeloWhatsApp(CONVERSA, cadastro, false);
            ContaSqliteDAO reaberto = new ContaSqliteDAO(new AdaptadorSqlite(banco));
            exigir(reaberto.conversaCadastrada(CONVERSA));
            exigir(reaberto.buscarPorEmail(TipoConta.BENEFICIARIO, "chat@example.com")
                    .orElseThrow().municipio().equals("Maceió"));
            exigir("1|1".equals(sqlite.executar("SELECT COUNT(*), MAX(receber_avisos) FROM contas_whatsapp;")));
            exigir("2".equals(sqlite.executar("SELECT COUNT(*) FROM contas;")));
            exigir(contas.autenticar(new AcessoVO("chat@example.com", "qualquer-senha")).isEmpty());
            verificarApi(contas);
            System.out.println("CadastroWhatsAppTeste passou.");
        } finally {
            Files.deleteIfExists(banco);
        }
    }

    private static void verificarApi(ContaBO contas) throws IOException, InterruptedException {
        HttpServer servidor = HttpServer.create(new InetSocketAddress("127.0.0.1", 0), 0);
        ContaWhatsApp api = new ContaWhatsApp(contas, "token-teste");
        servidor.createContext("/consulta", api::atender);
        servidor.createContext("/cadastro", api::atender);
        servidor.start();
        try {
            HttpClient cliente = HttpClient.newHttpClient();
            String conversa = "conversa=987654321%40lid";
            exigir(requisitar(servidor, cliente, "/consulta", conversa, "incorreto").statusCode() == 403);
            exigir(requisitar(servidor, cliente, "/consulta", conversa, "token-teste").body().equals("nova"));
            exigir(requisitar(servidor, cliente, "/cadastro", conversa, "token-teste").statusCode() == 422);
            String dados = conversa + "&nome=Ana+Souza&email=lid%40example.com&telefone=%2B5582999990001"
                    + "&logradouro=Rua+das+Flores&numero=20&bairro=Centro&cep=57000-000"
                    + "&municipio=Maceio&estado=AL&receberAvisos=false";
            exigir(requisitar(servidor, cliente, "/cadastro", dados, "token-teste").statusCode() == 200);
            exigir(requisitar(servidor, cliente, "/consulta", conversa, "token-teste").body().equals("cadastrada"));
        } finally {
            servidor.stop(0);
        }
    }

    private static HttpResponse<String> requisitar(HttpServer servidor, HttpClient cliente, String rota,
                                                    String formulario, String token)
            throws IOException, InterruptedException {
        URI destino = URI.create("http://127.0.0.1:" + servidor.getAddress().getPort() + rota);
        HttpRequest requisicao = HttpRequest.newBuilder(destino)
                .header("Authorization", "Bearer " + token)
                .POST(HttpRequest.BodyPublishers.ofString(formulario)).build();
        return cliente.send(requisicao, HttpResponse.BodyHandlers.ofString());
    }

    private static CadastroContaVO dados(String email, String municipio, String senha) {
        return new CadastroContaVO("Ana Souza", email, senha, "+5582999990000",
                "Rua das Flores", "S/N", "", "Centro", "57000-000", municipio, "AL");
    }

    private static void exigir(boolean condicao) {
        if (!condicao) throw new AssertionError("Resultado inesperado no cadastro pelo WhatsApp");
    }
}

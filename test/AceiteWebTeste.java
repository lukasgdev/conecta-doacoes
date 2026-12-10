package view;

import bo.AceiteBO;
import bo.AvisoWhatsAppBO;
import bo.ContaBO;
import bo.EstoqueDoadorBO;
import bo.ItemSolicitacao;
import bo.PoliticaPrioridadeSimultanea;
import bo.ProtecaoSenhaPbkdf2;
import bo.SolicitacaoBO;
import bo.StatusSolicitacao;
import bo.TipoAceite;
import bo.TipoConta;
import com.sun.net.httpserver.HttpServer;
import dao.AceiteDAO;
import dao.AvisoWhatsAppDAO;
import dao.BancoLocal;
import dao.ContaSqliteDAO;
import dao.EstoqueDoadorDAO;
import dao.PainelDoacoesDAO;
import vo.CadastroContaVO;

import java.net.InetSocketAddress;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.file.Files;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.ZoneId;
import java.time.ZoneOffset;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.Executors;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.regex.Pattern;

public final class AceiteWebTeste {
    private static final String SENHA = "senha-do-site";
    private static final String PEDIDOS = "/api/solicitacoes";
    private static final String ACEITE = PEDIDOS + "/aceite";
    private static final String AVISOS = "/api/whatsapp/avisos";
    private static final String MINHAS = "/api/minhas-solicitacoes";
    private static final String EXCLUIR = PEDIDOS + "/excluir";
    private static final String DOACOES = "/api/minhas-doacoes";
    private static final String DECISAO = "/api/aceites/decisao";

    public static void main(String[] argumentos) throws Exception {
        var pasta = Files.createTempDirectory("aceite-web-");
        var servidor = HttpServer.create(new InetSocketAddress("127.0.0.1", 0), 0);
        var executor = Executors.newFixedThreadPool(4);
        try {
            var sqlite = BancoLocal.abrir(pasta);
            var localidades = Map.of("AL", List.of("Maceió"));
            var cadastro = new ContaSqliteDAO(sqlite);
            var contas = new ContaBO(cadastro, new ProtecaoSenhaPbkdf2(), localidades);
            var painel = new PainelDoacoesDAO(sqlite);
            var dao = new AceiteDAO(sqlite);
            var politica = new PoliticaPrioridadeSimultanea();
            var tamanhoLote = new AtomicInteger();
            var bo = new AceiteBO(dao, (status, itens, saldo, intencoes) -> {
                tamanhoLote.set(intencoes.size());
                return politica.arbitrar(status, itens, saldo, intencoes);
            }, 1000);

            contas.cadastrar(TipoConta.BENEFICIARIO, dados("beneficiario", "+5582999990001"));
            contas.cadastrar(TipoConta.DOADOR, dados("doador", "+5582999990002"));
            contas.cadastrar(TipoConta.DOADOR, dados("outro", "+5582999990003"));
            var beneficiario = cadastro.buscarPorEmail(TipoConta.BENEFICIARIO, "beneficiario@example.com").orElseThrow();
            var contaDoador = cadastro.buscarPorEmail(TipoConta.DOADOR, "doador@example.com").orElseThrow();
            var outroDoador = cadastro.buscarPorEmail(TipoConta.DOADOR, "outro@example.com").orElseThrow();
            var relogio = new RelogioTeste();
            var preferencias = new AvisoWhatsAppDAO(sqlite);
            var avisos = new AvisoWhatsAppBO(preferencias, relogio);
            var solicitacoes = new SolicitacaoBO(painel);
            var site = new ContaWeb(contas, new EstoqueDoadorBO(new EstoqueDoadorDAO(sqlite)),
                    solicitacoes, bo, avisos, localidades);
            var rotasBot = new ContaWhatsApp(contas, solicitacoes, avisos, "teste", () -> "");
            servidor.setExecutor(executor);
            servidor.createContext("/", site::atender);
            servidor.createContext("/avisos/", rotasBot::atender);
            servidor.start();

            String base = "http://127.0.0.1:" + servidor.getAddress().getPort();
            var cliente = HttpClient.newHttpClient();
            var visitante = new Navegador(cliente, base, "", "");
            var doador = visitante.entrar("doador");
            var outro = visitante.entrar("outro");
            var beneficiaria = visitante.entrar("beneficiario");
            ativarAvisos(visitante, doador, beneficiaria, relogio);
            doador.post("/api/estoque", "material=Caderno&quantidade=9", 200);
            outro.post("/api/estoque", "material=Caderno&quantidade=9", 200);
            long total = publicar(painel, beneficiario.id(), 3);
            String detalhe = PEDIDOS + "/detalhe?id=" + total;
            String aceitarTotal = tentativa(total, "TOTAL");
            visitante.get(detalhe, 401);
            beneficiaria.get(detalhe, 403);
            beneficiaria.post(ACEITE, aceitarTotal, 403);
            new Navegador(cliente, base, doador.cookies(), "").post(ACEITE, aceitarTotal, 403);
            exige(doador.get(detalhe, 200).contains("\"permiteAceiteTotal\":true"), "Aceite total disponível");
            exige(doador.post(ACEITE, aceitarTotal, 200).contains("\"situacao\":\"CONFIRMADO\""), "Aceite total");
            exige(doador.get(PEDIDOS, 200).equals("[]"), "Pedido reservado sai da lista");
            String repetido = doador.post(ACEITE, aceitarTotal, 200);
            exige(repetido.contains("\"telefone\":\"+5582999990001\"") && repetido.contains("\"nome\":\"Ana Souza\""),
                    "Resposta do aceite traz o contato do solicitante");
            exige(dao.buscarEstadoSolicitacao(total).orElseThrow().status() == StatusSolicitacao.ATENDIDA,
                    "Estado do pedido totalmente reservado");
            var primeiroAviso = avisos.proximo().orElseThrow();
            exige(primeiroAviso.tipo() == AvisoWhatsAppBO.TipoEnvio.ACEITE
                    && primeiroAviso.destino().equals("5582999990001@c.us")
                    && primeiroAviso.texto().contains("Todos os materiais"), "Aviso de pedido completo");
            avisos.concluir(primeiroAviso.chave(), primeiroAviso.tipo(), AvisoWhatsAppBO.ResultadoEnvio.ENVIADO);

            long parcial = publicar(painel, beneficiario.id(), 4);
            String semItens = tentativa(parcial, "PARCIAL");
            doador.post(ACEITE, semItens, 400);
            doador.post(ACEITE, semItens + "&item%3ACaderno=-1", 400);
            String aceitarParcial = semItens + "&item%3ACaderno=2";
            var primeiroEnvio = doador.enviarAceite(aceitarParcial);
            var reenvio = doador.enviarAceite(aceitarParcial);
            var primeiraResposta = primeiroEnvio.get();
            var segundaResposta = reenvio.get();
            exige(primeiraResposta.statusCode() == 200 && segundaResposta.statusCode() == 200
                    && primeiraResposta.body().contains("\"situacao\":\"CONFIRMADO\"")
                    && primeiraResposta.body().equals(segundaResposta.body()), "Resposta idêntica no reenvio");
            exige(dao.listarPorSolicitacao(parcial).size() == 1, "A tentativa repetida cria uma única reserva");
            String saldo = doador.get(PEDIDOS, 200);
            exige(saldo.contains("\"id\":\"" + parcial + "\"") && saldo.contains("\"quantity\":2"),
                    "Somente o saldo restante aparece na lista");
            exige(doador.get(PEDIDOS + "/detalhe?id=" + parcial, 200).contains("\"permiteAceiteTotal\":false"),
                    "Pedido parcialmente reservado aceita partes");
            exige(outro.post(ACEITE, tentativa(parcial, "TOTAL"), 200).contains("\"situacao\":\"REJEITADO\""),
                    "Aceite total bloqueado depois de uma reserva parcial");
            var aposReinicio = new AvisoWhatsAppBO(new AvisoWhatsAppDAO(BancoLocal.abrir(pasta)), relogio);
            var avisoParcial = aposReinicio.proximo().orElseThrow();
            exige(avisoParcial.texto().contains("Caderno: 2 un.") && avisoParcial.texto().contains("Ainda faltam"),
                    "Aceite parcial mantém aviso pendente após o reinício");
            aposReinicio.concluir(avisoParcial.chave(), avisoParcial.tipo(), AvisoWhatsAppBO.ResultadoEnvio.DESCONECTADO);
            var avisoRetomado = aposReinicio.proximo().orElseThrow();
            exige(avisoRetomado.texto().equals(avisoParcial.texto()), "Aviso volta à fila quando o bot não envia");
            aposReinicio.concluir(avisoRetomado.chave(), avisoRetomado.tipo(), AvisoWhatsAppBO.ResultadoEnvio.INCERTO);
            exige(aposReinicio.proximo().isEmpty(), "Reenvio e rejeição não criam avisos e resultado incerto não é repetido");

            long semEstoque = publicar(painel, beneficiario.id(), 6);
            String aceitarSemEstoque = tentativa(semEstoque, "TOTAL");
            String aviso = doador.post(ACEITE, aceitarSemEstoque, 200);
            exige(aviso.contains("\"situacao\":\"AVISO_ESTOQUE_INSUFICIENTE\"")
                    && aviso.contains("\"disponivelNoEstoque\":4"), "Aviso indica quanto o doador tem no estoque");
            exige(dao.listarPorSolicitacao(semEstoque).isEmpty(), "Aviso ainda não criou uma reserva");
            exige(avisos.proximo().isEmpty(), "Aviso de estoque não gera notificação de aceite");
            exige(dao.registrarAceite(semEstoque, contaDoador.id(), TipoAceite.TOTAL,
                    List.of(new ItemSolicitacao("Caderno", 6)), false) == 0,
                    "O estoque precisa ser suficiente na hora de gravar um aceite sem confirmação");
            exige(doador.post(ACEITE, aceitarSemEstoque + "&confirmouSemEstoque=true", 200)
                    .contains("\"situacao\":\"CONFIRMADO\""), "Doador pôde confirmar mesmo sem estoque suficiente");
            exige(dao.listarPorSolicitacao(semEstoque).get(0).confirmouSemEstoque(), "Confirmação persistida");
            var emEnvio = avisos.proximo().orElseThrow();
            beneficiaria.post(AVISOS, "acao=desativar", 200);
            exige(!avisos.podeEnviar(emEnvio.chave(), emEnvio.tipo()), "Revogação invalida um aviso já retirado da fila");
            avisos.concluir(emEnvio.chave(), emEnvio.tipo(), AvisoWhatsAppBO.ResultadoEnvio.CANCELADO);

            long disputa = publicar(painel, beneficiario.id(), 3);
            var parcialEmDisputa = doador.enviarAceite(tentativa(disputa, "PARCIAL")
                    + "&item%3ACaderno=2&confirmouSemEstoque=true");
            var totalEmDisputa = outro.enviarAceite(tentativa(disputa, "TOTAL"));
            exige(totalEmDisputa.get().body().contains("\"situacao\":\"CONFIRMADO\"")
                    && parcialEmDisputa.get().body().contains("\"situacao\":\"REJEITADO\""),
                    "Aceite total tem prioridade sobre parcial simultâneo");
            var reservas = dao.listarPorSolicitacao(disputa);
            exige(tamanhoLote.get() == 2 && reservas.size() == 1 && reservas.get(0).doadorId() == outroDoador.id(),
                    "As duas intenções entraram no mesmo lote e só o vencedor reservou");
            exige(avisos.proximo().isEmpty(), "Aceites depois de desativar não incluem avisos");

            long livre = publicar(painel, beneficiario.id(), 1);
            visitante.get(MINHAS, 401);
            doador.get(MINHAS, 403);
            String minhas = beneficiaria.get(MINHAS, 200);
            exige(minhas.contains("\"id\":" + livre) && minhas.contains("\"id\":" + total),
                    "Beneficiário vê as próprias solicitações");
            exige(minhas.split("\"podeExcluir\":true", -1).length == 2, "Só o pedido sem aceite pode ser excluído");
            beneficiaria.post(EXCLUIR, "id=" + total, 400);
            doador.post(EXCLUIR, "id=" + livre, 403);
            beneficiaria.post(EXCLUIR, "id=" + livre, 200);
            exige(!beneficiaria.get(MINHAS, 200).contains("\"id\":" + livre), "Pedido excluído sai da lista");
            beneficiaria.post(EXCLUIR, "id=" + livre, 400);

            // Reativa os avisos da beneficiária para conferir as mensagens de entrega e cancelamento.
            relogio.avancar(60);
            exige(avisos.proximo().isEmpty(), "Fila vazia antes de reativar os avisos");
            beneficiaria.post(AVISOS, "acao=solicitar", 200);
            var envioCodigo = avisos.proximo().orElseThrow();
            avisos.concluir(envioCodigo.chave(), envioCodigo.tipo(), AvisoWhatsAppBO.ResultadoEnvio.ENVIADO);
            var novoCodigo = Pattern.compile("é ([0-9]{6})").matcher(envioCodigo.texto());
            exige(novoCodigo.find(), "Código para reativar os avisos");
            beneficiaria.post(AVISOS, "acao=confirmar&codigo=" + novoCodigo.group(1), 200);

            // Acompanhamento das doações e confirmação de entrega pelos dois lados.
            visitante.get(DOACOES, 401);
            beneficiaria.get(DOACOES, 403);
            String doacoes = doador.get(DOACOES, 200);
            long aceiteTotal = dao.listarPorSolicitacao(total).get(0).id();
            exige(doacoes.contains("\"id\":" + aceiteTotal) && doacoes.contains("\"telefone\":\"+5582999990001\"")
                    && doacoes.contains("\"minhaDecisao\":\"PENDENTE\""), "Doador vê a doação e o contato do beneficiário");
            exige(beneficiaria.get(MINHAS, 200).contains("\"telefone\":\"+5582999990002\""),
                    "Beneficiário vê o contato do doador dentro do pedido");
            outro.post(DECISAO, "id=" + aceiteTotal + "&decisao=ENTREGUE", 400);
            doador.post(DECISAO, "id=" + aceiteTotal + "&decisao=PENDENTE", 400);
            visitante.post(DECISAO, "id=" + aceiteTotal + "&decisao=ENTREGUE", 403);
            doador.post(DECISAO, "id=" + aceiteTotal + "&decisao=ENTREGUE", 200);
            exige(doador.get(DOACOES, 200).contains("\"status\":\"RESERVADO\""), "Uma confirmação só não conclui a entrega");
            exigeAviso(avisos, "confirmou a entrega da doação #" + aceiteTotal, "confirme o recebimento");
            doador.post(DECISAO, "id=" + aceiteTotal + "&decisao=ENTREGUE", 200);
            exige(avisos.proximo().isEmpty(), "Repetir a mesma resposta não gera outro aviso");
            beneficiaria.post(DECISAO, "id=" + aceiteTotal + "&decisao=ENTREGUE", 200);
            exigeAviso(avisos, "Entrega concluída", "Caderno: 3 un.");
            exige(dao.buscarEstadoSolicitacao(total).orElseThrow().status() == StatusSolicitacao.ENTREGUE,
                    "Pedido entregue quando os dois confirmam");
            exige(doador.get(DOACOES, 200).contains("\"status\":\"ENTREGUE\""), "Doação aparece como entregue");
            var concluida = bo.acompanharDoacoes(contaDoador.id()).stream()
                    .filter(item -> item.aceite().id() == aceiteTotal).findFirst().orElseThrow();
            exige(concluida.contraparte().telefone().isEmpty() && concluida.contraparte().email().isEmpty()
                    && !concluida.contraparte().nome().isEmpty(), "Contato some depois que a doação termina");
            beneficiaria.post(DECISAO, "id=" + aceiteTotal + "&decisao=CANCELADO", 400);

            // Cancelamento devolve ao estoque só o que saiu dele.
            doador.post("/api/estoque", "material=Caderno&quantidade=5", 200);
            long devolucao = publicar(painel, beneficiario.id(), 2);
            String antes = doador.get("/api/estoque", 200);
            exige(doador.post(ACEITE, tentativa(devolucao, "TOTAL"), 200).contains("\"situacao\":\"CONFIRMADO\""),
                    "Aceite para testar o cancelamento");
            long aceiteCancelado = dao.listarPorSolicitacao(devolucao).get(0).id();
            exigeAviso(avisos, "reservou materiais da sua solicitação #" + devolucao, "Caderno: 2 un.");
            doador.post(DECISAO, "id=" + aceiteCancelado + "&decisao=CANCELADO", 200);
            exige(!doador.get("/api/estoque", 200).equals(antes), "Um pedido de cancelamento ainda não devolve o estoque");
            exigeAviso(avisos, "pediu o cancelamento", "confirme o cancelamento");
            beneficiaria.post(DECISAO, "id=" + aceiteCancelado + "&decisao=CANCELADO", 200);
            exigeAviso(avisos, "Doação cancelada", "voltaram a ficar disponíveis");
            exige(quantidadeCaderno(doador.get("/api/estoque", 200)) == quantidadeCaderno(antes),
                    "Cancelamento devolve as unidades ao estoque do doador");
            exige(dao.buscarEstadoSolicitacao(devolucao).orElseThrow().status() == StatusSolicitacao.ABERTA,
                    "Pedido volta a ficar aberto");
            exige(doador.get(PEDIDOS, 200).contains("\"id\":\"" + devolucao + "\""), "Pedido volta para a lista dos doadores");

            long aceiteSemEstoque = dao.listarPorSolicitacao(semEstoque).get(0).id();
            int cadernosAntes = quantidadeCaderno(doador.get("/api/estoque", 200));
            doador.post(DECISAO, "id=" + aceiteSemEstoque + "&decisao=CANCELADO", 200);
            beneficiaria.post(DECISAO, "id=" + aceiteSemEstoque + "&decisao=CANCELADO", 200);
            exige(quantidadeCaderno(doador.get("/api/estoque", 200)) == cadernosAntes + 4,
                    "Aceite sem estoque suficiente devolve só as 4 unidades que tinham saído");

            doador.post("/api/estoque", "material=R%C3%A9gua&quantidade=2", 200);
            beneficiaria.post("/api/estoque/remover", "material=R%C3%A9gua", 403);
            doador.post("/api/estoque/remover", "material=R%C3%A9gua", 200);
            exige(!doador.get("/api/estoque", 200).contains("Régua"), "Material removido sai do estoque");
            doador.post("/api/estoque/remover", "material=R%C3%A9gua", 400);
            System.out.println("Teste do aceite pelo site concluído.");
        } finally {
            servidor.stop(0);
            executor.shutdownNow();
            Files.deleteIfExists(pasta.resolve("conecta-doacoes.sqlite"));
            Files.delete(pasta);
        }
    }

    private static void ativarAvisos(Navegador visitante, Navegador doador, Navegador beneficiaria, RelogioTeste relogio)
            throws Exception {
        visitante.get(AVISOS, 401);
        doador.get(AVISOS, 403);
        beneficiaria.post(AVISOS, "acao=solicitar", 422);
        visitante.bot("/avisos/proximo", false, 403);
        visitante.bot("/avisos/proximo", true, 204);
        beneficiaria.post(AVISOS, "acao=solicitar", 200);
        beneficiaria.post(AVISOS, "acao=solicitar", 422);
        String primeiroCodigo = visitante.bot("/avisos/proximo", true, 200);
        exige(primeiroCodigo.contains("5582999990001@c.us") && primeiroCodigo.contains("\"tipo\":\"CODIGO\""),
                "O código é enviado ao número da conta criada pelo site");
        var expirado = Pattern.compile("é ([0-9]{6})").matcher(primeiroCodigo);
        exige(expirado.find(), "Código com seis dígitos");
        relogio.avancar(600);
        beneficiaria.post(AVISOS, "acao=confirmar&codigo=" + expirado.group(1), 422);
        visitante.bot("/avisos/proximo", true, 204);
        beneficiaria.post(AVISOS, "acao=solicitar", 200);
        String envio = visitante.bot("/avisos/proximo", true, 200);
        var codigo = Pattern.compile("é ([0-9]{6})").matcher(envio);
        exige(codigo.find(), "Novo código gerado");
        String incorreto = codigo.group(1).equals("000000") ? "111111" : "000000";
        for (int tentativa = 0; tentativa < 5; tentativa++) {
            beneficiaria.post(AVISOS, "acao=confirmar&codigo=" + incorreto, 422);
        }
        beneficiaria.post(AVISOS, "acao=confirmar&codigo=" + codigo.group(1), 422);
        relogio.avancar(60);
        visitante.bot("/avisos/proximo", true, 204);
        beneficiaria.post(AVISOS, "acao=solicitar", 200);
        var terceiro = Pattern.compile("é ([0-9]{6})").matcher(visitante.bot("/avisos/proximo", true, 200));
        exige(terceiro.find(), "O terceiro código chegou ao transporte");
        exige(beneficiaria.post(AVISOS, "acao=confirmar&codigo=" + terceiro.group(1), 200).contains("\"ativa\":true"),
                "Confirmação ativou avisos sem vínculo de conversa");
    }

    private static CadastroContaVO dados(String usuario, String telefone) {
        return new CadastroContaVO("Ana Souza", usuario + "@example.com", SENHA, telefone,
                "Rua das Flores", "S/N", "", "Centro", "57000-000", "Maceió", "AL");
    }

    private static long publicar(PainelDoacoesDAO painel, long beneficiario, int quantidade) throws Exception {
        return painel.publicar(beneficiario, List.of(new ItemSolicitacao("Caderno", quantidade)), null);
    }

    private static String tentativa(long pedido, String tipo) {
        return "id=" + pedido + "&tipo=" + tipo + "&tentativa=" + UUID.randomUUID();
    }

    private static void exigeAviso(AvisoWhatsAppBO avisos, String... trechos) throws Exception {
        var aviso = avisos.proximo().orElseThrow(() -> new AssertionError("Aviso esperado: " + trechos[0]));
        for (String trecho : trechos) {
            exige(aviso.texto().contains(trecho), "Aviso deveria conter \"" + trecho + "\": " + aviso.texto());
        }
        exige(aviso.destino().equals("5582999990001@c.us"), "Aviso vai para o número da beneficiária");
        exige(avisos.podeEnviar(aviso.chave(), aviso.tipo()), "Aviso liberado para envio");
        avisos.concluir(aviso.chave(), aviso.tipo(), AvisoWhatsAppBO.ResultadoEnvio.ENVIADO);
    }

    private static int quantidadeCaderno(String estoque) {
        for (String objeto : estoque.split("[{}]")) {
            if (!objeto.contains("\"Caderno\"")) continue;
            var quantidade = Pattern.compile("\"quantity\":([0-9]+)").matcher(objeto);
            if (quantidade.find()) return Integer.parseInt(quantidade.group(1));
        }
        return 0;
    }

    private static void exige(boolean condicao, String cenario) {
        if (!condicao) throw new AssertionError(cenario);
    }

    private record Navegador(HttpClient cliente, String base, String cookies, String token) {
        private HttpRequest.Builder requisicao(String rota) {
            return HttpRequest.newBuilder(URI.create(base + rota)).timeout(Duration.ofSeconds(15))
                    .header("Cookie", cookies);
        }

        private HttpRequest formulario(String rota, String campos) {
            return requisicao(rota).POST(HttpRequest.BodyPublishers.ofString("token=" + token + "&" + campos)).build();
        }

        private String get(String rota, int status) throws Exception {
            return verificar(cliente.send(requisicao(rota).build(), HttpResponse.BodyHandlers.ofString()), status);
        }

        private String post(String rota, String campos, int status) throws Exception {
            return verificar(cliente.send(formulario(rota, campos), HttpResponse.BodyHandlers.ofString()), status);
        }

        private CompletableFuture<HttpResponse<String>> enviarAceite(String campos) {
            return cliente.sendAsync(formulario(ACEITE, campos), HttpResponse.BodyHandlers.ofString());
        }

        private String bot(String rota, boolean autorizado, int status) throws Exception {
            HttpRequest requisicao = requisicao(rota).header("Authorization", autorizado ? "Bearer teste" : "outro")
                    .POST(HttpRequest.BodyPublishers.noBody()).build();
            return verificar(cliente.send(requisicao, HttpResponse.BodyHandlers.ofString()), status);
        }

        private Navegador entrar(String usuario) throws Exception {
            var sessao = cliente.send(requisicao("/api/sessao").build(), HttpResponse.BodyHandlers.ofString());
            String cookie = cookie(sessao);
            var visitante = new Navegador(cliente, base, cookie, cookie.substring("formulario=".length()));
            var login = cliente.send(visitante.formulario("/api/entrar", "email=" + usuario
                    + "%40example.com&senha=" + SENHA), HttpResponse.BodyHandlers.ofString());
            verificar(login, 200);
            return new Navegador(cliente, base, cookie + "; " + cookie(login), visitante.token());
        }

        private static String cookie(HttpResponse<String> resposta) {
            return resposta.headers().firstValue("Set-Cookie").orElseThrow().split(";", 2)[0];
        }

        private static String verificar(HttpResponse<String> resposta, int status) {
            exige(resposta.statusCode() == status, resposta.uri() + " retornou " + resposta.statusCode() + " " + resposta.body());
            return resposta.body();
        }
    }

    private static final class RelogioTeste extends Clock {
        private Instant agora = Instant.parse("2026-12-09T12:00:00Z");
        void avancar(long segundos) { agora = agora.plusSeconds(segundos); }
        @Override public ZoneId getZone() { return ZoneOffset.UTC; }
        @Override public Clock withZone(ZoneId zona) { return Clock.fixed(agora, zona); }
        @Override public Instant instant() { return agora; }
    }
}

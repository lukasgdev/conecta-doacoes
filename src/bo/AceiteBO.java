package bo;

import dao.AceiteDAO;
import vo.AceiteVO;

import java.io.IOException;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.ExecutionException;

public final class AceiteBO {
    private static final long JANELA_ARBITRAGEM_PADRAO_MS = 1500L;

    private static final class EntradaLote {
        final AceiteVO.Intencao intencao;
        final CompletableFuture<AceiteVO.Resultado> futuro = new CompletableFuture<>();

        EntradaLote(AceiteVO.Intencao intencao) {
            this.intencao = intencao;
        }
    }

    private static final class LoteArbitragem {
        final List<EntradaLote> entradas = new ArrayList<>();
        boolean fechado = false;
    }

    private final AceiteDAO dao;
    private final PoliticaAceite politica;
    private final long janelaArbitragemMs;
    private final ConcurrentHashMap<Long, LoteArbitragem> lotesAbertos = new ConcurrentHashMap<>();

    public AceiteBO(AceiteDAO dao) {
        this(dao, new PoliticaPrioridadeSimultanea(), JANELA_ARBITRAGEM_PADRAO_MS);
    }

    public AceiteBO(AceiteDAO dao, PoliticaAceite politica, long janelaArbitragemMs) {
        this.dao = dao;
        this.politica = politica;
        this.janelaArbitragemMs = Math.max(0, janelaArbitragemMs);
    }

    public AceiteVO.DetalheSolicitacao detalharParaDoador(long solicitacaoId, long doadorId) throws IOException {
        AceiteDAO.EstadoSolicitacao estado = dao.buscarEstadoSolicitacao(solicitacaoId)
                .orElseThrow(() -> new IllegalArgumentException("Solicitação não encontrada."));
        AceiteDAO.Endereco endDoador = dao.buscarEndereco(doadorId)
                .orElseThrow(() -> new IllegalArgumentException("Doador não encontrado."));
        AceiteDAO.Endereco endBenef = dao.buscarEndereco(estado.beneficiarioId())
                .orElseThrow(() -> new IllegalArgumentException("Beneficiário não encontrado."));

        AceiteVO.Proximidade proximidade = CalculadoraProximidade.calcular(
                endDoador.estado(), endDoador.municipio(), endDoador.bairro(),
                endBenef.estado(), endBenef.municipio(), endBenef.bairro()
        );

        List<AceiteVO.ItemSaldo> itens = new ArrayList<>();
        for (Map.Entry<String, Integer> entry : estado.solicitados().entrySet()) {
            String material = entry.getKey();
            int pedido = entry.getValue();
            int reservado = estado.reservados().getOrDefault(material, 0);
            itens.add(new AceiteVO.ItemSaldo(material, pedido, reservado, Math.max(0, pedido - reservado)));
        }

        return new AceiteVO.DetalheSolicitacao(
                estado.solicitacaoId(),
                estado.beneficiarioId(),
                estado.nomeBeneficiario(),
                estado.status(),
                estado.status() == StatusSolicitacao.ABERTA,
                proximidade,
                List.copyOf(itens)
        );
    }

    public AceiteVO.Resultado solicitarAceite(
            long solicitacaoId,
            long doadorId,
            TipoAceite tipo,
            List<ItemSolicitacao> itensInformados,
            boolean confirmouSemEstoque
    ) throws IOException {
        AceiteDAO.EstadoSolicitacao estadoAtual = dao.buscarEstadoSolicitacao(solicitacaoId)
                .orElseThrow(() -> new IllegalArgumentException("Solicitação não encontrada."));

        if (estadoAtual.status() != StatusSolicitacao.ABERTA
                && estadoAtual.status() != StatusSolicitacao.PARCIALMENTE_RESERVADA) {
            return AceiteVO.Resultado.rejeitado("Esta solicitação não está mais aberta para aceite.");
        }

        if (tipo == TipoAceite.TOTAL && estadoAtual.status() != StatusSolicitacao.ABERTA) {
            return AceiteVO.Resultado.rejeitado(
                    "Aceite total não é permitido após um aceite parcial já estabelecido.");
        }

        List<ItemSolicitacao> itensAlvo = tipo == TipoAceite.TOTAL
                ? estadoAtual.solicitados().entrySet().stream()
                        .map(e -> new ItemSolicitacao(e.getKey(), e.getValue()))
                        .toList()
                : (itensInformados == null ? List.of() : itensInformados);

        if (!confirmouSemEstoque) {
            List<AceiteVO.ItemFaltante> faltantes = verificarFaltaEstoque(doadorId, itensAlvo);
            if (!faltantes.isEmpty()) {
                return AceiteVO.Resultado.avisoEstoque(faltantes);
            }
        }

        AceiteVO.Intencao intencao = new AceiteVO.Intencao(
                doadorId, tipo, itensAlvo, confirmouSemEstoque, Instant.now());

        if (estadoAtual.status() == StatusSolicitacao.ABERTA && janelaArbitragemMs > 0) {
            return submeterParaArbitragem(solicitacaoId, intencao);
        }

        return processarLoteSimultaneo(solicitacaoId, List.of(intencao)).get(0);
    }


    public List<AceiteVO.Resultado> processarLoteSimultaneo(
            long solicitacaoId,
            List<AceiteVO.Intencao> intencoes
    ) throws IOException {
        AceiteDAO.EstadoSolicitacao estado = dao.buscarEstadoSolicitacao(solicitacaoId)
                .orElseThrow(() -> new IllegalArgumentException("Solicitação não encontrada."));

        List<AceiteVO.DecisaoPolitica> decisoes = politica.arbitrar(
                estado.status(),
                estado.solicitados(),
                estado.saldoRestante(),
                intencoes
        );

        List<AceiteVO.Resultado> resultados = new ArrayList<>(decisoes.size());
        for (AceiteVO.DecisaoPolitica decisao : decisoes) {
            if (!decisao.aprovado()) {
                resultados.add(AceiteVO.Resultado.rejeitado(decisao.motivoRejeicao()));
                continue;
            }
            AceiteVO.Intencao intencao = decisao.intencao();
            long aceiteId = dao.registrarAceite(
                    solicitacaoId,
                    intencao.doadorId(),
                    intencao.tipo(),
                    decisao.itensAlocados(),
                    intencao.confirmouSemEstoque()
            );
            if (aceiteId == 0) {
                resultados.add(AceiteVO.Resultado.rejeitado(
                        "Não foi possível concluir o aceite. Atualize o pedido e confira o saldo e o estoque."));
            } else {
                String msg = intencao.tipo() == TipoAceite.TOTAL
                        ? "Aceite total confirmado com sucesso."
                        : "Aceite parcial confirmado com sucesso.";
                resultados.add(AceiteVO.Resultado.confirmado(aceiteId, msg));
            }
        }
        return resultados;
    }

    public boolean confirmarEntrega(long aceiteId, long contaId, boolean ehDoador) throws IOException {
        return dao.registrarConfirmacao(aceiteId, contaId, ehDoador, ConfirmacaoAceite.ENTREGUE);
    }

    public boolean confirmarCancelamento(long aceiteId, long contaId, boolean ehDoador) throws IOException {
        return dao.registrarConfirmacao(aceiteId, contaId, ehDoador, ConfirmacaoAceite.CANCELADO);
    }

    public boolean cancelarSolicitacaoAberta(long solicitacaoId, long beneficiarioId) throws IOException {
        return dao.cancelarSolicitacaoAberta(solicitacaoId, beneficiarioId);
    }

    public List<AceiteVO> listarPorSolicitacao(long solicitacaoId) throws IOException {
        return dao.listarPorSolicitacao(solicitacaoId);
    }

    public List<AceiteVO> listarPorDoador(long doadorId) throws IOException {
        return dao.listarPorDoador(doadorId);
    }

    /** Doações do doador; o contato do beneficiário só aparece enquanto a entrega está em andamento. */
    public List<AceiteVO.Acompanhamento> acompanharDoacoes(long doadorId) throws IOException {
        return protegerContatos(dao.acompanharComoDoador(doadorId));
    }

    /** Aceites recebidos pelo beneficiário; o contato do doador só aparece enquanto a entrega está em andamento. */
    public List<AceiteVO.Acompanhamento> acompanharRecebidos(long beneficiarioId) throws IOException {
        return protegerContatos(dao.acompanharComoBeneficiario(beneficiarioId));
    }

    /** Registra a decisão de um dos lados; o aceite só muda de situação quando os dois concordam. */
    public void decidirEntrega(long aceiteId, long contaId, boolean ehDoador, ConfirmacaoAceite decisao)
            throws IOException {
        if (decisao == ConfirmacaoAceite.PENDENTE) {
            throw new IllegalArgumentException("Escolha confirmar a entrega ou cancelar.");
        }
        if (!dao.registrarConfirmacao(aceiteId, contaId, ehDoador, decisao)) {
            throw new IllegalStateException("Esta doação não está mais em andamento.");
        }
    }

    private static List<AceiteVO.Acompanhamento> protegerContatos(List<AceiteVO.Acompanhamento> lista) {
        return lista.stream().map(item -> item.aceite().status() == StatusAceite.RESERVADO ? item
                : new AceiteVO.Acompanhamento(item.aceite(),
                        new AceiteVO.Contato(item.contraparte().nome(), "", ""))).toList();
    }

    private List<AceiteVO.ItemFaltante> verificarFaltaEstoque(long doadorId, List<ItemSolicitacao> itens)
            throws IOException {
        Map<String, Integer> estoque = dao.buscarEstoqueDoador(doadorId);
        List<AceiteVO.ItemFaltante> faltantes = new ArrayList<>();
        for (ItemSolicitacao item : itens) {
            int disponivel = estoque.getOrDefault(item.material(), 0);
            if (disponivel < item.quantidade()) {
                faltantes.add(new AceiteVO.ItemFaltante(item.material(), item.quantidade(), disponivel));
            }
        }
        return faltantes;
    }

    private AceiteVO.Resultado submeterParaArbitragem(long solicitacaoId, AceiteVO.Intencao intencao)
            throws IOException {
        LoteArbitragem lote;
        boolean lider;
        EntradaLote entrada;

        while (true) {
            lote = lotesAbertos.computeIfAbsent(solicitacaoId, id -> new LoteArbitragem());
            synchronized (lote) {
                if (lote.fechado) continue;
                lider = lote.entradas.isEmpty();
                entrada = new EntradaLote(intencao);
                lote.entradas.add(entrada);
                break;
            }
        }

        if (lider) {
            try {
                Thread.sleep(janelaArbitragemMs);
            } catch (InterruptedException e) {
                Thread.currentThread().interrupt();
            }
            List<EntradaLote> participantes;
            synchronized (lote) {
                lote.fechado = true;
                lotesAbertos.remove(solicitacaoId, lote);
                participantes = List.copyOf(lote.entradas);
            }
            try {
                List<AceiteVO.Intencao> intencoes = participantes.stream().map(e -> e.intencao).toList();
                List<AceiteVO.Resultado> resultados = processarLoteSimultaneo(solicitacaoId, intencoes);
                for (int i = 0; i < participantes.size(); i++) {
                    participantes.get(i).futuro.complete(resultados.get(i));
                }
            } catch (IOException | RuntimeException erro) {
                participantes.forEach(p -> p.futuro.completeExceptionally(erro));
            } finally {
                IOException naoProcessado = new IOException("O lote de aceites não foi processado.");
                participantes.forEach(p -> p.futuro.completeExceptionally(naoProcessado));
            }
        }

        try {
            return entrada.futuro.get();
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            throw new IOException("Interrompido ao aguardar arbitragem do aceite.", e);
        } catch (ExecutionException e) {
            if (e.getCause() instanceof IOException io) throw io;
            if (e.getCause() instanceof RuntimeException re) throw re;
            throw new IOException("Erro ao processar aceite.", e.getCause());
        }
    }
}

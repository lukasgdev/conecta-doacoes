package bo;

import vo.AceiteVO;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

public final class PoliticaPrioridadeSimultanea implements PoliticaAceite {

    @Override
    public List<AceiteVO.DecisaoPolitica> arbitrar(
            StatusSolicitacao statusAtual,
            Map<String, Integer> itensSolicitados,
            Map<String, Integer> saldoRestante,
            List<AceiteVO.Intencao> intencoesSimultaneas
    ) {
        if (statusAtual != StatusSolicitacao.ABERTA && statusAtual != StatusSolicitacao.PARCIALMENTE_RESERVADA) {
            return intencoesSimultaneas.stream()
                    .map(i -> new AceiteVO.DecisaoPolitica(i, false, List.of(),
                            "Esta solicitação não está mais aberta para aceite."))
                    .toList();
        }

        List<AceiteVO.Intencao> ordenadas = new ArrayList<>(intencoesSimultaneas);
        if (statusAtual == StatusSolicitacao.ABERTA) {
            ordenadas.sort(Comparator
                    .comparingInt((AceiteVO.Intencao i) -> i.tipo() == TipoAceite.TOTAL ? 0 : 1)
                    .thenComparing(AceiteVO.Intencao::instante));
        } else {
            ordenadas.sort(Comparator.comparing(AceiteVO.Intencao::instante));
        }

        Map<AceiteVO.Intencao, AceiteVO.DecisaoPolitica> decisoes = new LinkedHashMap<>();
        Map<String, Integer> disponivel = new LinkedHashMap<>(saldoRestante);
        boolean totalAtendido = false;

        for (AceiteVO.Intencao intencao : ordenadas) {
            if (totalAtendido) {
                decisoes.put(intencao, new AceiteVO.DecisaoPolitica(
                        intencao, false, List.of(),
                        "Pedido já atendido integralmente por outra doação simultânea."));
                continue;
            }

            if (intencao.tipo() == TipoAceite.TOTAL) {
                if (statusAtual != StatusSolicitacao.ABERTA) {
                    decisoes.put(intencao, new AceiteVO.DecisaoPolitica(
                            intencao, false, List.of(),
                            "Aceite total não é permitido após um aceite parcial já estabelecido."));
                    continue;
                }
                List<ItemSolicitacao> todosItens = itensSolicitados.entrySet().stream()
                        .map(e -> new ItemSolicitacao(e.getKey(), e.getValue()))
                        .toList();
                decisoes.put(intencao, new AceiteVO.DecisaoPolitica(intencao, true, todosItens, null));
                disponivel.replaceAll((material, qtd) -> 0);
                totalAtendido = true;
                continue;
            }

            // Aceite PARCIAL
            List<ItemSolicitacao> itens = consolidarItens(intencao.itens());
            if (itens.isEmpty()) {
                decisoes.put(intencao, new AceiteVO.DecisaoPolitica(
                        intencao, false, List.of(),
                        "Selecione ao menos um item e quantidade para o aceite parcial."));
                continue;
            }

            String erro = validarDisponibilidade(itens, disponivel);
            if (erro != null) {
                decisoes.put(intencao, new AceiteVO.DecisaoPolitica(intencao, false, List.of(), erro));
                continue;
            }

            for (ItemSolicitacao item : itens) {
                disponivel.put(item.material(), disponivel.get(item.material()) - item.quantidade());
            }
            decisoes.put(intencao, new AceiteVO.DecisaoPolitica(intencao, true, itens, null));
        }

        // Devolve na mesma ordem em que as intenções foram recebidas
        return intencoesSimultaneas.stream().map(decisoes::get).toList();
    }

    private static List<ItemSolicitacao> consolidarItens(List<ItemSolicitacao> itens) {
        if (itens == null || itens.isEmpty()) return List.of();
        Map<String, Integer> somados = new LinkedHashMap<>();
        for (ItemSolicitacao item : itens) {
            if (item.quantidade() <= 0) return List.of();
            somados.merge(item.material(), item.quantidade(), Integer::sum);
        }
        return somados.entrySet().stream()
                .map(e -> new ItemSolicitacao(e.getKey(), e.getValue()))
                .toList();
    }

    private static String validarDisponibilidade(List<ItemSolicitacao> itens, Map<String, Integer> disponivel) {
        for (ItemSolicitacao item : itens) {
            Integer restante = disponivel.get(item.material());
            if (restante == null) {
                return "O material '" + item.material() + "' não pertence a esta solicitação.";
            }
            if (restante <= 0) {
                return "O item '" + item.material() + "' já foi reservado por outro doador.";
            }
            if (item.quantidade() > restante) {
                return "Quantidade solicitada para '" + item.material()
                        + "' excede o restante disponível (" + restante + ").";
            }
        }
        return null;
    }
}
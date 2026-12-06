package vo;

import bo.ItemSolicitacao;
import java.util.List;

public record SolicitacaoResumoVO(long id, List<ItemSolicitacao> itens, String status) {
    public SolicitacaoResumoVO {
        itens = List.copyOf(itens);
    }
}

package bo;

import vo.AceiteVO;

import java.util.List;
import java.util.Map;

public interface PoliticaAceite {
    List<AceiteVO.DecisaoPolitica> arbitrar(
            StatusSolicitacao statusAtual,
            Map<String, Integer> itensSolicitados,
            Map<String, Integer> saldoRestante,
            List<AceiteVO.Intencao> intencoesSimultaneas
    );
}
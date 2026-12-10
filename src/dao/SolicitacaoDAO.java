package dao;

import bo.ItemSolicitacao;
import vo.LinhaPainelVO;
import vo.MaterialDisponivelVO;
import vo.SolicitacaoResumoVO;

import java.io.IOException;
import java.util.List;

public interface SolicitacaoDAO {
    long publicar(long beneficiarioId, List<ItemSolicitacao> itens, String confirmacao) throws IOException;

    boolean excluir(long beneficiarioId, long solicitacaoId) throws IOException;

    List<MaterialDisponivelVO> totaisDisponiveis() throws IOException;

    List<SolicitacaoResumoVO> listarDoBeneficiario(long beneficiarioId) throws IOException;

    List<LinhaPainelVO> disponiveis() throws IOException;

    List<LinhaPainelVO> solicitados() throws IOException;

    List<LinhaPainelVO> saldoParaAceite() throws IOException;
}

package bo;

import dao.PainelDoacoesDAO;
import vo.MaterialDisponivelVO;
import vo.SolicitacaoResumoVO;

import java.io.IOException;
import java.util.List;

public final class SolicitacaoBO {
    private final PainelDoacoesDAO painel;

    public SolicitacaoBO(PainelDoacoesDAO painel) {
        this.painel = painel;
    }

    public void adicionarItem(Solicitacao pedido, String material, int quantidade) {
        if (!EstoqueDoadorBO.MATERIAIS.contains(material)) {
            throw new IllegalArgumentException("Selecione um material da lista.");
        }
        pedido.adicionarItem(material, quantidade);
    }

    public long confirmar(long beneficiarioId, Solicitacao pedido, String confirmacao) throws IOException {
        if (pedido.itens().isEmpty()) throw new ExcecaoSolicitacaoVazia();
        long id = painel.publicar(beneficiarioId, pedido.itens(), confirmacao);
        if (id == 0) throw new IllegalArgumentException("Beneficiário inválido.");
        pedido.confirmar();
        return id;
    }

    public void excluir(long beneficiarioId, long solicitacaoId) throws IOException {
        if (!painel.excluir(beneficiarioId, solicitacaoId)) {
            throw new ExcecaoSolicitacaoNaoExcluida();
        }
    }

    public List<MaterialDisponivelVO> catalogo() throws IOException {
        return painel.totaisDisponiveis();
    }

    public List<SolicitacaoResumoVO> listar(long beneficiarioId) throws IOException {
        return painel.listarDoBeneficiario(beneficiarioId);
    }
}

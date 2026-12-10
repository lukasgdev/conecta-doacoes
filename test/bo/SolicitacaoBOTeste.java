package bo;

import dao.AdaptadorSqlite;
import dao.BancoLocal;
import dao.ContaSqliteDAO;
import dao.EstoqueDoadorDAO;
import dao.PainelDoacoesDAO;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import vo.ItemEstoqueVO;
import vo.MaterialDisponivelVO;
import vo.SolicitacaoResumoVO;

import java.io.IOException;
import java.nio.file.Path;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

public class SolicitacaoBOTeste {
    @TempDir
    Path pasta;

    private AdaptadorSqlite sqlite;
    private ContaSqliteDAO contas;
    private SolicitacaoBO solicitacaoBO;
    private long beneficiarioId;

    @BeforeEach
    public void prepararBanco() throws IOException {
        sqlite = BancoLocal.abrir(pasta);
        contas = new ContaSqliteDAO(sqlite);
        solicitacaoBO = new SolicitacaoBO(new PainelDoacoesDAO(sqlite));
        beneficiarioId = criarConta(TipoConta.BENEFICIARIO, "beneficiario@example.com", "+5582999990050");
    }

    private long criarConta(TipoConta tipo, String email, String telefone) throws IOException {
        contas.inserir(Conta.criar(0, tipo, "Pessoa Teste", email, telefone, "Rua A", "10", "", "Centro",
                "57000-000", "Maceió", "AL", "hash"));
        return contas.buscarPorEmail(tipo, email).get().id();
    }

    private long confirmarPedido(long beneficiario) throws IOException {
        Solicitacao pedido = new Solicitacao();
        solicitacaoBO.adicionarItem(pedido, "Caderno", 2);
        return solicitacaoBO.confirmar(beneficiario, pedido, null);
    }

    @Test
    public void deveConfirmarSolicitacaoComItens() throws IOException {
        Solicitacao pedido = new Solicitacao();
        solicitacaoBO.adicionarItem(pedido, "Caderno", 2);
        solicitacaoBO.adicionarItem(pedido, "Borracha", 1);

        long id = solicitacaoBO.confirmar(beneficiarioId, pedido, null);

        assertTrue(id > 0);
        assertTrue(pedido.estaConfirmada());
        List<SolicitacaoResumoVO> pedidos = solicitacaoBO.listar(beneficiarioId);
        assertEquals(1, pedidos.size());
        assertEquals(2, pedidos.get(0).itens().size());
        assertEquals("Aguardando aceite", pedidos.get(0).status());
    }

    @Test
    public void naoDeveAdicionarItemDepoisDeConfirmar() throws IOException {
        Solicitacao pedido = new Solicitacao();
        solicitacaoBO.adicionarItem(pedido, "Caderno", 1);
        solicitacaoBO.confirmar(beneficiarioId, pedido, null);

        assertThrows(ExcecaoSolicitacaoConfirmada.class, () -> solicitacaoBO.adicionarItem(pedido, "Lápis", 1));
    }

    @Test
    public void naoDeveConfirmarSolicitacaoVazia() {
        Solicitacao pedido = new Solicitacao();

        assertThrows(ExcecaoSolicitacaoVazia.class, () -> solicitacaoBO.confirmar(beneficiarioId, pedido, null));
        assertFalse(pedido.estaConfirmada());
    }

    @Test
    public void naoDeveAdicionarMaterialForaDaLista() {
        Solicitacao pedido = new Solicitacao();

        assertThrows(ExcecaoItemInvalido.class, () -> solicitacaoBO.adicionarItem(pedido, "Mochila", 1));
        assertTrue(pedido.itens().isEmpty());
    }

    @Test
    public void naoDeveAdicionarQuantidadeZero() {
        Solicitacao pedido = new Solicitacao();

        assertThrows(ExcecaoItemInvalido.class, () -> solicitacaoBO.adicionarItem(pedido, "Caderno", 0));
    }

    @Test
    public void naoDeveConfirmarParaContaDeDoador() throws IOException {
        long doador = criarConta(TipoConta.DOADOR, "doador@example.com", "+5582999990051");
        Solicitacao pedido = new Solicitacao();
        solicitacaoBO.adicionarItem(pedido, "Caderno", 1);

        assertThrows(ExcecaoBeneficiarioInvalido.class, () -> solicitacaoBO.confirmar(doador, pedido, null));
    }

    @Test
    public void deveMostrarCatalogoComEstoqueDosDoadores() throws IOException {
        criarConta(TipoConta.DOADOR, "doador@example.com", "+5582999990052");
        new EstoqueDoadorDAO(sqlite).adicionar("doador@example.com", new ItemEstoqueVO("Lápis", 7));

        List<MaterialDisponivelVO> catalogo = solicitacaoBO.catalogo();

        assertEquals(1, catalogo.size());
        assertEquals("Lápis", catalogo.get(0).material());
        assertEquals(7, catalogo.get(0).quantidade());
    }

    @Test
    public void deveExcluirSolicitacaoAguardandoAceite() throws IOException {
        long id = confirmarPedido(beneficiarioId);

        solicitacaoBO.excluir(beneficiarioId, id);

        assertTrue(solicitacaoBO.listar(beneficiarioId).isEmpty());
    }

    @Test
    public void naoDeveExcluirSolicitacaoDeOutroBeneficiario() throws IOException {
        long outro = criarConta(TipoConta.BENEFICIARIO, "outro@example.com", "+5582999990053");
        long id = confirmarPedido(outro);

        assertThrows(ExcecaoSolicitacaoNaoExcluida.class, () -> solicitacaoBO.excluir(beneficiarioId, id));
    }

    @Test
    public void naoDeveExcluirSolicitacaoQueJaFoiAtendida() throws IOException {
        long id = confirmarPedido(beneficiarioId);
        sqlite.executar("UPDATE solicitacoes SET status = 'ATENDIDA' WHERE id = " + id + ";");

        assertThrows(ExcecaoSolicitacaoNaoExcluida.class, () -> solicitacaoBO.excluir(beneficiarioId, id));
        assertEquals(1, solicitacaoBO.listar(beneficiarioId).size());
    }
}

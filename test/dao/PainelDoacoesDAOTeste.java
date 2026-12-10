package dao;

import bo.Conta;
import bo.ItemSolicitacao;
import bo.TipoConta;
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
import static org.junit.jupiter.api.Assertions.assertTrue;

public class PainelDoacoesDAOTeste {
    @TempDir
    Path pasta;

    private AdaptadorSqlite sqlite;
    private ContaSqliteDAO contas;
    private PainelDoacoesDAO dao;
    private long beneficiarioId;

    @BeforeEach
    public void prepararBanco() throws IOException {
        sqlite = BancoLocal.abrir(pasta);
        contas = new ContaSqliteDAO(sqlite);
        dao = new PainelDoacoesDAO(sqlite);
        beneficiarioId = criarConta(TipoConta.BENEFICIARIO, "beneficiario@example.com", "+5582999990020");
    }

    private long criarConta(TipoConta tipo, String email, String telefone) throws IOException {
        contas.inserir(Conta.criar(0, tipo, "Pessoa Teste", email, telefone, "Rua A", "10", "", "Centro",
                "57000-000", "Maceió", "AL", "hash"));
        return contas.buscarPorEmail(tipo, email).get().id();
    }

    private long publicarPedido(long beneficiario) throws IOException {
        List<ItemSolicitacao> itens = List.of(new ItemSolicitacao("Caderno", 2), new ItemSolicitacao("Lápis", 3));
        return dao.publicar(beneficiario, itens, null);
    }

    @Test
    public void devePublicarSolicitacaoEListarParaOBeneficiario() throws IOException {
        long id = publicarPedido(beneficiarioId);

        List<SolicitacaoResumoVO> pedidos = dao.listarDoBeneficiario(beneficiarioId);

        assertTrue(id > 0);
        assertEquals(1, pedidos.size());
        assertEquals(id, pedidos.get(0).id());
        assertEquals(2, pedidos.get(0).itens().size());
        assertEquals("Aguardando aceite", pedidos.get(0).status());
        assertFalse(pedidos.get(0).criadoEm().isBlank());
    }

    @Test
    public void naoDevePublicarSolicitacaoParaDoador() throws IOException {
        long doador = criarConta(TipoConta.DOADOR, "doador@example.com", "+5582999990021");

        assertEquals(0, publicarPedido(doador));
    }

    @Test
    public void deveSomarEstoqueDeTodosOsDoadores() throws IOException {
        criarConta(TipoConta.DOADOR, "doador1@example.com", "+5582999990022");
        criarConta(TipoConta.DOADOR, "doador2@example.com", "+5582999990023");
        EstoqueDoadorDAO estoque = new EstoqueDoadorDAO(sqlite);
        estoque.adicionar("doador1@example.com", new ItemEstoqueVO("Caderno", 2));
        estoque.adicionar("doador2@example.com", new ItemEstoqueVO("Caderno", 3));
        estoque.adicionar("doador2@example.com", new ItemEstoqueVO("Régua", 1));

        List<MaterialDisponivelVO> materiais = dao.totaisDisponiveis();

        assertEquals(2, materiais.size());
        assertEquals("Caderno", materiais.get(0).material());
        assertEquals(5, materiais.get(0).quantidade());
    }

    @Test
    public void deveExcluirSolicitacaoAberta() throws IOException {
        long id = publicarPedido(beneficiarioId);

        assertTrue(dao.excluir(beneficiarioId, id));

        assertTrue(dao.listarDoBeneficiario(beneficiarioId).isEmpty());
        assertEquals("0", sqlite.executar("SELECT COUNT(*) FROM itens_solicitacao;"));
    }

    @Test
    public void naoDeveExcluirSolicitacaoDeOutroBeneficiario() throws IOException {
        long outro = criarConta(TipoConta.BENEFICIARIO, "outro@example.com", "+5582999990024");
        long id = publicarPedido(outro);

        assertFalse(dao.excluir(beneficiarioId, id));
        assertEquals(1, dao.listarDoBeneficiario(outro).size());
    }

    @Test
    public void deveInformarQuaisSolicitacoesPodemSerExcluidas() throws IOException {
        long doador = criarConta(TipoConta.DOADOR, "doador@example.com", "+5582999990026");
        long comAceite = publicarPedido(beneficiarioId);
        long semAceite = publicarPedido(beneficiarioId);
        sqlite.executar("INSERT INTO aceites (solicitacao_id, doador_id, tipo) VALUES (" + comAceite + ", " + doador
                + ", 'PARCIAL');");

        List<SolicitacaoResumoVO> pedidos = dao.listarDoBeneficiario(beneficiarioId);

        assertEquals(semAceite, pedidos.get(0).id());
        assertTrue(pedidos.get(0).podeExcluir());
        assertEquals(comAceite, pedidos.get(1).id());
        assertFalse(pedidos.get(1).podeExcluir());
    }

    @Test
    public void naoDeveExcluirSolicitacaoQueJaTemAceite() throws IOException {
        long doador = criarConta(TipoConta.DOADOR, "doador@example.com", "+5582999990025");
        long id = publicarPedido(beneficiarioId);
        sqlite.executar("INSERT INTO aceites (solicitacao_id, doador_id, tipo) VALUES (" + id + ", " + doador
                + ", 'PARCIAL');");

        assertFalse(dao.excluir(beneficiarioId, id));
        assertEquals(1, dao.listarDoBeneficiario(beneficiarioId).size());
    }
}

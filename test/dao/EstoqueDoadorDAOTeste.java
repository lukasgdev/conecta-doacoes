package dao;

import bo.Conta;
import bo.TipoConta;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import vo.ItemEstoqueVO;

import java.io.IOException;
import java.nio.file.Path;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

public class EstoqueDoadorDAOTeste {
    private static final String EMAIL_DOADOR = "doador@example.com";

    @TempDir
    Path pasta;

    private EstoqueDoadorDAO dao;

    @BeforeEach
    public void prepararBanco() throws IOException {
        AdaptadorSqlite sqlite = BancoLocal.abrir(pasta);
        new ContaSqliteDAO(sqlite).inserir(Conta.criar(0, TipoConta.DOADOR, "Elias Rocha", EMAIL_DOADOR,
                "+5582999990010", "Rua A", "10", "", "Centro", "57000-000", "Maceió", "AL", "hash"));
        dao = new EstoqueDoadorDAO(sqlite);
    }

    @Test
    public void deveAdicionarMaterialEListar() throws IOException {
        assertTrue(dao.adicionar(EMAIL_DOADOR, new ItemEstoqueVO("Caderno", 5)));

        List<ItemEstoqueVO> itens = dao.listar(EMAIL_DOADOR);

        assertEquals(1, itens.size());
        assertEquals("Caderno", itens.get(0).material());
        assertEquals(5, itens.get(0).quantidade());
    }

    @Test
    public void deveSomarQuantidadeDoMesmoMaterial() throws IOException {
        dao.adicionar(EMAIL_DOADOR, new ItemEstoqueVO("Lápis", 4));
        dao.adicionar(EMAIL_DOADOR, new ItemEstoqueVO("Lápis", 6));

        List<ItemEstoqueVO> itens = dao.listar(EMAIL_DOADOR);

        assertEquals(1, itens.size());
        assertEquals(10, itens.get(0).quantidade());
    }

    @Test
    public void naoDeveAdicionarParaDoadorInexistente() throws IOException {
        assertFalse(dao.adicionar("ninguem@example.com", new ItemEstoqueVO("Caderno", 1)));
    }

    @Test
    public void deveRemoverMaterialDoEstoque() throws IOException {
        dao.adicionar(EMAIL_DOADOR, new ItemEstoqueVO("Caderno", 5));
        dao.adicionar(EMAIL_DOADOR, new ItemEstoqueVO("Régua", 2));

        assertTrue(dao.remover(EMAIL_DOADOR, "Caderno"));

        List<ItemEstoqueVO> itens = dao.listar(EMAIL_DOADOR);
        assertEquals(1, itens.size());
        assertEquals("Régua", itens.get(0).material());
    }

    @Test
    public void naoDeveRemoverMaterialQueNaoEstaNoEstoque() throws IOException {
        assertFalse(dao.remover(EMAIL_DOADOR, "Borracha"));
    }
}

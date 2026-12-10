package bo;

import dao.AdaptadorSqlite;
import dao.BancoLocal;
import dao.ContaSqliteDAO;
import dao.EstoqueDoadorDAO;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import vo.ItemEstoqueVO;

import java.io.IOException;
import java.nio.file.Path;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

public class EstoqueDoadorBOTeste {
    private static final String EMAIL_DOADOR = "doador@example.com";

    @TempDir
    Path pasta;

    private EstoqueDoadorBO estoqueBO;

    @BeforeEach
    public void prepararBanco() throws IOException {
        AdaptadorSqlite sqlite = BancoLocal.abrir(pasta);
        new ContaSqliteDAO(sqlite).inserir(Conta.criar(0, TipoConta.DOADOR, "Elias Rocha", EMAIL_DOADOR,
                "+5582999990040", "Rua A", "10", "", "Centro", "57000-000", "Maceió", "AL", "hash"));
        estoqueBO = new EstoqueDoadorBO(new EstoqueDoadorDAO(sqlite));
    }

    @Test
    public void deveAdicionarMaterialDaLista() throws IOException {
        estoqueBO.adicionar(EMAIL_DOADOR, new ItemEstoqueVO("Caderno", 5));
        estoqueBO.adicionar(EMAIL_DOADOR, new ItemEstoqueVO("Caderno", 3));

        List<ItemEstoqueVO> itens = estoqueBO.listar(EMAIL_DOADOR);

        assertEquals(1, itens.size());
        assertEquals(8, itens.get(0).quantidade());
    }

    @Test
    public void naoDeveAdicionarMaterialForaDaLista() {
        assertThrows(ExcecaoEstoqueInvalido.class,
                () -> estoqueBO.adicionar(EMAIL_DOADOR, new ItemEstoqueVO("Mochila", 1)));
    }

    @Test
    public void naoDeveAdicionarQuantidadeZeroOuNegativa() {
        assertThrows(ExcecaoEstoqueInvalido.class,
                () -> estoqueBO.adicionar(EMAIL_DOADOR, new ItemEstoqueVO("Caderno", 0)));
        assertThrows(ExcecaoEstoqueInvalido.class,
                () -> estoqueBO.adicionar(EMAIL_DOADOR, new ItemEstoqueVO("Caderno", -2)));
    }

    @Test
    public void naoDeveAdicionarParaDoadorInexistente() {
        assertThrows(ExcecaoEstoqueInvalido.class,
                () -> estoqueBO.adicionar("ninguem@example.com", new ItemEstoqueVO("Caderno", 1)));
    }

    @Test
    public void deveRemoverMaterialDoEstoque() throws IOException {
        estoqueBO.adicionar(EMAIL_DOADOR, new ItemEstoqueVO("Caneta", 4));

        estoqueBO.remover(EMAIL_DOADOR, "Caneta");

        assertTrue(estoqueBO.listar(EMAIL_DOADOR).isEmpty());
    }

    @Test
    public void naoDeveRemoverMaterialQueNaoEstaNoEstoque() {
        assertThrows(ExcecaoEstoqueInvalido.class, () -> estoqueBO.remover(EMAIL_DOADOR, "Borracha"));
    }

    @Test
    public void naoDeveRemoverMaterialForaDaLista() {
        assertThrows(ExcecaoEstoqueInvalido.class, () -> estoqueBO.remover(EMAIL_DOADOR, "Mochila"));
    }
}

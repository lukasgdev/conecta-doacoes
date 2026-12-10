package dao;

import bo.Conta;
import bo.Doador;
import bo.TipoConta;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import vo.PerfilWhatsAppVO;

import java.io.IOException;
import java.nio.file.Path;
import java.util.Optional;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertInstanceOf;
import static org.junit.jupiter.api.Assertions.assertTrue;

public class ContaSqliteDAOTeste {
    @TempDir
    Path pasta;

    private ContaSqliteDAO dao;

    @BeforeEach
    public void prepararBanco() throws IOException {
        dao = new ContaSqliteDAO(BancoLocal.abrir(pasta));
    }

    private Conta novaConta(TipoConta tipo, String nome, String email, String telefone) {
        return Conta.criar(0, tipo, nome, email, telefone, "Rua A", "10", "", "Centro", "57000-000",
                "Maceió", "AL", "hash");
    }

    @Test
    public void deveInserirEBuscarContaPorEmail() throws IOException {
        assertTrue(dao.inserir(novaConta(TipoConta.DOADOR, "Ana Souza", "ana@example.com", "+5582999990001")));

        Optional<Conta> encontrada = dao.buscarPorEmail(TipoConta.DOADOR, "ana@example.com");

        assertTrue(encontrada.isPresent());
        assertInstanceOf(Doador.class, encontrada.get());
        assertEquals("Ana Souza", encontrada.get().nomeCompleto());
        assertEquals(TipoConta.DOADOR, encontrada.get().tipo());
    }

    @Test
    public void naoDeveInserirEmailRepetidoNoMesmoTipo() throws IOException {
        dao.inserir(novaConta(TipoConta.DOADOR, "Ana Souza", "ana@example.com", "+5582999990001"));

        boolean inseriu = dao.inserir(novaConta(TipoConta.DOADOR, "Outra Ana", "ana@example.com", "+5582999990002"));

        assertFalse(inseriu);
    }

    @Test
    public void deveInformarSeEmailExiste() throws IOException {
        dao.inserir(novaConta(TipoConta.BENEFICIARIO, "Bruno Lima", "bruno@example.com", "+5582999990003"));

        assertTrue(dao.existeEmail("bruno@example.com"));
        assertFalse(dao.existeEmail("ninguem@example.com"));
    }

    @Test
    public void naoDeveEncontrarContaDeOutroTipo() throws IOException {
        dao.inserir(novaConta(TipoConta.BENEFICIARIO, "Bruno Lima", "bruno@example.com", "+5582999990003"));

        assertTrue(dao.buscarPorEmail(TipoConta.DOADOR, "bruno@example.com").isEmpty());
    }

    @Test
    public void deveCadastrarPeloWhatsAppEVincularAConversa() throws IOException {
        String conversa = "5582999990004@c.us";

        boolean inseriu = dao.inserirPeloWhatsApp(
                novaConta(TipoConta.BENEFICIARIO, "Carla Dias", null, "+5582999990004"), conversa, true);

        assertTrue(inseriu);
        assertTrue(dao.conversaCadastrada(conversa));
        Optional<PerfilWhatsAppVO> perfil = dao.buscarPelaConversa(conversa);
        assertTrue(perfil.isPresent());
        assertEquals("Carla Dias", perfil.get().conta().nomeCompleto());
        assertTrue(perfil.get().receberAvisos());
    }

    @Test
    public void deveVincularBeneficiarioJaCadastrado() throws IOException {
        dao.inserir(novaConta(TipoConta.BENEFICIARIO, "Bruno Lima", "bruno@example.com", "+5582999990003"));
        long id = dao.buscarPorEmail(TipoConta.BENEFICIARIO, "bruno@example.com").get().id();

        assertTrue(dao.vincularBeneficiario(id, "5582999990003@c.us"));
        assertTrue(dao.conversaCadastrada("5582999990003@c.us"));
    }

    @Test
    public void deveAtualizarPerfilPeloWhatsApp() throws IOException {
        String conversa = "5582999990005@c.us";
        dao.inserirPeloWhatsApp(novaConta(TipoConta.BENEFICIARIO, "Davi Costa", null, "+5582999990005"),
                conversa, false);
        Conta atual = dao.buscarPelaConversa(conversa).get().conta();
        Conta alterada = Conta.criar(atual.id(), TipoConta.BENEFICIARIO, "Davi Costa Silva", null, atual.telefone(),
                "Rua B", "20", "", "Farol", "57000-000", "Maceió", "AL", "");

        assertTrue(dao.atualizarPerfilWhatsApp(conversa, alterada, null));

        Conta salva = dao.buscarPelaConversa(conversa).get().conta();
        assertEquals("Davi Costa Silva", salva.nomeCompleto());
        assertEquals("Rua B", salva.logradouro());
        assertEquals("Farol", salva.bairro());
    }
}

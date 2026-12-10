package bo;

import dao.BancoLocal;
import dao.ContaSqliteDAO;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import vo.AcessoVO;
import vo.CadastroContaVO;

import java.io.IOException;
import java.nio.file.Path;
import java.util.List;
import java.util.Map;
import java.util.Optional;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

public class ContaBOTeste {
    @TempDir
    Path pasta;

    private ContaBO contaBO;

    @BeforeEach
    public void prepararBanco() throws IOException {
        ContaSqliteDAO dao = new ContaSqliteDAO(BancoLocal.abrir(pasta));
        contaBO = new ContaBO(dao, new ProtecaoSenhaPbkdf2(), Map.of("AL", List.of("Maceió", "Arapiraca")));
    }

    private CadastroContaVO cadastroValido(String email) {
        return new CadastroContaVO("Ana Souza", email, "senha1234", "82999990030", "Rua A", "10", "",
                "Centro", "57000-000", "Maceió", "AL");
    }

    @Test
    public void deveCadastrarEAutenticarDoador() throws IOException {
        contaBO.cadastrar(TipoConta.DOADOR, cadastroValido("ana@example.com"));

        Optional<Conta> conta = contaBO.autenticar(new AcessoVO("ana@example.com", "senha1234"));

        assertTrue(conta.isPresent());
        assertEquals(TipoConta.DOADOR, conta.get().tipo());
        assertEquals("+5582999990030", conta.get().telefone());
    }

    @Test
    public void naoDeveAutenticarComSenhaErrada() throws IOException {
        contaBO.cadastrar(TipoConta.DOADOR, cadastroValido("ana@example.com"));

        assertFalse(contaBO.autenticar(new AcessoVO("ana@example.com", "senhaerrada")).isPresent());
    }

    @Test
    public void naoDeveCadastrarEmailRepetido() throws IOException {
        contaBO.cadastrar(TipoConta.DOADOR, cadastroValido("ana@example.com"));

        assertThrows(ExcecaoEmailJaCadastrado.class,
                () -> contaBO.cadastrar(TipoConta.DOADOR, cadastroValido("ana@example.com")));
    }

    @Test
    public void naoDeveCadastrarComDadosInvalidos() {
        CadastroContaVO invalido = new CadastroContaVO("", "email-invalido", "123", "82999990030", "Rua A", "10",
                "", "Centro", "123", "Maceió", "AL");

        ExcecaoCadastroInvalido erro = assertThrows(ExcecaoCadastroInvalido.class,
                () -> contaBO.cadastrar(TipoConta.BENEFICIARIO, invalido));

        assertEquals(4, erro.erros().size());
    }

    @Test
    public void naoDeveAceitarMunicipioDeOutraUf() {
        CadastroContaVO invalido = new CadastroContaVO("Ana Souza", "ana@example.com", "senha1234", "82999990030",
                "Rua A", "10", "", "Centro", "57000-000", "Recife", "AL");

        assertThrows(ExcecaoCadastroInvalido.class, () -> contaBO.cadastrar(TipoConta.DOADOR, invalido));
    }

    @Test
    public void deveCorrigirAcentoDoMunicipio() throws IOException {
        CadastroContaVO semAcento = new CadastroContaVO("Ana Souza", "ana@example.com", "senha1234", "82999990030",
                "Rua A", "SN", "", "Centro", "57000000", "maceio", "al");

        contaBO.cadastrar(TipoConta.DOADOR, semAcento);

        Conta conta = contaBO.autenticar(new AcessoVO("ana@example.com", "senha1234")).get();
        assertEquals("Maceió", conta.municipio());
        assertEquals("AL", conta.estado());
        assertEquals("57000-000", conta.cep());
        assertEquals("S/N", conta.numero());
    }

    @Test
    public void deveValidarCampoDoWhatsApp() throws IOException {
        assertFalse(contaBO.validarCampoWhatsApp("nome", "Ana Souza", "", ""));
        assertThrows(ExcecaoCadastroInvalido.class, () -> contaBO.validarCampoWhatsApp("estado", "XX", "", ""));
        assertThrows(ExcecaoCadastroInvalido.class, () -> contaBO.validarCampoWhatsApp("cep", "123", "", ""));
    }

    @Test
    public void devePedirNovoMunicipioQuandoAUfMuda() throws IOException {
        assertTrue(contaBO.validarCampoWhatsApp("estado", "AL", "", "Recife"));
        assertFalse(contaBO.validarCampoWhatsApp("estado", "AL", "", "Maceió"));
    }

    @Test
    public void deveCadastrarBeneficiarioPeloWhatsAppSemEmail() throws IOException {
        CadastroContaVO dados = new CadastroContaVO("Bruno Lima", "", null, "82999990031", "Rua A", "10", "",
                "Centro", "57000-000", "Maceió", "AL");

        contaBO.cadastrarPeloWhatsApp("5582999990031@c.us", dados, false);

        assertTrue(contaBO.conversaCadastrada("5582999990031@c.us"));
        assertEquals("Bruno Lima", contaBO.perfilWhatsApp("5582999990031@c.us").get().conta().nomeCompleto());
    }
}

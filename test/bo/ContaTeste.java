package bo;

import org.junit.jupiter.api.Test;

import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertInstanceOf;

public class ContaTeste {
    private Conta criar(TipoConta tipo) {
        return Conta.criar(1, tipo, "Ana Souza", "ana@example.com", "+5582999990060", "Rua A", "10", "",
                "Centro", "57000-000", "Maceió", "AL", "hash");
    }

    @Test
    public void deveCriarDoadorPeloTipo() {
        Conta conta = criar(TipoConta.DOADOR);

        assertInstanceOf(Doador.class, conta);
        assertEquals(TipoConta.DOADOR, conta.tipo());
    }

    @Test
    public void deveCriarBeneficiarioPeloTipo() {
        Conta conta = criar(TipoConta.BENEFICIARIO);

        assertInstanceOf(Beneficiario.class, conta);
        assertEquals(TipoConta.BENEFICIARIO, conta.tipo());
    }

    @Test
    public void cadaUsuarioDeveTerSuaAreaInicial() {
        List<Usuario> usuarios = List.of(criar(TipoConta.DOADOR), criar(TipoConta.BENEFICIARIO));

        assertEquals("/area-doador", usuarios.get(0).areaInicial());
        assertEquals("/area-beneficiario", usuarios.get(1).areaInicial());
    }

    @Test
    public void subclassesDevemGuardarOsDadosDaConta() {
        Conta conta = criar(TipoConta.BENEFICIARIO);

        assertEquals(1, conta.id());
        assertEquals("Ana Souza", conta.nomeCompleto());
        assertEquals("Maceió", conta.municipio());
    }
}

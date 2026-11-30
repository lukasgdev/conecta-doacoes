package dao;

import bo.Beneficiario;
import java.io.IOException;
import java.util.Optional;

public interface BeneficiarioDAO {
    boolean inserir(Beneficiario beneficiario) throws IOException;

    Optional<Beneficiario> buscarPorEmail(String email) throws IOException;
}
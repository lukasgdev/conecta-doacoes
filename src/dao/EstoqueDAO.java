package dao;

import vo.ItemEstoqueVO;

import java.io.IOException;
import java.util.List;

public interface EstoqueDAO {
    boolean adicionar(String emailDoador, ItemEstoqueVO item) throws IOException;

    boolean remover(String emailDoador, String material) throws IOException;

    List<ItemEstoqueVO> listar(String emailDoador) throws IOException;
}

package vo;

public record ItemEstoqueVO(String material, int quantidade, String atualizadoEm) {
    public ItemEstoqueVO(String material, int quantidade) {
        this(material, quantidade, null);
    }
}

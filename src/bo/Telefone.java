package bo;

public final class Telefone {
    private Telefone() {}

    public static String normalizar(String valor) {
        String entrada = valor == null ? "" : valor.strip();
        if (entrada.length() > 30 || !entrada.matches("\\+?[0-9() .-]+")) return "";

        String digitos = entrada.replaceAll("[^0-9]", "");
        if (entrada.startsWith("+")) {
            if (digitos.startsWith("55") && !digitos.matches("55[1-9][0-9]{9,10}")) return "";
            return digitos.matches("[1-9][0-9]{9,14}") ? "+" + digitos : "";
        }
        if (digitos.matches("[1-9][0-9]{9,10}")) return "+55" + digitos;
        return digitos.matches("55[1-9][0-9]{9,10}") ? "+" + digitos : "";
    }

    static String varianteBrasileira(String telefone) {
        if (telefone.matches("\\+55[1-9][0-9]9[0-9]{8}")) {
            return telefone.substring(0, 5) + telefone.substring(6);
        }
        if (telefone.matches("\\+55[1-9][0-9][0-9]{8}")) {
            return telefone.substring(0, 5) + "9" + telefone.substring(5);
        }
        return "";
    }
}

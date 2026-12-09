package bo;

import vo.AceiteVO;

public final class CalculadoraProximidade {
    private CalculadoraProximidade() {}

    public static AceiteVO.Proximidade calcular(
            String estadoDoador, String municipioDoador, String bairroDoador,
            String estadoBeneficiario, String municipioBeneficiario, String bairroBeneficiario
    ) {
        boolean mesmoEstado = igual(estadoDoador, estadoBeneficiario);
        boolean mesmoMunicipio = mesmoEstado && igual(municipioDoador, municipioBeneficiario);
        boolean mesmoBairro = mesmoMunicipio && igual(bairroDoador, bairroBeneficiario);

        if (mesmoBairro) {
            return new AceiteVO.Proximidade(
                    1,
                    "Muito próximo",
                    "Mesmo bairro (" + bairroBeneficiario + ", " + municipioBeneficiario + "/" + estadoBeneficiario + ")"
            );
        }
        if (mesmoMunicipio) {
            return new AceiteVO.Proximidade(
                    2,
                    "Próximo",
                    "Mesma cidade — " + bairroBeneficiario + ", " + municipioBeneficiario + "/" + estadoBeneficiario
            );
        }
        if (mesmoEstado) {
            return new AceiteVO.Proximidade(
                    3,
                    "Na região",
                    "Mesmo estado — " + municipioBeneficiario + "/" + estadoBeneficiario
            );
        }
        return new AceiteVO.Proximidade(
                4,
                "Distante",
                "Outro estado — " + municipioBeneficiario + "/" + estadoBeneficiario
        );
    }

    private static boolean igual(String a, String b) {
        if (a == null || b == null) return false;
        return a.trim().equalsIgnoreCase(b.trim());
    }
}
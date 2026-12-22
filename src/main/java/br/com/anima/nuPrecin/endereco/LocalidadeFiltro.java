package br.com.anima.nuPrecin.endereco;

import java.text.Normalizer;
import java.util.Locale;
import java.util.Set;

/** Filtro explícito de município/UF; CEP e GPS não substituem a cidade escolhida. */
public record LocalidadeFiltro(String uf,String cidade) {
    private static final Set<String> UFS=Set.of("AC","AL","AP","AM","BA","CE","DF","ES","GO","MA","MT","MS",
            "MG","PA","PB","PR","PE","PI","RJ","RN","RS","RO","RR","SC","SP","SE","TO");

    public static LocalidadeFiltro of(String uf,String cidade) {
        if(uf==null && cidade==null) return null;
        if(uf==null || cidade==null || cidade.isBlank() || cidade.length()>250)
            throw new IllegalArgumentException("Informe UF e cidade juntas.");
        String estado=uf.strip().toUpperCase(Locale.ROOT);
        if(!UFS.contains(estado)) throw new IllegalArgumentException("UF inválida.");
        String normalized=Normalizer.normalize(cidade,Normalizer.Form.NFD).replaceAll("\\p{M}","")
                .strip().replaceAll("\\s+"," ").toUpperCase(Locale.ROOT);
        if(normalized.isEmpty()) throw new IllegalArgumentException("Cidade inválida.");
        return new LocalidadeFiltro(estado,normalized);
    }
}

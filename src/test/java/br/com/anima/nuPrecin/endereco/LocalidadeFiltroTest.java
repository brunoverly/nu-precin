package br.com.anima.nuPrecin.endereco;
import org.junit.jupiter.api.Test;
import static org.junit.jupiter.api.Assertions.*;
class LocalidadeFiltroTest {
 @Test void normalizaUfECidadeSemAdivinhar() {
  assertEquals(new LocalidadeFiltro("ES","VITORIA"),LocalidadeFiltro.of("es"," Vitória "));
  assertEquals(new LocalidadeFiltro("MG","SAO JOAO DEL REI"),LocalidadeFiltro.of("MG","São  João del Rei"));
  assertNull(LocalidadeFiltro.of(null,null));
 }
 @Test void rejeitaFiltrosIncompletosOuInvalidos() {
  assertThrows(IllegalArgumentException.class,()->LocalidadeFiltro.of("MG",null));
  assertThrows(IllegalArgumentException.class,()->LocalidadeFiltro.of(null,"Ituiutaba"));
  assertThrows(IllegalArgumentException.class,()->LocalidadeFiltro.of("XX","Vitória"));
  assertThrows(IllegalArgumentException.class,()->LocalidadeFiltro.of("MG"," "));
 }
}

package br.com.anima.nuPrecin.cupom;
import br.com.anima.nuPrecin.endereco.LocalidadeFiltro;
import br.com.anima.nuPrecin.preco.PrecoObservadoRepository;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.core.namedparam.NamedParameterJdbcTemplate;
import org.springframework.jdbc.datasource.DriverManagerDataSource;
import java.nio.file.*;
import java.time.*;
import java.util.*;
public class LocalidadeBancoSmoke {
  static void check(boolean yes,String label){if(!yes)throw new AssertionError(label);System.out.println("PASSOU: "+label);}
  public static void main(String[]args)throws Exception{
    var ds=new DriverManagerDataSource(args[0],args[1],"");
    var db=new JdbcTemplate(ds);
    if(!"audit30".equals(db.queryForObject("select current_schema()",String.class)))throw new IllegalStateException("usar schema isolado audit30");
    db.execute(Files.readString(Path.of(args[2])));
    check("VITORIA".equals(db.queryForObject("select np_cidade_chave('Vitória')",String.class)),"acentos PG");
    check("SAO JOAO DEL REI".equals(db.queryForObject("select np_cidade_chave('São  João del Rei')",String.class)),"espacos e acentos");
    check(LocalidadeFiltro.of("es"," Vitória ").cidade().equals("VITORIA"),"normalizacao Java");
    try{LocalidadeFiltro.of("ES",null);throw new AssertionError("filtro parcial");}catch(IllegalArgumentException e){check(true,"cidade obrigatoria junto UF");}
    // Muda apenas fixtures descartáveis para duas cidades homônimas em UFs diferentes.
    db.update("UPDATE enderecos SET cidade='Vitória',estado='ES' WHERE numero='10'");
    db.update("UPDATE enderecos SET cidade='Vitoria',estado='BA' WHERE numero='20'");
    var q="SELECT p.* "+PrecoObservadoRepository.FILTROS_ATUAIS+PrecoObservadoRepository.FILTRO_LOCALIDADE;
    var named=new NamedParameterJdbcTemplate(ds);var filters=new HashMap<String,Object>();
    filters.put("idProduto",null);filters.put("idEstabelecimento",null);filters.put("idUsuario",null);
    filters.put("modo","REFERENCIA");filters.put("agora",OffsetDateTime.now());filters.put("limite",OffsetDateTime.now().minusDays(7));
    filters.put("uf","ES");filters.put("cidade","VITORIA");
    var es=named.queryForList(q,filters);check(es.size()==1,"uma filial ES, cidade exata");
    filters.put("uf","BA");var ba=named.queryForList(q,filters);
    check(ba.size()==1&&!es.get(0).get("id_estabelecimento").equals(ba.get(0).get("id_estabelecimento")),"homonimos em UFs distintas");
    filters.put("cidade","VITORIA DA CONQUISTA");check(named.queryForList(q,filters).isEmpty(),"nome parcial nao corresponde");
  }
}
